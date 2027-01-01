package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** Which lines a change takes from a text and which it gives it, in the order they stand. */
public final class LineDiff {
    /** Of the lines between the first and the last that differ, old times new: beyond this all of them are told as changed. */
    private static final long COMPARED_MOST = 1_000_000L;

    /** The lines that go, after "- ", and those that come, after "+ ". */
    @NonNull final List<String> lines = new ArrayList<>();
    public int plus, minus;
    /** Of each of {@link #lines}, how many lines stand before it in the old text and in the new one. */
    private final List<int[]> at = new ArrayList<>();
    /** The old text. */
    private final List<String> was = new ArrayList<>();
    private int now;

    private LineDiff() {
    }

    @NonNull
    static LineDiff of(@NonNull String before, @NonNull String after) {
        LineDiff diff = new LineDiff();
        diff.goesOn(before, after);
        return diff;
    }

    /** The two texts go on with {@code before} and {@code after}: whole lines, so that places far apart are not compared with each other. */
    void goesOn(@NonNull String before, @NonNull String after) {
        String[] old = lines(before), now = lines(after);
        int a0 = was.size(), b0 = this.now;
        java.util.Collections.addAll(was, old);
        this.now += now.length;
        int from = 0, a = old.length, b = now.length;
        while (from < a && from < b && old[from].equals(now[from])) from++;
        while (a > from && b > from && old[a - 1].equals(now[b - 1])) {
            a--;
            b--;
        }
        int n = a - from, m = b - from;
        if ((long) n * m > COMPARED_MOST) {
            for (int i = from; i < a; i++) takes(old[i], a0 + i, b0 + from);
            for (int i = from; i < b; i++) gives(now[i], a0 + a, b0 + i);
            return;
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
                takes(old[from + i], a0 + from + i++, b0 + from + j);
            } else {
                gives(now[from + j], a0 + from + i, b0 + from + j++);
            }
        }
    }

    private void takes(String line, int before, int after) {
        minus++;
        lines.add("- " + line);
        at.add(new int[] {before, after});
    }

    private void gives(String line, int before, int after) {
        plus++;
        lines.add("+ " + line);
        at.add(new int[] {before, after});
    }

    /** The most of one line in {@link #numbered}. */
    private static final int LINE_MOST = 400;

    /**
     * The whole change for a view that numbers its lines: those that go and come, and after "  " the one that stays before
     * and after them. Over the first, and wherever some are left out, "@ 12 14": the next one's number in the old text and in
     * the new. It ends after {@code most} characters, saying how many lines more there are.
     */
    @NonNull
    public String numbered(int most) {
        StringBuilder out = new StringBuilder();
        // Where what is told so far ends in the old text.
        int a = 0;
        for (int k = 0; k < lines.size(); k++) {
            int i = at.get(k)[0], j = at.get(k)[1];
            if (out.length() > most) return out.append("@\n  … ").append(lines.size() - k).append(" more lines").toString();
            if (k == 0 && i <= 1) out.append("@ 1 1\n");
            if (k > 0 && a < i) stays(out, a++);
            if (a < i) {
                if (a < i - 1) out.append("@ ").append(i).append(' ').append(j).append('\n');
                stays(out, i - 1);
            }
            String line = lines.get(k);
            out.append(cut(line)).append('\n');
            a = line.charAt(0) == '-' ? i + 1 : i;
        }
        if (!lines.isEmpty() && a < was.size()) stays(out, a);
        return out.length() == 0 ? "" : out.substring(0, out.length() - 1);
    }

    private void stays(StringBuilder out, int line) {
        out.append(cut("  " + was.get(line))).append('\n');
    }

    private static String cut(String line) {
        return line.length() <= LINE_MOST ? line : line.substring(0, LINE_MOST) + " …";
    }

    /** The lines of {@code text}: a line break at its end begins no other. */
    @NonNull
    static String[] lines(@NonNull String text) {
        if (text.isEmpty()) return new String[0];
        return (text.endsWith("\n") ? text.substring(0, text.length() - 1) : text).split("\n", -1);
    }
}
