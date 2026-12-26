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
     * {@code tpgid} (the 8th field; comm is skipped over since it can itself contain spaces and
     * parentheses) against {@code pid}: equal means the shell is its own foreground.
     */
    @Nullable
    static Boolean readIsIdle(@NonNull File stat, int pid) {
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
            return tpgid == pid || tpgid < 1;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
