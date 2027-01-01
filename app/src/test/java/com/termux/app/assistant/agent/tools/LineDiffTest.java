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

    @Test
    public void theLinesAreNumberedWithTheOneBeforeAndAfter() {
        assertEquals("@ 1 1\n+ a\n+ b", LineDiff.of("", "a\nb\n").numbered(1000));
        assertEquals("@ 1 1\n  a\n- b\n+ x\n  c", LineDiff.of("a\nb\nc\nd\n", "a\nx\nc\nd\n").numbered(1000));
        assertEquals("one line between them stands once", "@ 1 1\n- a\n  b\n- c", LineDiff.of("a\nb\nc", "b").numbered(1000));
        assertEquals("@ 1 1\n+ x\n  1\n@ 8 9\n  8\n- 9\n+ y", LineDiff.of("1\n2\n3\n4\n5\n6\n7\n8\n9\n", "x\n1\n2\n3\n4\n5\n6\n7\n8\ny\n").numbered(1000));
        assertEquals("", LineDiff.of("a", "a").numbered(1000));
        assertEquals("@ 1 1\n+ a\n+ b\n@\n  … 2 more lines", LineDiff.of("", "a\nb\nc\nd").numbered(12));
    }

    /** Every number is its line's: read off the texts themselves. */
    @Test
    public void theNumbersAreRight() {
        Random random = new Random(11);
        for (int n = 0; n < 2000; n++) {
            StringBuilder[] texts = {new StringBuilder(), new StringBuilder()};
            LineDiff diff = LineDiff.of("", "");
            for (int part = random.nextInt(3); part >= 0; part--) {
                StringBuilder[] parts = {new StringBuilder(), new StringBuilder()};
                for (StringBuilder text : parts) for (int i = random.nextInt(9); i > 0; i--) text.append((char) ('a' + random.nextInt(3))).append('\n');
                diff.goesOn(parts[0].toString(), parts[1].toString());
                for (int i = 0; i < 2; i++) texts[i].append(parts[i]);
            }
            String[] old = LineDiff.lines(texts[0].toString()), now = LineDiff.lines(texts[1].toString());
            int a = 0, b = 0, plus = 0, minus = 0;
            for (String line : diff.numbered(100_000).split("\n")) {
                if (line.isEmpty()) continue;
                String what = texts[0] + "to\n" + texts[1] + diff.numbered(100_000);
                if (line.startsWith("@")) {
                    a = Integer.parseInt(line.split(" ")[1]);
                    b = Integer.parseInt(line.split(" ")[2]);
                    continue;
                }
                if (line.charAt(0) != '+') assertEquals(what, old[a++ - 1], line.substring(2));
                if (line.charAt(0) != '-') assertEquals(what, now[b++ - 1], line.substring(2));
                if (line.charAt(0) == '+') plus++;
                if (line.charAt(0) == '-') minus++;
            }
            assertEquals(diff.plus, plus);
            assertEquals(diff.minus, minus);
        }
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
