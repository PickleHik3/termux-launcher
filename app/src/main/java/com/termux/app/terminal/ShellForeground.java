package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/**
 * Whether a pane's shell sits at its prompt or has a program in front of it, from the shell's own
 * {@code /proc/<pid>/stat}. That needs no privileged backend: the shell is this app's child, so
 * {@code hidepid} does not hide it. Only the foreground process group is compared with the shell's
 * pid; no process name is read, so a wrapper ({@code proot-distro}, {@code sh}) cannot mislead it.
 */
public final class ShellForeground {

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
