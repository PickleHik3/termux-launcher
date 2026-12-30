package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Random;

public class LineDiffTest {
    private static String diff(String before, String after) {
        LineDiff diff = LineDiff.of(before, after);
        return diff.plus + " " + diff.minus + ": " + String.join(", ", diff.lines);
    }

    @Test
    public void onlyWhatChangedIsTold() {
        assertEquals("1 1: - b, + x", diff("a\nb\nc\n", "a\nx\nc\n"));
        assertEquals("2 0: + x, + y", diff("a\nb", "a\nx\nb\ny"));
        assertEquals("0 1: - b", diff("a\nb\n", "a\n"));
        assertEquals("0 0: ", diff("a\nb", "a\nb\n"));
        assertEquals("1 0: + a", diff("", "a\n"));
        assertEquals("0 2: - a, - ", diff("a\n\n", ""));
        assertEquals("one that moved goes and comes", "1 1: - a, + a", diff("a\nb\nc", "b\nc\na"));
    }

    /** What it takes and gives, done to the old text, is the new one; and no more than is needed is told. */
    @Test
    public void theLinesAreTheWholeChange() {
        Random random = new Random(7);
        for (int n = 0; n < 2000; n++) {
            StringBuilder[] texts = {new StringBuilder(), new StringBuilder()};
            for (StringBuilder text : texts) for (int i = random.nextInt(8); i > 0; i--) text.append((char) ('a' + random.nextInt(4))).append('\n');
            String before = texts[0].toString(), after = texts[1].toString();
            LineDiff diff = LineDiff.of(before, after);
            int[] old = new int[4], now = new int[4], told = new int[4];
            for (char c : before.toCharArray()) if (c != '\n') old[c - 'a']++;
            for (char c : after.toCharArray()) if (c != '\n') now[c - 'a']++;
            for (String line : diff.lines) told[line.charAt(2) - 'a'] += line.charAt(0) == '+' ? 1 : -1;
            for (int i = 0; i < 4; i++) assertEquals(before + "to\n" + after, now[i] - old[i], told[i]);
            assertEquals(LineDiff.lines(after).length - LineDiff.lines(before).length, diff.plus - diff.minus);
            if (before.equals(after)) assertEquals(0, diff.lines.size());
        }
    }

    /** Comparing two long files line by line would take the phone's memory. */
    @Test
    public void aVeryLargeChangeIsToldWhole() {
        StringBuilder before = new StringBuilder(), after = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            before.append("a").append(i).append('\n');
            after.append("b").append(i).append('\n');
        }
        LineDiff diff = LineDiff.of(before.toString(), after.toString());
        assertEquals(3000, diff.plus);
        assertEquals(3000, diff.minus);
    }
}
