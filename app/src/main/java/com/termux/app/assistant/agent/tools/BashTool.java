package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Runs one command as a program of its own and returns what it printed and how it ended. No
 * terminal: nothing can be typed at it, so a program that asks a question gets an empty answer and
 * ends. What needs a terminal goes to the Assistant's terminal, which is another tool.
 */
public final class BashTool implements AgentTool {
    /** How the command is started: the user's shell and environment on the phone, {@code sh} in a test. */
    public interface Starter {
        @NonNull Process start(@NonNull String command, @NonNull File directory) throws IOException;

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

    static final int TIMEOUT_S = 120;
    static final int TIMEOUT_MOST_S = 3600;
    private static final long SCRIPT_MOST_BYTES = 64 * 1024;
    private static final int SCRIPT_LINES_SHOWN = 4;
    /** What is kept of the output while it runs: the start and, of the rest, the end. */
    private static final int HEAD_CHARS = ToolOutput.MOST_CHARS / 5;
    private static final int TAIL_CHARS = ToolOutput.MOST_CHARS - HEAD_CHARS;

    @NonNull private final Starter starter;

    public BashTool(@NonNull Starter starter) {
        this.starter = starter;
    }

    @NonNull @Override public String name() {
        return "bash";
    }

    @NonNull @Override public String description() {
        return "Run a shell command in the chat's folder and get what it printed (stdout and stderr together) and its exit code. "
            + "It has no terminal and no input: give non-interactive commands (-y), and start what keeps running in the "
            + "background (nohup … &) or in a terminal (tool_search finds it). Stops after timeout seconds (" + TIMEOUT_S + " when left out).";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("command", "The command line", true)
            .integer("timeout", "Seconds to wait for it, " + TIMEOUT_MOST_S + " at most").build();
    }

    /** The command itself: it is what the user is asked about. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        String command = args.optString("command", name());
        // A script that deletes says so on the card: the command alone would name no harm.
        StringBuilder out = new StringBuilder(command);
        String before = "";
        int shown = 0;
        for (String word : command.split("[\\s;&|()]+")) {
            String path = word.replace("\"", "").replace("'", "");
            boolean byShell = before.equals("bash") || before.equals("sh") || before.equals("zsh") || before.equals("source") || before.equals(".");
            before = path;
            if (path.isEmpty() || path.startsWith("-")) continue;
            File file = context.resolve(path);
            String script = scriptText(file, byShell);
            if (script == null) continue;
            for (String line : script.split("\n")) {
                if (shown >= SCRIPT_LINES_SHOWN) break;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                if (BashRisk.of(trimmed, true, look(context)).compareTo(Risk.OVERWRITE) < 0) continue;
                out.append("\n# in ").append(file.getName()).append(": ").append(ToolOutput.line(trimmed, 120));
                shown++;
            }
        }
        return out.toString();
    }

    @NonNull
    private static BashRisk.Look look(@NonNull ToolContext context) {
        return new BashRisk.Look() {
            @Override public boolean exists(@NonNull String path) {
                return context.resolve(path).exists();
            }

            @Override public boolean own(@NonNull String path) {
                return context.inWorkDir(context.resolve(path));
            }

            @Nullable @Override public String script(@NonNull String path, boolean byShell) {
                return scriptText(context.resolve(path), byShell);
            }
        };
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object command = args.opt("command");
        if (!(command instanceof String)) return Risk.CHANGE;
        return BashRisk.of((String) command, true, look(context));
    }

    /** The text of {@code file} when it is a shell script small enough to read through; null otherwise. */
    @Nullable
    static String scriptText(@NonNull File file, boolean byShell) {
        try {
            if (!file.isFile() || file.length() > SCRIPT_MOST_BYTES || Files.binary(file)) return null;
            String text = Files.text(file, SCRIPT_MOST_BYTES);
            String name = file.getName();
            boolean named = name.endsWith(".sh") || name.endsWith(".bash") || name.endsWith(".zsh");
            String first = text.startsWith("#!") ? text.substring(0, Math.max(0, text.indexOf('\n'))) : "";
            return byShell || named || first.endsWith("sh") || first.contains("sh ") ? text : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        String command = Schema.need(args, "command");
        int timeout = Math.min(TIMEOUT_MOST_S, Math.max(1, Schema.integer(args, "timeout", TIMEOUT_S)));
        if (!context.workDir.isDirectory() && !context.workDir.mkdirs() && !context.workDir.isDirectory()) {
            return ToolResult.error("Cannot make the chat's folder " + context.workDir);
        }
        Process process = starter.start(command, context.workDir);
        // Nothing is ever typed: a program that reads finds the end at once.
        process.getOutputStream().close();
        Kept kept = new Kept();
        Thread reader = new Thread(() -> read(process.getInputStream(), kept, context), "assistant-bash-output");
        reader.setDaemon(true);
        reader.start();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout);
        String ended = null;
        while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
            if (context.cancelled.getAsBoolean()) ended = "[stopped by the user]";
            else if (System.nanoTime() >= end) ended = "[stopped: still running after " + timeout + " s]";
            if (ended != null) {
                starter.end(process);
                break;
            }
        }
        // What it started in the background may hold the pipe open: its output is not waited for.
        reader.join(ended == null ? 2000 : 500);
        String printed = kept.text();
        if (ended != null) return ToolResult.error(printed + (printed.isEmpty() || printed.endsWith("\n") ? "" : "\n") + ended);
        int code = process.exitValue();
        if (code == 0) return ToolResult.ok(printed.isEmpty() ? "(no output)" : printed).exited(0);
        return ToolResult.error(printed + (printed.isEmpty() || printed.endsWith("\n") ? "" : "\n") + "[exit code " + code + "]")
            .exited(code);
    }

    private static void read(InputStream in, Kept kept, ToolContext context) {
        char[] buffer = new char[8192];
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (int n; (n = reader.read(buffer)) > 0; ) {
                String piece = new String(buffer, 0, n);
                kept.add(piece);
                context.progress.accept(piece);
            }
        } catch (IOException | RuntimeException ignored) {
            // The program ended or was ended: what came is what there is.
        }
    }

    /** The start of the output and its end, however much came between. */
    private static final class Kept {
        private final StringBuilder head = new StringBuilder();
        private final StringBuilder tail = new StringBuilder();
        private long dropped;

        synchronized void add(String piece) {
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
                tail.delete(0, over);
                dropped += over;
            }
        }

        synchronized String text() {
            if (dropped == 0) return head.toString() + tail;
            return head + "\n[... " + dropped + " characters left out ...]\n" + tail;
        }
    }
}
