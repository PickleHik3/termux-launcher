package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** Which lines a change takes from a text and which it gives it, in the order they stand. */
final class LineDiff {
    /** Of the lines between the first and the last that differ, old times new: beyond this all of them are told as changed. */
    private static final long COMPARED_MOST = 1_000_000L;

    /** The lines that go, after "- ", and those that come, after "+ ". */
    @NonNull final List<String> lines = new ArrayList<>();
    int plus, minus;

    private LineDiff() {
    }

    @NonNull
    static LineDiff of(@NonNull String before, @NonNull String after) {
        String[] old = lines(before), now = lines(after);
        LineDiff diff = new LineDiff();
        int from = 0, a = old.length, b = now.length;
        while (from < a && from < b && old[from].equals(now[from])) from++;
        while (a > from && b > from && old[a - 1].equals(now[b - 1])) {
            a--;
            b--;
        }
        int n = a - from, m = b - from;
        if ((long) n * m > COMPARED_MOST) {
            for (int i = from; i < a; i++) diff.takes(old[i]);
            for (int i = from; i < b; i++) diff.gives(now[i]);
            return diff;
        }
        // The longest run of lines both have, counted from the end.
        int[][] same = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                same[i][j] = old[from + i].equals(now[from + j]) ? same[i + 1][j + 1] + 1 : Math.max(same[i + 1][j], same[i][j + 1]);
            }
        }
        int i = 0, j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && old[from + i].equals(now[from + j])) {
                i++;
                j++;
            } else if (i < n && (j == m || same[i + 1][j] >= same[i][j + 1])) {
                diff.takes(old[from + i++]);
            } else {
                diff.gives(now[from + j++]);
            }
        }
        return diff;
    }

    private void takes(String line) {
        minus++;
        lines.add("- " + line);
    }

    private void gives(String line) {
        plus++;
        lines.add("+ " + line);
    }

    /** The lines of {@code text}: a line break at its end begins no other. */
    @NonNull
    static String[] lines(@NonNull String text) {
        if (text.isEmpty()) return new String[0];
        return (text.endsWith("\n") ? text.substring(0, text.length() - 1) : text).split("\n", -1);
    }
}
