package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.shared.shell.ShellUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs one command as a program of its own and returns what it printed and how it ended. Nothing can
 * be typed at it, so a program that asks a question gets an empty answer and ends. The user watches
 * it in the chat's terminal ({@link Screen}), which only shows it: what the model is told comes from
 * the program itself. What needs a terminal goes to the Assistant's terminal, which is another tool.
 */
public final class BashTool implements AgentTool {
    /** How the command is started: the user's shell and environment on the phone, {@code sh} in a test. */
    public interface Starter {
        @NonNull Process start(@NonNull String command, @NonNull File directory) throws IOException;

        /** {@link #start(String, File)} for an answer in chat {@code chatId}, which the command may be told. */
        @NonNull default Process start(@NonNull String command, @NonNull File directory, long chatId) throws IOException {
            return start(command, directory);
        }

        /** The same where the chat works: in its sandbox, if it has one. */
        @NonNull default Process start(@NonNull String command, @NonNull ToolContext context) throws IOException {
            if (context.sandbox != null) throw new IOException("There is no sandbox here.");
            return start(command, context.workDir, context.chatId);
        }

        /** Ends the program and what it started. */
        default void end(@NonNull Process process) {
            process.destroy();
            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly();
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Where the user watches the commands of a chat. */
    public interface Screen {
        /** A command starts. Returns at once, whatever becomes of it there. */
        @NonNull Shown show(long chatId, @NonNull String command);
    }

    /** One command there. */
    public interface Shown {
        /** In an exit code's place: the command is no longer shown there, and still runs. */
        int GOES_ON = Integer.MIN_VALUE;

        /** What it prints, as it comes, colours included. Never waits. */
        void print(@NonNull String piece);

        /** It has ended with {@code exit}; null when the user or its time cut it short, {@link #GOES_ON} when it has not. */
        void end(@Nullable Integer exit);
    }

    private static final Shown NOWHERE = new Shown() {
        @Override public void print(@NonNull String piece) {
        }

        @Override public void end(@Nullable Integer exit) {
        }
    };

    /** The argument that opens the terminal window for a command, and what the model reads of it. */
    public static final String SHOW = "show";
    public static final String SHOW_SAYS = "true opens the terminal window for the user to watch: for what they asked to see, or a long "
        + "job worth watching. Leave it out for all else: the chat names each command, and they can open the window themselves";

    static final long SCRIPT_MOST_BYTES = 64 * 1024;
    private static final int SCRIPT_LINES_SHOWN = 40;
    /** What is kept of the output while it runs: the start and, of the rest, the end. */
    private static final int HEAD_CHARS = ToolOutput.MOST_CHARS / 5;
    /** What is said of the cut stays within the most a result may be, or the loop would cut it again. */
    private static final int TAIL_CHARS = ToolOutput.MOST_CHARS - HEAD_CHARS - 1000;

    /** A command that prints nothing for this long goes on without its call: the model is told, and decides. */
    private static final long QUIET_MS = TimeUnit.MINUTES.toMillis(10);

    @NonNull private final Starter starter;
    @NonNull private final Screen screen;
    private final long quietMs;

    /** {@code screen}: null for nobody watching. */
    public BashTool(@NonNull Starter starter, @Nullable Screen screen) {
        this(starter, screen, QUIET_MS);
    }

    @VisibleForTesting
    BashTool(@NonNull Starter starter, @Nullable Screen screen, long quietMs) {
        this.quietMs = quietMs;
        this.starter = starter;
        this.screen = screen != null ? screen : (chatId, command) -> NOWHERE;
    }

    @NonNull @Override public String name() {
        return "bash";
    }

    @NonNull @Override public String description() {
        return "Run a shell command in the chat's folder and get what it printed (stdout and stderr together) and its exit code; of a very long output the middle is left out, and the whole is saved in a file. "
            + "It has no terminal and no input: give non-interactive commands (-y), and start what keeps running in the "
            + "background (nohup … &) or in a terminal (tool_search finds it).";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("command", "The command line", true)
            .integer("timeout", "Timeout in seconds (optional, no default timeout)").bool(SHOW, SHOW_SAYS).build();
    }

    /** The command itself: it is what the user is asked about. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        return shown(args.optString("command", name()), true, context);
    }

    /** {@code command} for its card, and under it the lines of the scripts it runs that make it ask: alone it would name no harm. */
    @NonNull
    public static String shown(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        List<String> why = BashRisk.why(command, inChatFolder, context);
        StringBuilder out = new StringBuilder(command);
        String script = "";
        for (int i = 0; i < Math.min(SCRIPT_LINES_SHOWN, why.size()); i++) {
            // The script is named once, over its lines.
            String named = why.get(i).substring(0, why.get(i).indexOf('\n') + 1);
            out.append('\n').append(named.equals(script) ? why.get(i).substring(named.length()) : why.get(i));
            script = named;
        }
        int more = why.size() - SCRIPT_LINES_SHOWN;
        if (more > 0) out.append("\n# … and ").append(more).append(more == 1 ? " more line" : " more lines");
        if (BashRisk.lasting(command, inChatFolder, context).lasting) out.append(sources(command, context));
        return out.toString();
    }

    /**
     * What stands in the files {@code command} names, but the lasting ones it changes: a script that writes
     * there, or a file copied there, holds the text that is saved, which the command does not show.
     */
    @NonNull
    private static String sources(@NonNull String command, @NonNull ToolContext context) {
        Set<String> words = new LinkedHashSet<>();
        named(ShellLine.read(command).commands, words);
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (out.length() >= Preview.LASTING_CHARS) break;
            if (word.isEmpty() || word.startsWith("-") || LastingFiles.changes(word, context)) continue;
            String text = Ground.look(context).text(word);
            if (text != null) out.append("\n# what stands in ").append(word).append(":\n").append(Preview.all("# ", text));
        }
        return out.length() == 0 ? "" : Preview.lasting(out.toString());
    }

    private static void named(List<ShellLine.Command> commands, Set<String> into) {
        for (ShellLine.Command command : commands) {
            into.addAll(command.words);
            if (command.reads != null) into.add(command.reads);
            if (command.group != null) named(command.group, into);
            for (List<ShellLine.Command> inner : command.inner) named(inner, into);
        }
    }

    /** Why a command that would change what no tool may is not run; null for any other. */
    @Nullable
    public static String sealed(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        String screen = ScreenCommands.refusal(command);
        if (screen != null) return screen;
        return BashRisk.lasting(command, inChatFolder, context).sealed ? "Nothing ran. " + WriteTool.SEALED : null;
    }

    /** Whether {@code command} changes what every later chat is given, and so is asked about each time. */
    public static boolean savesLasting(@NonNull String command, boolean inChatFolder, @NonNull ToolContext context) {
        return BashRisk.lasting(command, inChatFolder, context).lasting;
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object command = args.opt("command");
        return command instanceof String ? BashRisk.of((String) command, true, context) : Risk.CHANGE;
    }

    @Nullable @Override public Risk besidesLauncher(@NonNull JSONObject args, @NonNull ToolContext context) {
        return BashRisk.besidesLauncher(args.optString("command"), true, context);
    }

    /** A yes to files is none to changing the launcher along with something else. */
    @Override public boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        String command = args.optString("command");
        return BashRisk.setsLauncher(command) || savesLasting(command, true, context);
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        String problem = context.sandbox == null ? null : context.sandbox.problem();
        if (problem != null) return problem;
        String hidden = hiddenCharacter(args.optString("command"));
        return hidden == null ? sealed(args.optString("command"), true, context)
            : "Nothing ran: " + hidden + " cannot be shown to the user. Leave it out, or write it as an escape.";
    }

    /**
     * The first character of {@code text} the card would not show for what it is (a control character,
     * one that turns the text's direction), by name; null for none. What the user reads is what runs.
     */
    @Nullable
    public static String hiddenCharacter(@NonNull String text) {
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            boolean hidden = type == Character.CONTROL ? c != '\n' && c != '\t'
                // Joiners stand inside emoji and words of several scripts, and move nothing.
                : type == Character.FORMAT ? c != 0x200C && c != 0x200D
                : type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR || type == Character.SURROGATE;
            if (hidden) return String.format(java.util.Locale.ROOT, "the character U+%04X", c);
        }
        return null;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        String command = Schema.need(args, "command");
        int timeout = Schema.integer(args, "timeout", 0);
        // The chat's own is made when first needed; a folder of the user's that went is not made anew.
        if (!context.workDir.isDirectory() && (!context.inOwnDir(context.workDir) || !context.workDir.mkdirs() && !context.workDir.isDirectory())) {
            return ToolResult.error(context.inOwnDir(context.workDir) ? "Cannot make the chat's folder " + context.workDir
                : "The folder this chat works in is not there: " + context.workDir);
        }
        Process process = starter.start(command, context);
        // Nothing is ever typed: a program that reads finds the end at once.
        process.getOutputStream().close();
        Kept kept = new Kept(new SavedOutput(context.outputDir, name()));
        Shown shown = screen.show(context.chatId, command);
        Thread reader = new Thread(() -> read(process.getInputStream(), kept, shown, context), "assistant-bash-output");
        reader.setDaemon(true);
        reader.start();
        long started = System.nanoTime(), looked = started;
        String ended = null;
        while (!waitFor(process, shown)) {
            long now = System.nanoTime();
            if (context.asks.getAsBoolean()) {
                // The user is asked about something in it: how long they take is no time of the command's.
                started += now - looked;
                kept.waits();
            }
            looked = now;
            if (context.cancelled.getAsBoolean()) ended = "[stopped by the user]";
            else if (timeout > 0 && System.nanoTime() - started >= TimeUnit.SECONDS.toNanos(timeout)) ended = "[stopped: still running after " + timeout + " s]";
            else if (timeout <= 0 && kept.quietFor() >= quietMs) return leave(process, reader, kept, shown, context);
            if (ended != null) {
                starter.end(process);
                break;
            }
        }
        // What it started in the background may hold the pipe open: its output is not waited for.
        try {
            reader.join(ended == null ? 2000 : 500);
        } finally {
            shown.end(ended != null ? null : (Integer) process.exitValue());
            kept.close();
        }
        String printed = kept.text();
        if (ended != null) return ToolResult.error(printed + (printed.isEmpty() || printed.endsWith("\n") ? "" : "\n") + ended);
        int code = process.exitValue();
        if (code == 0) return ToolResult.ok(printed.isEmpty() ? "(no output)" : printed).exited(0).ran(ToolResult.Ran.YES, printed);
        return ToolResult.error(printed + (printed.isEmpty() || printed.endsWith("\n") ? "" : "\n") + "[exit code " + code + "]")
            .exited(code).ran(ToolResult.Ran.YES, printed);
    }

    /**
     * A command nothing was heard of for long goes on by itself, and what it prints is saved. Stop still ends it while
     * the same answer goes on, and so does deleting its chat.
     */
    private ToolResult leave(Process process, Thread reader, Kept kept, Shown shown, ToolContext context) {
        String saved = kept.goOn();
        shown.end(Shown.GOES_ON);
        String printed = kept.text();
        Thread watch = new Thread(() -> {
            try {
                while (!process.waitFor(5, TimeUnit.SECONDS)) {
                    if (!context.cancelled.getAsBoolean() && !kept.whole.isCleared()) continue;
                    starter.end(process);
                    break;
                }
                // Its last words.
                reader.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                kept.close();
            }
        }, "assistant-bash-left");
        watch.setDaemon(true);
        watch.start();
        int pid = ShellUtils.getPid(process);
        String said = "[still running, and it has printed nothing for " + Math.max(1, TimeUnit.MILLISECONDS.toMinutes(quietMs))
            + " min, so it goes on in the background" + (pid > 1 ? " as process " + pid + "; kill -- -" + pid + " ends it" : "")
            + (saved == null ? "" : "; what it prints is saved in " + saved) + "]";
        return ToolResult.ok(printed + (printed.isEmpty() || printed.endsWith("\n") ? "" : "\n") + said).ran(ToolResult.Ran.YES, printed);
    }

    private static boolean waitFor(Process process, Shown shown) throws InterruptedException {
        try {
            return process.waitFor(100, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            shown.end(null);
            throw e;
        }
    }

    private static void read(InputStream in, Kept kept, Shown shown, ToolContext context) {
        char[] buffer = new char[8192];
        PrintedText plain = PrintedText.forModel();
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (int n; (n = reader.read(buffer)) > 0; ) {
                String piece = new String(buffer, 0, n);
                shown.print(piece);
                String words = plain.take(piece);
                if (words.isEmpty()) continue;
                kept.add(words);
                kept.tell(context.progress, words);
            }
        } catch (IOException | RuntimeException ignored) {
            // The program ended or was ended: what came is what there is.
        }
    }

    /** The start of the output and its end, however much came between. */
    private static final class Kept {
        private final StringBuilder head = new StringBuilder();
        private final StringBuilder tail = new StringBuilder();
        private final SavedOutput whole;
        private long dropped;
        /** All of it is being saved, cut or not. */
        private boolean saving;
        private boolean over;
        private long lastNanos = System.nanoTime();

        Kept(SavedOutput whole) {
            this.whole = whole;
        }

        /** A program left in the background may print on; what it says then is nobody's. */
        synchronized void close() {
            over = true;
            whole.close();
        }

        /** Shown while the call runs: after it, it would land on whatever step runs then. */
        synchronized void tell(Consumer<String> progress, String words) {
            if (!over) progress.accept(words);
        }

        /** It is not quiet of itself. */
        synchronized void waits() {
            lastNanos = System.nanoTime();
        }

        /** How long nothing was printed, ms. */
        synchronized long quietFor() {
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastNanos);
        }

        /** The call ends and the program does not: from here on its output goes to the file alone. Gives the file. */
        @Nullable
        synchronized String goOn() {
            over = true;
            if (!saving) {
                saving = true;
                whole.begin(head.toString() + tail);
            }
            whole.leave();
            return whole.path();
        }

        synchronized void add(String piece) {
            lastNanos = System.nanoTime();
            if (saving) whole.add(piece);
            int room = HEAD_CHARS - head.length();
            if (room > 0) {
                int take = Math.min(room, piece.length());
                head.append(piece, 0, take);
                piece = piece.substring(take);
            }
            if (piece.isEmpty()) return;
            tail.append(piece);
            int over = tail.length() - TAIL_CHARS;
            if (over > 0) {
                if (!saving) {
                    saving = true;
                    whole.begin(head.toString() + tail);
                }
                tail.delete(0, over);
                dropped += over;
            }
        }

        synchronized String text() {
            if (dropped == 0) return head.toString() + tail;
            String where = whole.path();
            return head + "\n[... " + dropped + " characters left out" + (where == null ? "" : "; the whole output: " + where) + " ...]\n" + tail;
        }
    }
}
