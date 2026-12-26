package com.termux.terminal;

public class ScreenBufferTest extends TerminalTestCase {

    public void testBasics() {
        TerminalBuffer screen = new TerminalBuffer(5, 3, 3);
        assertEquals("", screen.getTranscriptText());
        screen.setChar(0, 0, 'a', 0);
        assertEquals("a", screen.getTranscriptText());
        screen.setChar(0, 0, 'b', 0);
        assertEquals("b", screen.getTranscriptText());
        screen.setChar(2, 0, 'c', 0);
        assertEquals("b c", screen.getTranscriptText());
        screen.setChar(2, 2, 'f', 0);
        assertEquals("b c\n\n  f", screen.getTranscriptText());
        screen.blockSet(0, 0, 2, 2, 'X', 0);
    }

    public void testBlockSet() {
        TerminalBuffer screen = new TerminalBuffer(5, 3, 3);
        screen.blockSet(0, 0, 2, 2, 'X', 0);
        assertEquals("XX\nXX", screen.getTranscriptText());
        screen.blockSet(1, 1, 2, 2, 'Y', 0);
        assertEquals("XX\nXYY\n YY", screen.getTranscriptText());
    }

    /** Moving rows as objects leaves what copying their cells would, prompt marks and pictures included. */
    public void testShiftedRowsAreAsIfTheirCellsWereCopied() {
        java.util.Random random = new java.util.Random(11);
        for (int round = 0; round < 500; round++) {
            TerminalBuffer shifted = new TerminalBuffer(4, 12, 6), copied = new TerminalBuffer(4, 12, 6);
            for (int row = 0; row < 6; row++) {
                boolean wrap = random.nextBoolean(), mark = random.nextBoolean(), picture = random.nextBoolean();
                for (TerminalBuffer screen : new TerminalBuffer[]{shifted, copied}) {
                    screen.setChar(1, row, 'a' + row, row);
                    if (wrap) screen.setLineWrap(row);
                    if (mark) screen.setShellIntegrationMark(row, TerminalRow.MARK_PROMPT_START);
                    if (picture) lineAt(screen, row).addKittyPlacement(new KittyPlacement(1, row));
                }
            }
            int top = random.nextInt(6), bottom = top + 1 + random.nextInt(6 - top);
            int by = 1 + random.nextInt(bottom - top), kept = bottom - top - by;
            boolean down = random.nextBoolean();
            shifted.shiftRows(top, bottom, down ? by : -by, 9);
            copied.blockCopy(0, down ? top : top + by, 4, kept, 0, down ? top + by : top);
            copied.blockSet(0, down ? top : top + kept, 4, by, ' ', 9);
            assertEquals("rows " + top + " to " + bottom + (down ? " down " : " up ") + by, describe(copied), describe(shifted));
        }
    }

    private static TerminalRow lineAt(TerminalBuffer screen, int row) {
        return screen.mLines[screen.externalToInternalRow(row)];
    }

    private static String describe(TerminalBuffer screen) {
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < 6; row++) {
            TerminalRow line = lineAt(screen, row);
            text.append(line.mText, 0, line.getSpaceUsed()).append(" style ").append(line.getStyle(1))
                .append(" wrap ").append(line.mLineWrap).append(" mark ").append(line.mShellIntegrationMark).append(" pictures");
            if (line.mKittyPlacements != null)
                for (KittyPlacement picture : line.mKittyPlacements)
                    text.append(' ').append(picture.placementId).append(picture.anchor == line ? "" : " adrift");
            text.append('\n');
        }
        return text.toString();
    }

    /** With no transcript to pull down, an anchored growth adds its rows below, not above. */
    public void testBottomAnchoredExpansionWithoutHistoryAddsBlankRowsBelow() {
        TerminalBuffer screen = new TerminalBuffer(5, 10, 3);
        screen.setChar(0, 0, 'a', TextStyle.NORMAL);
        screen.setChar(0, 2, 'p', TextStyle.NORMAL);
        int[] cursor = {0, 2};

        screen.resize(5, 5, 10, cursor, TextStyle.NORMAL, false);

        assertEquals(2, cursor[1]);
        assertEquals("a\n\np", screen.getSelectedText(0, 0, 4, 2, false));
        assertTrue(screen.getSelectedText(0, 3, 4, 4, false).trim().isEmpty());
    }

    public void testGetSelectedText() {
        withTerminalSized(5, 3).enterString("ABCDEFGHIJ").assertLinesAre("ABCDE", "FGHIJ", "     ");
        assertEquals("AB", mTerminal.getSelectedText(0, 0, 1, 0));
        assertEquals("BC", mTerminal.getSelectedText(1, 0, 2, 0));
        assertEquals("CDE", mTerminal.getSelectedText(2, 0, 4, 0));
        assertEquals("FG", mTerminal.getSelectedText(0, 1, 1, 1));
        assertEquals("GH", mTerminal.getSelectedText(1, 1, 2, 1));
        assertEquals("HIJ", mTerminal.getSelectedText(2, 1, 4, 1));
        assertEquals("ABCDEFG", mTerminal.getSelectedText(0, 0, 1, 1));
        withTerminalSized(5, 3).enterString("ABCDE\r\nFGHIJ").assertLinesAre("ABCDE", "FGHIJ", "     ");
        assertEquals("ABCDE\nFG", mTerminal.getSelectedText(0, 0, 1, 1));
    }

    public void testGetSelectedTextJoinFullLines() {
        withTerminalSized(5, 3).enterString("ABCDE\r\nFG");
        assertEquals("ABCDEFG", mTerminal.getScreen().getSelectedText(0, 0, 1, 1, true, true));
        withTerminalSized(5, 3).enterString("ABC\r\nFG");
        assertEquals("ABC\nFG", mTerminal.getScreen().getSelectedText(0, 0, 1, 1, true, true));
    }

    public void testGetWordAtLocation() {
        withTerminalSized(5, 3).enterString("ABCDEFGHIJ\r\nKLMNO");
        assertEquals("ABCDEFGHIJKLMNO", mTerminal.getScreen().getWordAtLocation(0, 0));
        assertEquals("ABCDEFGHIJKLMNO", mTerminal.getScreen().getWordAtLocation(4, 1));
        assertEquals("ABCDEFGHIJKLMNO", mTerminal.getScreen().getWordAtLocation(4, 2));
        withTerminalSized(5, 3).enterString("ABC DEF GHI ");
        assertEquals("ABC", mTerminal.getScreen().getWordAtLocation(0, 0));
        assertEquals("", mTerminal.getScreen().getWordAtLocation(3, 0));
        assertEquals("DEF", mTerminal.getScreen().getWordAtLocation(4, 0));
        assertEquals("DEF", mTerminal.getScreen().getWordAtLocation(0, 1));
        assertEquals("DEF", mTerminal.getScreen().getWordAtLocation(1, 1));
        assertEquals("GHI", mTerminal.getScreen().getWordAtLocation(0, 2));
        assertEquals("", mTerminal.getScreen().getWordAtLocation(1, 2));
        assertEquals("", mTerminal.getScreen().getWordAtLocation(2, 2));
    }
}
