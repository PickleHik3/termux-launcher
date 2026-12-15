package com.termux.terminal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Text a shell printed once, framed, and the pane resized afterwards: the resize path the
 * launcher's welcome ({@code motd.sh}) relies on. A narrower pane wraps every printed line longer
 * than itself onto the next row and a wider one joins them again, so a frame with a right edge
 * drawn to the print-time width tears, while a frame that is only a left edge with short corner
 * stubs keeps its glyphs in the first two columns at any width. Runs on the Standard engine;
 * {@link GhosttyWelcomeFrameReflowTest} runs the same cases on the Fast one.
 */
public class WelcomeFrameReflowTest extends TerminalTestCase {

    private static final String[] OPEN_FRAME = {
        "╭─ Apps",
        "│  tlstore   browse apps",
        "│  pkg       packages",
        "╰─",
    };

    private static final String[] CLOSED_BOX = {
        "╭─ Apps ────────────────╮",
        "│  tlstore   browse apps│",
        "╰───────────────────────╯",
    };

    /** Why the welcome has no right edge: printed at its full width, the box tears on narrowing. */
    public void testAClosedBoxAtTheFullWidthTearsWhenThePaneNarrows() {
        int width = CLOSED_BOX[1].length();
        print(width, CLOSED_BOX);
        resize(width - 4, 10);
        // Each line's last four columns, its right edge among them, start the next row.
        List<String> torn = new ArrayList<>();
        for (String line : CLOSED_BOX) {
            assertEquals(line, width, line.length());
            torn.add(line.substring(0, width - 4));
            torn.add(line.substring(width - 4));
        }
        assertEquals(torn, rows());
    }

    public void testAnOpenFrameKeepsItsGlyphsAtTheLeftAtEveryNarrowerWidth() {
        for (int columns = 25; columns >= 4; columns--) {
            print(26, OPEN_FRAME);
            resize(columns, 10);
            List<String> rows = rows();
            int framed = 0;
            for (String row : rows) {
                for (int i = 2; i < row.length(); i++)
                    assertFalse("at " + columns + ": " + rows, isFrame(row.charAt(i)));
                if (!row.isEmpty() && isFrame(row.charAt(0))) framed++;
            }
            assertEquals("at " + columns + ": " + rows, OPEN_FRAME.length, framed);
        }
    }

    public void testAnOpenFrameReadsAsPrintedOnceThePaneWidensAgain() {
        print(26, OPEN_FRAME);
        for (int columns = 25; columns >= 4; columns--) resize(columns, 10);
        for (int columns = 5; columns <= 26; columns++) resize(columns, 10);
        assertEquals(Arrays.asList(OPEN_FRAME), rows());
        resize(60, 10);
        assertEquals(Arrays.asList(OPEN_FRAME), rows());
    }

    /**
     * A narrow pane cuts a padded line inside its run of spaces, leaving a row of only spaces that
     * wraps on: it is part of the line, not a blank line, so widening joins the line up again
     * instead of breaking it there (the closed welcome box came back with its right edges on rows
     * of their own).
     */
    public void testARowOfOnlySpacesInsideAWrappedLineIsKeptThroughAResize() {
        print(12, "a         b|", "next");
        resize(3, 10);
        resize(12, 10);
        assertEquals(Arrays.asList("a         b|", "next"), rows());

        print(12, "a         b|", "next");
        for (int columns = 11; columns >= 2; columns--) resize(columns, 10);
        for (int columns = 3; columns <= 12; columns++) resize(columns, 10);
        assertEquals(Arrays.asList("a         b|", "next"), rows());
    }

    /** The frame printed at {@code columns} as a shell prints it: each line ends in CR LF. */
    private void print(int columns, String... lines) {
        withTerminalSized(columns, 10);
        for (String line : lines) enterString(line + "\r\n");
    }

    /** Every readable row, history included, trailing blanks and blank rows at the end dropped. */
    private List<String> rows() {
        TerminalContent content = mTerminal.getContent();
        String text = content.text(0, -content.historyRows(), content.columns() - 1,
            content.screenRows() - 1, false, false);
        List<String> rows = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        while (!rows.isEmpty() && rows.get(rows.size() - 1).isEmpty()) rows.remove(rows.size() - 1);
        return rows;
    }

    private static boolean isFrame(char c) {
        return c >= '─' && c <= '╿';
    }
}
