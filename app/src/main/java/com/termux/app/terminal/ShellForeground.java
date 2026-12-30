package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Whether a pane's shell sits at its prompt or has a program in front of it, from the shell's own
 * {@code /proc/<pid>/stat}. That needs no privileged backend: the shell is this app's child, so
 * {@code hidepid} does not hide it. Only the foreground process group is compared with the shell's
 * pid; no process name is read, so a wrapper ({@code proot-distro}, {@code sh}) cannot mislead it.
 * {@link #waitingShell} alone goes by name.
 */
public final class ShellForeground {

    private static final Set<String> SHELLS = new HashSet<>(Arrays.asList("sh", "bash", "dash", "ash",
        "zsh", "fish", "ksh", "mksh", "tcsh", "nu", "elvish", "xonsh", "login"));

    private ShellForeground() {}

    /**
     * True when only the shell is running, false when a program is in front of it, null when the
     * stat file could not be read or parsed: never guessed.
     */
    @Nullable
    public static Boolean isIdle(int shellPid) {
        return readIsIdle(new File("/proc/" + shellPid + "/stat"), shellPid);
    }

    /**
     * Whether anything the shell started is still there but for {@code besides}, in front or behind it. Reads every process
     * of this app that {@code /proc} shows: not for the main thread.
     */
    public static boolean hasChildren(int shellPid, int besides) {
        String[] names = new File("/proc").list((dir, name) -> !name.isEmpty() && Character.isDigit(name.charAt(0)));
        if (names == null) return false;
        for (String name : names) {
            if (name.equals(String.valueOf(besides))) continue;
            try (BufferedReader reader = new BufferedReader(new FileReader("/proc/" + name + "/stat"))) {
                String line = reader.readLine();
                int close = line == null ? -1 : line.lastIndexOf(')');
                if (close < 0) continue;
                String[] fields = line.substring(close + 1).trim().split(" ");
                // State, then the parent. A process that ended and waits to be read counts no more.
                if (fields.length > 1 && !"Z".equals(fields[0]) && fields[1].equals(String.valueOf(shellPid))) return true;
            } catch (IOException | RuntimeException e) {
                // It ended between the list and the look.
            }
        }
        return false;
    }

    public static boolean isShell(@NonNull String name) {
        return SHELLS.contains(name);
    }

    /** The name of the shell {@code line}, a process's command line, starts with nothing given to run; null for anything else. */
    @Nullable
    public static String waitingShell(@NonNull List<String> line) {
        // "/data/.../bin/fish" and a login shell's "-fish" are both fish.
        String name = line.isEmpty() ? "" : line.get(0).substring(line.get(0).lastIndexOf('/') + 1);
        if (name.startsWith("-")) name = name.substring(1);
        if (!isShell(name)) return null;
        for (int i = 1; i < line.size(); i++) {
            String word = line.get(i);
            // Its start-up file is nothing it was given to run.
            if (word.equals("--rcfile") || word.equals("--init-file")) i++;
            else if (word.equals("-c") || !word.startsWith("-")) return null;
        }
        return name;
    }

    /**
     * {@link #waitingShell(List)} for process {@code pid}; null too when it cannot be read, or is a job its
     * shell runs in a copy of itself ("(make; make test)"), which has the very same command line.
     */
    @Nullable
    public static String waitingShell(int pid) {
        String line = firstLine("/proc/" + pid + "/cmdline"), stat = line == null ? null : firstLine("/proc/" + pid + "/stat");
        if (stat == null) return null;
        // State, then the parent.
        String[] fields = stat.substring(stat.lastIndexOf(')') + 1).trim().split(" ");
        if (fields.length < 2 || line.equals(firstLine("/proc/" + fields[1] + "/cmdline"))) return null;
        return waitingShell(Arrays.asList(line.split("\0")));
    }

    /**
     * Whether shell {@code pid} waits for something it runs. {@link #front} tells that too, but not of what its start-up
     * file runs: bash gives that no group of its own, so tmux from there looks like the shell. False when it cannot be told.
     */
    public static boolean waitsForAProgram(int pid) {
        String in = firstLine("/proc/" + pid + "/wchan");
        return in != null && isWait(in);
    }

    /** Of the kernel's own names for where a process sleeps: bash waits in the first, zsh and mksh for the signal that it ended. */
    static boolean isWait(@NonNull String in) {
        return in.contains("do_wait") || in.contains("wait4") || in.contains("waitid") || in.contains("sigsuspend");
    }

    @Nullable
    private static String firstLine(@NonNull String file) {
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            return reader.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * {@code tpgid} (the 8th field; comm is skipped over since it can itself contain spaces and
     * parentheses) against {@code pid}: equal means the shell is its own foreground.
     */
    @Nullable
    static Boolean readIsIdle(@NonNull File stat, int pid) {
        Integer front = readFront(stat, pid);
        return front == null ? null : front == pid;
    }

    /** The process group in front in the shell's terminal, {@code shellPid} for the shell itself; null when it cannot be read. */
    @Nullable
    public static Integer front(int shellPid) {
        return readFront(new File("/proc/" + shellPid + "/stat"), shellPid);
    }

    @Nullable
    private static Integer readFront(@NonNull File stat, int pid) {
        String line;
        try (BufferedReader reader = new BufferedReader(new FileReader(stat))) {
            line = reader.readLine();
        } catch (IOException | RuntimeException e) {
            return null;
        }
        if (line == null) return null;
        int close = line.lastIndexOf(')');
        if (close < 0) return null;
        String[] fields = line.substring(close + 1).trim().split(" ");
        if (fields.length < 6) return null;
        try {
            int tpgid = Integer.parseInt(fields[5]);
            return tpgid < 1 ? pid : tpgid;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
