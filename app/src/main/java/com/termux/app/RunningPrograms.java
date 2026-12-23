package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.sound.LauncherSound;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The processes this app may see in /proc, and whether any of them is a program at work: a build,
 * an editor, a server, a job left in the background or let go by its shell. Android counts each of
 * them against the app, whoever started it. A shell waiting at its prompt is none, nor is what only
 * waits on others: the launcher's sound pieces and agents such as ssh-agent.
 */
final class RunningPrograms {

    private static final Set<String> SHELLS = new HashSet<>(Arrays.asList("sh", "bash", "dash", "ash",
        "zsh", "fish", "ksh", "mksh", "tcsh", "nu", "elvish", "xonsh", "login"));
    private static final Set<String> HELPERS = new HashSet<>(Arrays.asList("ssh-agent", "gpg-agent",
        "dbus-daemon"));

    /** Command lines and parents by pid. A process that has ended has no command line. */
    @NonNull final Map<Integer, List<String>> argv;
    @NonNull final Map<Integer, Integer> parents;
    /** The ones on the processor as they were read. */
    @NonNull private final Set<Integer> busy;

    RunningPrograms(@NonNull Map<Integer, List<String>> argv, @NonNull Map<Integer, Integer> parents,
                    @NonNull Set<Integer> busy) {
        this.argv = argv;
        this.parents = parents;
        this.busy = busy;
    }

    /** Reads /proc: a few small files for each process. Null when it cannot be listed. */
    @Nullable
    static RunningPrograms read() {
        String[] entries = new File("/proc").list();
        if (entries == null) return null;
        Map<Integer, List<String>> argv = new HashMap<>();
        Map<Integer, Integer> parents = new HashMap<>();
        Set<Integer> busy = new HashSet<>();
        for (String entry : entries) {
            int pid;
            try {
                pid = Integer.parseInt(entry);
            } catch (NumberFormatException notAPid) {
                continue;
            }
            byte[] raw = readProc(pid, "cmdline", 8192);
            if (raw != null) argv.put(pid, LauncherSound.parseCmdline(raw, raw.length));
            byte[] stat = readProc(pid, "stat", 1024);
            if (stat == null) continue;
            // "pid (comm) S ppid ...": comm may hold spaces and parentheses, so cut after the last one.
            String text = new String(stat, StandardCharsets.UTF_8);
            int close = text.lastIndexOf(')');
            String[] fields = close < 0 ? new String[0] : text.substring(close + 1).trim().split(" ");
            if (fields.length < 2) continue;
            if (fields[0].equals("R")) busy.add(pid);
            try {
                parents.put(pid, Integer.parseInt(fields[1]));
            } catch (NumberFormatException ignored) {
            }
        }
        return new RunningPrograms(argv, parents, busy);
    }

    /**
     * Whether a program is at work.
     *
     * @param sessions the pids the terminal's sessions started
     * @param packageName the app's own processes carry it, and so do its plugins'
     */
    boolean any(@NonNull Collection<Integer> sessions, @NonNull String packageName) {
        Set<Integer> idle = new HashSet<>(LauncherSound.spares(argv, parents));
        for (int session : sessions) addIdleShell(session, idle);
        for (Map.Entry<Integer, List<String>> process : argv.entrySet()) {
            List<String> line = process.getValue();
            if (line.isEmpty() || line.get(0).isEmpty() || idle.contains(process.getKey())) continue;
            String name = nameOf(line);
            if (!isApp(line.get(0), packageName) && !HELPERS.contains(name) && !name.startsWith("gitstatusd"))
                return true;
        }
        return false;
    }

    /**
     * A session's shell with nothing to run, and a shell waiting inside it; in the Nix edition the
     * first stands inside a proot. A loop typed at the prompt is the shell itself, on the processor.
     */
    private void addIdleShell(int pid, @NonNull Set<Integer> idle) {
        List<String> line = argv.get(pid);
        if (line == null || line.isEmpty() || busy.contains(pid)) return;
        if (!nameOf(line).startsWith("proot")) {
            if (!SHELLS.contains(nameOf(line))) return;
            for (String word : line.subList(1, line.size()))
                if (word.equals("-c") || !word.startsWith("-")) return;
        }
        if (!idle.add(pid)) return;
        // A job the shell runs in a copy of itself has the very same command line: that is work.
        for (Map.Entry<Integer, List<String>> child : argv.entrySet())
            if (Integer.valueOf(pid).equals(parents.get(child.getKey())) && !line.equals(child.getValue()))
                addIdleShell(child.getKey(), idle);
    }

    /** "/data/.../bin/fish" and a login shell's "-fish" are both fish. */
    @NonNull
    private static String nameOf(@NonNull List<String> line) {
        String name = line.get(0);
        name = name.substring(name.lastIndexOf('/') + 1);
        return name.startsWith("-") ? name.substring(1) : name;
    }

    private static boolean isApp(@NonNull String name, @NonNull String packageName) {
        return name.equals(packageName) || name.startsWith(packageName + ":") || name.startsWith(packageName + ".");
    }

    /**
     * The handle of the pane in which something asks for {@code action} just now: {@code am}, which has
     * the action in its command line, or a shell running {@code script}. Its environment names its
     * pane. Null when nothing asks, or from outside every pane.
     */
    @Nullable
    static String paneAsking(@NonNull String action, @NonNull String script) {
        String[] entries = new File("/proc").list();
        if (entries == null) return null;
        for (String entry : entries) {
            if (entry.isEmpty() || !Character.isDigit(entry.charAt(0))) continue;
            int pid;
            try {
                pid = Integer.parseInt(entry);
            } catch (NumberFormatException notAPid) {
                continue;
            }
            byte[] raw = readProc(pid, "cmdline", 8192);
            if (raw == null || !asks(LauncherSound.parseCmdline(raw, raw.length), action, script)) continue;
            byte[] environment = readProc(pid, "environ", 1 << 17);
            String pane = environment == null ? null : paneIn(new String(environment, StandardCharsets.UTF_8));
            if (pane != null) return pane;
        }
        return null;
    }

    private static boolean asks(@NonNull List<String> line, @NonNull String action, @NonNull String script) {
        for (int i = 0; i < line.size(); i++) {
            String word = line.get(i);
            if (word.equals(action)) return true;
            if (i > 0 && word.substring(word.lastIndexOf('/') + 1).equals(script)
                && SHELLS.contains(nameOf(line.subList(i - 1, i)))) return true;
        }
        return false;
    }

    /** The pane named in {@code environment}, as /proc has it: entries that each end with a NUL. */
    @Nullable
    private static String paneIn(@NonNull String environment) {
        String key = TermuxShellEnvironment.ENV_LAUNCHER_PANE + "=";
        for (String variable : environment.split("\0"))
            if (variable.startsWith(key) && variable.length() > key.length()) return variable.substring(key.length());
        return null;
    }

    /** The first {@code limit} bytes of {@code /proc/<pid>/<name>}, or null when unreadable. */
    @Nullable
    private static byte[] readProc(int pid, @NonNull String name, int limit) {
        try (FileInputStream in = new FileInputStream("/proc/" + pid + "/" + name)) {
            byte[] buffer = new byte[limit];
            int length = 0;
            int read;
            while (length < limit && (read = in.read(buffer, length, limit - length)) > 0)
                length += read;
            return Arrays.copyOf(buffer, length);
        } catch (Exception e) {
            return null;
        }
    }
}
