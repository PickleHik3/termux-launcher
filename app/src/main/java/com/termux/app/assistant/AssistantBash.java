package com.termux.app.assistant;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Sandbox;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Starts an agent's command as a program on the phone: Termux's bash with the environment a
 * terminal's shell gets, as the leader of a group of its own, so that ending it ends what it started.
 * Neither it nor the bash of a chat's terminal ({@link #terminal}) reads the user's start-up files.
 */
public final class AssistantBash implements BashTool.Starter {
    private static final String SETSID = "/system/bin/setsid";
    /**
     * Stands before each program, for the lowest priority there is; what the program starts has it too. While the
     * launcher is on screen Android raises its main thread, and a chat's terminal, begun there, inherits that: a
     * large build in it took the frames of the launcher's own drawing.
     *
     * Termux's own, not the system's: started by {@link #SETSID}, a program of the system's loses LD_PRELOAD, and
     * without that no script runs that begins with {@code #!/usr/bin/env} or {@code #!/bin/sh}.
     */
    static final String NICE = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/nice";
    /** What a chat's own terminal starts with; installed by {@code TermuxShellIntegrationInstaller}. */
    private static final String SET_UP = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.termux/shell-integration/assistant.bash";
    /**
     * What the launcher (ADR 0036) and packages give every shell, as a login reads it: XDG_RUNTIME_DIR,
     * JAVA_HOME. Starting the services is left to the terminals: a stopped command would take them along.
     */
    private static final String LOGIN = "service-daemon() { :; }; for __file in \"${PREFIX:-/nowhere}\"/etc/profile.d/*.sh; do "
        + "[ -r \"$__file\" ] && . \"$__file\" >/dev/null 2>&1; done; unset __file; unset -f service-daemon; ";

    /**
     * Runs before the command, and then it: the programs people know in colour print in colour, but only
     * what goes straight to where the command's own output goes. In a pipe, a file or $(…) they print as
     * ever, so no script reads a colour. The model never sees one either ({@code PrintedText}).
     * ls alone needs a TERM with colours: under a dumb one it leaves them out whatever it is told.
     */
    static final String COLOURS = LOGIN
        + "__coloured() { [ -p /proc/self/fd/1 ] && [ /proc/self/fd/1 -ef /proc/$$/fd/1 ]; }; "
            + "ls() { if __coloured; then TERM=xterm command ls --color=always \"$@\"; else command ls \"$@\"; fi; }; "
            + "grep() { if __coloured; then command grep --color=always \"$@\"; else command grep \"$@\"; fi; }; "
            + "rg() { if __coloured; then command rg --color=always \"$@\"; else command rg \"$@\"; fi; }; "
            + "diff() { if __coloured; then command diff --color=always \"$@\"; else command diff \"$@\"; fi; }; "
            // Only what shows something: a hook of the others would read the colours.
            + "git() { case $1 in status|diff|log|show|branch) if __coloured; then command git -c color.ui=always \"$@\"; "
            + "return; fi;; esac; command git \"$@\"; }; "
            + "__command=$1; shift; eval \"$__command\"";

    private final Context appContext;

    public AssistantBash(@NonNull Context context) {
        appContext = context.getApplicationContext();
    }

    /** Whether a chat's terminal can be {@link #terminal}. */
    static boolean installed() {
        return shell().endsWith("/bash");
    }

    /**
     * What starts the bash of a chat's own terminal, the program first. Its set-up is a file it is
     * given, so nothing is typed at it, and no file of the user's can answer or print into it.
     * {@code lowest}: it and what it runs give way to everything else. {@code caller}: who a chat's launcherctl
     * there says it is; null for no chat.
     */
    @NonNull
    static List<String> terminal(boolean lowest, @Nullable String caller) {
        List<String> argv = lowest ? lowest() : new ArrayList<>();
        argv.add(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/env");
        for (Map.Entry<String, String> each : likeLogin().entrySet()) argv.add(each.getKey() + "=" + each.getValue());
        for (Map.Entry<String, String> each : says(caller).entrySet()) argv.add(each.getKey() + "=" + each.getValue());
        java.util.Collections.addAll(argv, shell(), "--noprofile", "--rcfile", SET_UP, "-i");
        return argv;
    }

    @NonNull
    private static List<String> lowest() {
        List<String> argv = new ArrayList<>();
        // From the highest, -20, this many steps are the lowest, 19; from anywhere else it stops there.
        if (new File(NICE).canExecute()) java.util.Collections.addAll(argv, NICE, "-n", "39");
        return argv;
    }

    /** What Termux's login, which the user's shells come from, sets for them. */
    @NonNull
    private static Map<String, String> likeLogin() {
        Map<String, String> sets = new java.util.TreeMap<>();
        sets.put("SHELL", shell());
        String preload = preload();
        if (preload != null) sets.put("LD_PRELOAD", preload);
        return sets;
    }

    private static boolean preloadTried;
    @Nullable private static String preload;

    /**
     * {@link TermuxShellEnvironment#execPreload} where programs start with it: on some devices they do
     * not, and login leaves it out there. Starts one to find out, once, so first called off the main thread.
     */
    @Nullable
    static synchronized String preload() {
        if (preloadTried) return preload;
        String library = TermuxShellEnvironment.execPreload();
        // Not installed yet: asked again.
        if (library == null) return null;
        preloadTried = true;
        try {
            ProcessBuilder tries = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/coreutils", "--coreutils-prog=true");
            tries.environment().put("LD_PRELOAD", library);
            Process process = tries.start();
            if (process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0) preload = library;
            else process.destroyForcibly();
        } catch (IOException e) {
            // As login: without it.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            preloadTried = false;
        }
        return preload;
    }

    /** The shell commands are written for: bash where it is installed, else what stands in for sh. */
    @NonNull
    public static String shell() {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        if (bash.canExecute()) return bash.getPath();
        File sh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        return sh.canExecute() ? sh.getPath() : "/system/bin/sh";
    }

    /**
     * A command that has bash tell what it runs, or sends its whole output elsewhere: the first would tell
     * of these functions too, and the second would take their colours along.
     */
    private static final java.util.regex.Pattern BARE =
        java.util.regex.Pattern.compile("\\bset\\s[^;&|\\n]*-\\w*x|\\bxtrace\\b|\\bexec\\s+\\d*&?>");

    @NonNull
    static List<String> argv(@NonNull String shell, @NonNull String command) {
        if (!shell.endsWith("/bash")) return java.util.Arrays.asList(shell, "-c", command);
        return BARE.matcher(command).find() ? java.util.Arrays.asList(shell, "-c", LOGIN + "exec \"$0\" -c \"$1\"", shell, command)
            : java.util.Arrays.asList(shell, "-c", COLOURS, "bash", command);
    }

    @NonNull
    @Override
    public Process start(@NonNull String command, @NonNull File directory) throws IOException {
        return start(command, directory, null);
    }

    @NonNull
    @Override
    public Process start(@NonNull String command, @NonNull File directory, long chatId) throws IOException {
        return start(command, directory, caller(chatId));
    }

    /** In a sandbox launcherctl is not there, and nothing tells the command which chat it is of. */
    @NonNull
    @Override
    public Process start(@NonNull String command, @NonNull ToolContext context) throws IOException {
        Sandbox sandbox = context.sandbox;
        if (sandbox == null) return start(command, context.workDir, context.chatId);
        String problem = sandbox.problem();
        if (problem != null) throw new IOException(problem);
        // A place to share is there before proot looks for it.
        for (File each : sandbox.shared) if (!each.isDirectory() && !each.mkdirs()) throw new IOException("Cannot make " + each);
        List<String> argv = own();
        argv.addAll(AssistantSandbox.argv(sandbox, context.workDir, command));
        ProcessBuilder builder = new ProcessBuilder(argv).directory(context.workDir).redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.clear();
        for (String[] each : AssistantSandbox.environment(sandbox)) environment.put(each[0], each[1]);
        return builder.start();
    }

    /** What stands before a command: a group of its own, and the lowest priority. */
    @NonNull
    private static List<String> own() {
        List<String> argv = new ArrayList<>();
        if (new File(SETSID).canExecute()) argv.add(SETSID);
        argv.addAll(lowest());
        return argv;
    }

    /**
     * What a chat's launcherctl says it is ({@code LAUNCHERCTL_CALLER}), as it has no pane of its own to
     * name: the panes it opens then stand together in one Workspace, and the user stays where they are.
     */
    @NonNull
    static String caller(long chatId) {
        return CALLER + chatId;
    }

    private static final String CALLER = "assistant-";

    /**
     * What proves which chat a program is of ({@code LAUNCHERCTL_CHAT}): anybody can call itself by another's name, or by the
     * id of its pane. Made anew each time the launcher starts, as what a chat started ends with it. Not called a key: an
     * agent may keep variables of such names from the commands it runs.
     */
    private static final Map<Long, String> PROOFS = new java.util.concurrent.ConcurrentHashMap<>();

    @NonNull
    static String proof(long chatId) {
        return PROOFS.computeIfAbsent(chatId, id -> java.util.UUID.randomUUID().toString());
    }

    /** The chat whose {@link #proof} that is; 0 for none. */
    static long provenBy(@NonNull String proof) {
        for (Map.Entry<Long, String> each : PROOFS.entrySet()) if (each.getValue().equals(proof)) return each.getKey();
        return 0L;
    }

    /** What launcherctl reads of whom it works for: nothing for null. */
    @NonNull
    private static Map<String, String> says(@Nullable String caller) {
        Map<String, String> out = new java.util.TreeMap<>();
        if (caller == null) return out;
        out.put("LAUNCHERCTL_CALLER", caller);
        long chat = chatOf(caller);
        if (chat > 0L) out.put("LAUNCHERCTL_CHAT", proof(chat));
        return out;
    }

    /** The chat {@link #caller} was said of; 0 for any other program. */
    static long chatOf(@NonNull String caller) {
        String number = caller.startsWith(CALLER) ? caller.substring(CALLER.length()) : "";
        return number.matches("[1-9][0-9]{0,17}") ? Long.parseLong(number) : 0L;
    }

    @NonNull
    private Process start(@NonNull String command, @NonNull File directory, @Nullable String caller) throws IOException {
        List<String> argv = own();
        argv.addAll(argv(shell(), command));
        ProcessBuilder builder = new ProcessBuilder(argv).directory(directory).redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.clear();
        environment.putAll(environment(directory));
        environment.putAll(says(caller));
        return builder.start();
    }

    /** Where the user has the program {@code name}, as their shell would find it; null for nowhere. */
    @Nullable
    public static File program(@NonNull String name) {
        for (String folder : new String[] {TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH}) {
            File file = new File(folder, name);
            if (file.isFile() && file.canExecute()) return file;
        }
        return null;
    }

    /** Starts a program of chat {@code chatId}'s that is talked with: what it complains of comes apart from what it says. */
    @NonNull
    Process converse(@NonNull List<String> argv, @NonNull File directory, @NonNull Map<String, String> more, long chatId) throws IOException {
        List<String> all = own();
        all.addAll(argv);
        ProcessBuilder builder = new ProcessBuilder(all).directory(directory);
        Map<String, String> environment = builder.environment();
        environment.clear();
        environment.putAll(environment(directory));
        environment.putAll(says(caller(chatId)));
        environment.putAll(more);
        return builder.start();
    }

    /** Runs {@code argv} to its end. What it printed when it failed, or that it was stopped; null when it did its work. */
    @Nullable
    String failure(@NonNull List<String> argv, @NonNull File directory, @NonNull java.util.function.BooleanSupplier gone) throws IOException {
        Process process = converse(argv, directory, java.util.Collections.emptyMap(), 0L);
        StringBuilder said = new StringBuilder();
        Thread reads = new Thread(() -> {
            try (java.io.InputStream in = process.getErrorStream()) {
                byte[] some = new byte[4096];
                for (int n; (n = in.read(some)) >= 0; ) synchronized (said) {
                    if (said.length() < 4096) said.append(new String(some, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                // Its end.
            }
        }, "program-err");
        reads.setDaemon(true);
        reads.start();
        try (java.io.InputStream out = process.getInputStream()) {
            process.getOutputStream().close();
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                while (out.available() > 0) out.skip(out.available());
                if (!gone.getAsBoolean()) continue;
                end(process);
                return "stopped";
            }
            reads.join(500L);
        } catch (InterruptedException e) {
            end(process);
            Thread.currentThread().interrupt();
            return "stopped";
        }
        if (process.exitValue() == 0) return null;
        synchronized (said) {
            String why = said.toString().trim();
            return why.isEmpty() ? "it ended with " + process.exitValue() : why;
        }
    }

    /** What programs that work in {@code directory} run with. */
    @NonNull
    Map<String, String> environment(@NonNull File directory) {
        return environment(new TermuxShellEnvironment().getEnvironment(appContext, false), directory);
    }

    /** {@code argv} for who starts it straight from the app: through a program of Termux's, without which no script is started. */
    @NonNull
    static List<String> loaded(@NonNull List<String> argv) {
        List<String> all = new ArrayList<>();
        all.add(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/env");
        all.addAll(argv);
        return all;
    }

    /** {@code termux}, Termux's environment, made a command's. */
    @NonNull
    static Map<String, String> environment(@NonNull Map<String, String> termux, @NonNull File directory) {
        termux.put("PATH", TermuxShellEnvironment.withUserPrograms(termux.get("PATH")));
        termux.putAll(likeLogin());
        termux.put("PWD", directory.getPath());
        // No terminal: programs that ask for one print plainly.
        termux.put("TERM", "dumb");
        return termux;
    }

    @Override
    public void end(@NonNull Process process) {
        int pid = ShellUtils.getPid(process);
        if (pid <= 1 || !new File(SETSID).canExecute()) {
            BashTool.Starter.super.end(process);
            return;
        }
        try {
            // The whole group: the shell, and what it started and left behind.
            Os.kill(-pid, OsConstants.SIGTERM);
            if (!process.waitFor(2, TimeUnit.SECONDS)) Os.kill(-pid, OsConstants.SIGKILL);
        } catch (ErrnoException e) {
            process.destroyForcibly();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
