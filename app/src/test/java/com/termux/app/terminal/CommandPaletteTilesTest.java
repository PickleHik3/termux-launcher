package com.termux.app.terminal;

import static com.termux.app.terminal.CommandPaletteTiles.Way.DOWN;
import static com.termux.app.terminal.CommandPaletteTiles.Way.LEFT;
import static com.termux.app.terminal.CommandPaletteTiles.Way.RIGHT;
import static com.termux.app.terminal.CommandPaletteTiles.Way.UP;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CommandPaletteTilesTest {

    private static final float DENSITY = 3f;

    private float[] up;
    private float[] height;
    private int[] column;
    private float content;

    /** Lays out {@code entry} at 46dp a tile and 24dp a label. */
    private void layout(int columns, boolean... entry) {
        height = new float[entry.length];
        for (int i = 0; i < entry.length; i++) height[i] = entry[i] ? 46f : 24f;
        up = new float[entry.length];
        column = new int[entry.length];
        content = CommandPaletteTiles.layout(entry, height, entry.length, columns, up, column);
    }

    @Test
    public void linesFillFromTheSearchLineUp() {
        layout(2, all(5));
        assertArrayEquals(new int[] {0, 1, 0, 1, 0}, column);
        assertArrayEquals(new float[] {8f, 8f, 60f, 60f, 112f}, up, 0.01f);
        assertEquals(112f + 46f + 8f, content, 0.01f);
    }

    /** A category's name stands above its own tiles, and the next category starts a new line. */
    @Test
    public void aLabelStandsOverTheTilesItHeads() {
        layout(2, false, true, true, true, false, true);
        assertArrayEquals(new int[] {0, 0, 1, 0, 0, 0}, column);
        assertArrayEquals(new float[] {112f, 8f, 8f, 60f, 194f, 142f}, up, 0.01f);
        assertEquals(194f + 24f + 8f, content, 0.01f);
    }

    @Test
    public void nothingToShowTakesNoRoom() {
        layout(2);
        assertEquals(0f, content, 0f);
        assertEquals(0f, wanted(), 0f);
    }

    @Test
    public void theCardGrowsToFourLinesThenScrolls() {
        layout(2, all(4));
        assertEquals("two lines ask for two", content, wanted(), 0f);
        layout(2, all(8));
        assertEquals("four lines whole", 218f, wanted(), 0.01f);
        layout(2, all(9));
        assertEquals("up to the fifth line's own edge", up[8], wanted(), 0.01f);
    }

    /** Typing {@code >}: categories shift the lines, and the top tiles stood cut on the card's edge. */
    @Test
    public void labelsNeverLeaveALineCutAtTheCardsEdge() {
        layout(2, false, true, true, false, true, true, false, true, true, false, true, true);
        assertEquals("the gap over the third category's tiles", up[7] + 46f + 6f, wanted(), 0.01f);
    }

    private float wanted() {
        return CommandPaletteTiles.wantedHeight(up, height, up.length, content, 46f);
    }

    @Test
    public void aPhoneTakesTwoAWideCardMoreAndLargeTextOne() {
        assertEquals(2, CommandPaletteTiles.columnsFor(344f, 1f));
        assertEquals(2, CommandPaletteTiles.columnsFor(395f, 1.3f));
        assertEquals("a 360dp phone, one step up", 2, CommandPaletteTiles.columnsFor(344f, 1.15f));
        assertEquals("a 360dp phone, large text", 2, CommandPaletteTiles.columnsFor(344f, 1.3f));
        assertEquals("a 320dp screen", 2, CommandPaletteTiles.columnsFor(304f, 1f));
        assertEquals("a large phone keeps two", 2, CommandPaletteTiles.columnsFor(464f, 1f));
        assertEquals(1, CommandPaletteTiles.columnsFor(344f, 2f));
        assertEquals(4, CommandPaletteTiles.columnsFor(900f, 1f));
        assertEquals("the tiles fill the card", 395f, 20f + 6f + 2f * CommandPaletteTiles.tileWidth(395f, 2), 0.01f);
    }

    @Test
    public void aTileAlreadyInViewKeepsTheScroll() {
        assertEquals(40f, CommandPaletteTiles.scrollToShow(40f, 100f, 80f, 1000f, 300f, 26f), 0f);
    }

    @Test
    public void aTileAboveTheEdgeScrollsInWithTheNextPeeking() {
        // 500..580 up in a 300 viewport: its top and the slack meet the viewport's top.
        assertEquals(580f + 26f - 300f,
            CommandPaletteTiles.scrollToShow(0f, 500f, 80f, 1000f, 300f, 26f), 0.01f);
    }

    @Test
    public void aTileBelowTheEdgeScrollsBack() {
        assertEquals(100f - 26f,
            CommandPaletteTiles.scrollToShow(400f, 100f, 80f, 1000f, 300f, 26f), 0.01f);
    }

    @Test
    public void theScrollHoldsToTheEnds() {
        assertEquals(0f, CommandPaletteTiles.scrollToShow(0f, 10f, 80f, 1000f, 300f, 26f), 0f);
        assertEquals(700f, CommandPaletteTiles.scrollToShow(0f, 910f, 80f, 1000f, 300f, 26f), 0f);
    }

    @Test
    public void theChipReadsActionsForALeadingAngle() {
        assertTrue(CommandPaletteTiles.countsActions(">"));
        assertTrue(CommandPaletteTiles.countsActions(">split"));
        assertFalse(CommandPaletteTiles.countsActions("split"));
        assertFalse(CommandPaletteTiles.countsActions(""));
    }

    private static boolean[] all(int n) {
        boolean[] b = new boolean[n];
        java.util.Arrays.fill(b, true);
        return b;
    }

    private int step(int from, CommandPaletteTiles.Way way, boolean... entry) {
        return CommandPaletteTiles.step(from, way, entry, up, column, entry.length);
    }

    @Test
    public void arrowsMoveByLineAndAlongIt() {
        boolean[] s = all(5);
        layout(2, s);
        assertEquals(2, step(0, UP, s));
        assertEquals(3, step(1, UP, s));
        assertEquals("the last line is short: its nearest tile", 4, step(3, UP, s));
        assertEquals(1, step(3, DOWN, s));
        assertEquals(1, step(0, RIGHT, s));
        assertEquals(0, step(1, LEFT, s));
    }

    @Test
    public void theEdgesHold() {
        boolean[] s = all(5);
        layout(2, s);
        assertEquals(0, step(0, DOWN, s));
        assertEquals(0, step(0, LEFT, s));
        assertEquals("no wrap onto the next line", 1, step(1, RIGHT, s));
        assertEquals(4, step(4, UP, s));
    }

    @Test
    public void aLabelIsSteppedOver() {
        boolean[] s = {false, true, true, true, false, true};
        layout(2, s);
        assertEquals("from no selection, the first tile", 1, step(-1, DOWN, s));
        assertEquals(5, step(3, UP, s));
        assertEquals(3, step(5, DOWN, s));
    }

    @Test
    public void aContactsCircleTakesTheFirstAndLastWordsLetters() {
        assertEquals("AV", CommandPaletteTiles.initials("Anna van der Veen"));
        assertEquals("A", CommandPaletteTiles.initials(" anna "));
        assertEquals("AB", CommandPaletteTiles.initials("Anna Berg (work) 2"));
        assertEquals("#", CommandPaletteTiles.initials("+1 555 0100"));
        assertEquals("Arabic letters would join", "\u0645", CommandPaletteTiles.initials("\u0645\u0631\u064a\u0645 \u0639\u0644\u064a"));
    }

    @Test
    public void aChipInItsOwnFrameIsConcentricAtTheSidePad() {
        assertEquals(16f * DENSITY, CommandPaletteTiles.tileRadiusPx(26f * DENSITY, 0f,
            46f * DENSITY, DENSITY), 0.01f);
    }

    @Test
    public void aSquareCardStillGivesTheChipItsLeastCorner() {
        assertEquals(4f * DENSITY, CommandPaletteTiles.tileRadiusPx(0f, 4f * DENSITY,
            46f * DENSITY, DENSITY), 0.01f);
    }
}
