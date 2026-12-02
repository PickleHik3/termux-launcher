package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CommandPaletteTilesTest {

    private static final float DENSITY = 3f;

    @Test
    public void aPhoneWidthTakesTwoColumns() {
        assertEquals(2, CommandPaletteTiles.columnsFor(360f * DENSITY, 1f, DENSITY));
        assertEquals(2, CommandPaletteTiles.columnsFor(360f * DENSITY, 1.3f, DENSITY));
    }

    @Test
    public void aNarrowWidthTakesOneColumn() {
        assertEquals(1, CommandPaletteTiles.columnsFor(220f * DENSITY, 1f, DENSITY));
    }

    @Test
    public void aLargeFontScaleTakesOneColumnWhereOneFitsTwoAtDefault() {
        float width = 320f * DENSITY;
        assertEquals(2, CommandPaletteTiles.columnsFor(width, 1f, DENSITY));
        assertEquals(1, CommandPaletteTiles.columnsFor(width, 2f, DENSITY));
    }

    @Test
    public void aSmallerFontScaleIsHeldToOne() {
        assertEquals(CommandPaletteTiles.columnsFor(300f * DENSITY, 1f, DENSITY),
            CommandPaletteTiles.columnsFor(300f * DENSITY, 0.8f, DENSITY));
    }

    @Test
    public void anUnknownWidthTakesTwo() {
        assertEquals(2, CommandPaletteTiles.columnsFor(0f, 1f, DENSITY));
    }

    @Test
    public void wantedHeightGrowsWithLinesThenCaps() {
        float cap = CommandPaletteTiles.RESULTS_CAP_DP;
        assertEquals(0f, CommandPaletteTiles.wantedResultsHeightDp(0, 2, cap), 0f);
        // One line: pad + tile + pad.
        assertEquals(20f + 49f, CommandPaletteTiles.wantedResultsHeightDp(1, 2, cap), 0.01f);
        assertEquals(20f + 49f, CommandPaletteTiles.wantedResultsHeightDp(2, 2, cap), 0.01f);
        // Two lines add a tile and a gap.
        assertEquals(20f + 2f * 49f + 4f, CommandPaletteTiles.wantedResultsHeightDp(3, 2, cap), 0.01f);
        assertEquals(cap, CommandPaletteTiles.wantedResultsHeightDp(40, 2, cap), 0f);
        // One column takes more lines for the same count.
        assertEquals(20f + 3f * 49f + 8f, CommandPaletteTiles.wantedResultsHeightDp(3, 1, cap), 0.01f);
    }

    @Test
    public void layoutMatchesTheWantedHeightWithoutDividers() {
        boolean[] entry = {true, true, true};
        float[] top = new float[3];
        float[] height = new float[3];
        int[] col = new int[3];
        float content = CommandPaletteTiles.layout(entry, 3, 2, top, height, col);
        assertEquals(CommandPaletteTiles.wantedResultsHeightDp(3, 2, 1000f), content, 0.01f);
        assertEquals(0, col[0]);
        assertEquals(1, col[1]);
        assertEquals(0, col[2]);
        assertEquals(top[0], top[1], 0f);
        assertEquals(top[0] + 49f + 4f, top[2], 0.01f);
    }

    @Test
    public void aDividerEndsTheRunAboveIt() {
        boolean[] entry = {true, false, true, true};
        float[] top = new float[4];
        float[] height = new float[4];
        int[] col = new int[4];
        float content = CommandPaletteTiles.layout(entry, 4, 2, top, height, col);
        assertEquals(10f, top[0], 0f);
        assertEquals(10f + 49f + 4f, top[1], 0.01f);
        assertEquals(22f, height[1], 0f);
        assertEquals(top[1] + 22f + 4f, top[2], 0.01f);
        assertEquals(1, col[3]);
        assertEquals(top[2] + 49f + 10f, content, 0.01f);
    }

    @Test
    public void aCornerTileKeepsOneGapToBothEdges() {
        assertEquals(CommandPaletteTiles.SIDE_PAD_DP, CommandPaletteTiles.VERTICAL_PAD_DP, 0f);
    }

    @Test
    public void noRowsHaveNoContent() {
        assertEquals(0f, CommandPaletteTiles.layout(new boolean[0], 0, 2, new float[0],
            new float[0], new int[0]), 0f);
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
    public void downAndUpMoveOneLineAndClamp() {
        boolean[] s = all(5);
        assertEquals(2, CommandPaletteTiles.step(0, 1, true, 2, s, 5));
        assertEquals(0, CommandPaletteTiles.step(2, -1, true, 2, s, 5));
        // Last line is short: Down from 3 clamps onto 4; from 4 stays.
        assertEquals(4, CommandPaletteTiles.step(3, 1, true, 2, s, 5));
        assertEquals(4, CommandPaletteTiles.step(4, 1, true, 2, s, 5));
        assertEquals(0, CommandPaletteTiles.step(1, -1, true, 2, s, 5));
    }

    @Test
    public void leftAndRightMoveOneAndClamp() {
        boolean[] s = all(3);
        assertEquals(1, CommandPaletteTiles.step(0, 1, false, 2, s, 3));
        assertEquals(0, CommandPaletteTiles.step(1, -1, false, 2, s, 3));
        assertEquals(0, CommandPaletteTiles.step(0, -1, false, 2, s, 3));
        assertEquals(2, CommandPaletteTiles.step(2, 1, false, 2, s, 3));
    }

    @Test
    public void noSelectionLandsOnTheFirstSelectable() {
        assertEquals(1, CommandPaletteTiles.step(-1, 1, true, 2,
            new boolean[] {false, true, true}, 3));
    }

    @Test
    public void aDividerIsSkippedInTheDirectionOfTravel() {
        // 0 tile, 1 divider, 2 tile, 3 tile.
        boolean[] s = {true, false, true, true};
        assertEquals(2, CommandPaletteTiles.step(0, 1, true, 2, s, 4));
        assertEquals(0, CommandPaletteTiles.step(2, -1, false, 2, s, 4));
        // Nothing selectable beyond: stay.
        assertEquals(0, CommandPaletteTiles.step(0, 1, false, 2, new boolean[] {true, false}, 2));
    }

    @Test
    public void typeThenRightMovesTheCaret() {
        CommandPaletteTiles.Browse b = new CommandPaletteTiles.Browse();
        b.edited();
        assertFalse(b.horizontalMovesTiles(2));
    }

    @Test
    public void typeDownRightMovesATile() {
        CommandPaletteTiles.Browse b = new CommandPaletteTiles.Browse();
        b.edited();
        b.verticalStep();
        assertTrue(b.horizontalMovesTiles(2));
        assertFalse(b.horizontalMovesTiles(1));
    }

    @Test
    public void downTypeRightMovesTheCaret() {
        CommandPaletteTiles.Browse b = new CommandPaletteTiles.Browse();
        b.verticalStep();
        b.edited();
        assertFalse(b.horizontalMovesTiles(2));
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
