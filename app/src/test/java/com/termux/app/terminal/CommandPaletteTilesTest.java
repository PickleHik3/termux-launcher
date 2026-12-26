package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CommandPaletteTilesTest {

    private static final float DENSITY = 3f;

    @Test
    public void theBestMatchStartsTheRowAndTheRestFollowIt() {
        float[] width = {80f, 120f, 64f};
        float[] left = new float[3];
        float content = CommandPaletteTiles.layout(width, 3, left);
        assertEquals(10f, left[0], 0.01f);
        assertEquals(10f + 80f + 6f, left[1], 0.01f);
        assertEquals(left[1] + 120f + 6f, left[2], 0.01f);
        assertEquals(left[2] + 64f + 10f, content, 0.01f);
    }

    @Test
    public void noChipsHaveNoContentAndNoRow() {
        assertEquals(0f, CommandPaletteTiles.layout(new float[0], 0, new float[0]), 0f);
        assertEquals(0f, CommandPaletteTiles.rowHeight(0), 0f);
    }

    @Test
    public void aShortNameStaysATargetAndALongOneIsCut() {
        assertEquals(CommandPaletteTiles.TILE_MIN_DP, CommandPaletteTiles.chipWidth(4f, false, false), 0f);
        assertEquals(CommandPaletteTiles.TILE_MAX_DP, CommandPaletteTiles.chipWidth(900f, true, true), 0f);
    }

    /** "Send pane to Workspace 3" lost its number, and Russian's move up and move down read alike. */
    @Test
    public void anActionsWholeNameFitsItsChip() {
        float russianMovePaneUp = 263f;
        assertEquals(2f * CommandPaletteTiles.TILE_PAD_DP + russianMovePaneUp,
            CommandPaletteTiles.chipWidth(russianMovePaneUp, false, false), 0f);
    }

    @Test
    public void aLabelIsNoWiderThanTheRow() {
        assertEquals(24f + 50f, CommandPaletteTiles.labelWidth(50f, 300f), 0.01f);
        assertEquals(300f, CommandPaletteTiles.labelWidth(900f, 300f), 0f);
    }

    @Test
    public void aChipAlreadyInViewKeepsTheScroll() {
        assertEquals(40f, CommandPaletteTiles.scrollToShow(40f, 100f, 80f, 1000f, 300f, 26f), 0f);
    }

    @Test
    public void aChipPastTheEndScrollsInWithTheNextPeeking() {
        // Chip 500..580 in a 300 viewport: its end and the slack meet the viewport's end.
        assertEquals(580f + 26f - 300f,
            CommandPaletteTiles.scrollToShow(0f, 500f, 80f, 1000f, 300f, 26f), 0.01f);
    }

    @Test
    public void aChipBeforeTheStartScrollsBack() {
        assertEquals(100f - 26f,
            CommandPaletteTiles.scrollToShow(400f, 100f, 80f, 1000f, 300f, 26f), 0.01f);
    }

    @Test
    public void theScrollHoldsToTheRowsEnds() {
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

    @Test
    public void forwardGoesAlongTheRowAndBackTowardTheBest() {
        boolean[] s = all(3);
        assertEquals(1, CommandPaletteTiles.step(0, true, s, 3));
        assertEquals(2, CommandPaletteTiles.step(1, true, s, 3));
        assertEquals(0, CommandPaletteTiles.step(1, false, s, 3));
    }

    @Test
    public void theEndsHold() {
        boolean[] s = all(3);
        assertEquals(0, CommandPaletteTiles.step(0, false, s, 3));
        assertEquals(2, CommandPaletteTiles.step(2, true, s, 3));
    }

    @Test
    public void noSelectionLandsOnTheFirstSelectable() {
        assertEquals(1, CommandPaletteTiles.step(-1, true, new boolean[] {false, true, true}, 3));
        assertEquals(1, CommandPaletteTiles.step(-1, false, new boolean[] {false, true, true}, 3));
    }

    @Test
    public void aLabelIsSteppedOver() {
        boolean[] s = {true, false, true};
        assertEquals(2, CommandPaletteTiles.step(0, true, s, 3));
        assertEquals(0, CommandPaletteTiles.step(2, false, s, 3));
        // Nothing selectable beyond: stay.
        assertEquals(0, CommandPaletteTiles.step(0, true, new boolean[] {true, false}, 2));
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
