package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CommandPaletteTilesTest {

    private static final float DENSITY = 3f;

    @Test
    public void theFirstRowStandsOnTheBottomEdgeAndTheRestStackUpward() {
        boolean[] entry = {true, true, true};
        float[] top = new float[3];
        float[] height = new float[3];
        float content = CommandPaletteTiles.layout(entry, 3, top, height);
        assertEquals(20f + 3f * 49f + 2f * 4f, content, 0.01f);
        assertEquals(content - 10f - 49f, top[0], 0.01f);
        assertEquals(top[0] - 4f - 49f, top[1], 0.01f);
        assertEquals(10f, top[2], 0.01f);
    }

    @Test
    public void aDividerStandsOverItsOwnRun() {
        // Divider A, a1, a2, divider B, b1: A's run on the bottom, B's above it.
        boolean[] entry = {false, true, true, false, true};
        float[] top = new float[5];
        float[] height = new float[5];
        float content = CommandPaletteTiles.layout(entry, 5, top, height);
        assertEquals(22f, height[0], 0f);
        assertEquals(content - 10f - 49f, top[1], 0.01f);
        assertTrue("a2 over a1", top[2] < top[1]);
        assertTrue("A over its rows", top[0] < top[2]);
        assertTrue("b1 over A", top[4] < top[0]);
        assertEquals("B on top", 10f, top[3], 0.01f);
    }

    @Test
    public void aNoticeStandsOverTheRowAfterIt() {
        boolean[] entry = {false, true};
        float[] top = new float[2];
        float[] height = new float[2];
        CommandPaletteTiles.layout(entry, 2, top, height);
        assertTrue(top[0] < top[1]);
    }

    @Test
    public void aCornerTileKeepsOneGapToBothEdges() {
        assertEquals(CommandPaletteTiles.SIDE_PAD_DP, CommandPaletteTiles.VERTICAL_PAD_DP, 0f);
    }

    @Test
    public void noRowsHaveNoContent() {
        assertEquals(0f, CommandPaletteTiles.layout(new boolean[0], 0, new float[0],
            new float[0]), 0f);
    }

    @Test
    public void cappedHoldsContentToTheCap() {
        assertEquals(100f, CommandPaletteTiles.capped(100f, 315f), 0f);
        assertEquals(315f, CommandPaletteTiles.capped(900f, 315f), 0f);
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
    public void upGoesToTheNextRowAndDownBackTowardTheBest() {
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
    public void aDividerIsSteppedOver() {
        boolean[] s = {true, false, true};
        assertEquals(2, CommandPaletteTiles.step(0, true, s, 3));
        assertEquals(0, CommandPaletteTiles.step(2, false, s, 3));
        // Nothing selectable beyond: stay.
        assertEquals(0, CommandPaletteTiles.step(0, true, new boolean[] {true, false}, 2));
    }

    @Test
    public void aTileInTheBarsGlassIsConcentricWithTheBarAtItsRealGap() {
        // Bar corner 26, content 4 in from it: the tile stands 14 from the glass's side.
        assertEquals(12f * DENSITY, CommandPaletteTiles.tileRadiusPx(26f * DENSITY, 4f * DENSITY,
            49f * DENSITY, DENSITY), 0.01f);
    }

    @Test
    public void aTileInItsOwnFrameIsConcentricAtTheSidePad() {
        assertEquals(16f * DENSITY, CommandPaletteTiles.tileRadiusPx(26f * DENSITY, 0f,
            49f * DENSITY, DENSITY), 0.01f);
    }

    @Test
    public void aSquareCardStillGivesTheTileItsLeastCorner() {
        assertEquals(4f * DENSITY, CommandPaletteTiles.tileRadiusPx(0f, 4f * DENSITY,
            49f * DENSITY, DENSITY), 0.01f);
    }
}
