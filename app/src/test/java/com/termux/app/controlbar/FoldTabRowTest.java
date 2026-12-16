package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FoldTabRowTest {

    @Test
    public void fewPillsAreContentSizedAndCentred() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {80f, 100f}, 2, 0, 400f, 4f, 48f, 168f);
        assertEquals(2, l.shown);
        assertEquals(0, l.hidden);
        assertEquals(80f, l.widths[0], 0f);
        assertEquals(100f, l.widths[1], 0f);
        float total = 80f + 4f + 100f;
        assertEquals((400f - total) / 2f, l.lefts[0], 1e-3f);
        assertEquals(l.lefts[0] + 84f, l.lefts[1], 1e-3f);
    }

    @Test
    public void aLongNameStopsAtTheMax() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {900f}, 1, 0, 800f, 4f, 48f, 168f);
        assertEquals(168f, l.widths[0], 0f);
        assertEquals((800f - 168f) / 2f, l.lefts[0], 1e-3f);
    }

    @Test
    public void tooWideShrinksTowardsTheMinWithinTheRow() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {150f, 150f, 150f}, 3, 3, 400f, 4f, 48f, 168f);
        assertEquals(3, l.shown);
        float end = l.lefts[2] + l.widths[2];
        assertTrue(end <= 400f + 1e-3f);
        assertEquals(0f, l.lefts[0], 1e-3f);
        for (float w : l.widths) assertTrue(w >= 48f);
    }

    @Test
    public void tooManyKeepAWindowAndAMoreCell() {
        float[] natural = {60f, 60f, 60f, 60f, 60f, 60f};
        FoldTabRow.Layout l = FoldTabRow.layout(natural, 6, 3, 200f, 4f, 48f, 168f);
        assertTrue(l.hidden > 0);
        assertEquals(l.shown + 1, l.slots());
        assertEquals(6, l.shown + l.hidden);
        assertTrue(l.lefts[l.slots() - 1] + l.widths[l.slots() - 1] <= 200f + 1e-3f);
    }

    @Test
    public void aRowTooNarrowForATabAndMoreHoldsMoreAlone() {
        float[] natural = {60f, 60f, 60f};
        // 80 holds one 48 tab but not a tab and a "+n" (48 + 4 + 48).
        FoldTabRow.Layout l = FoldTabRow.layout(natural, 3, 1, 80f, 4f, 48f, 168f);
        assertEquals(0, l.shown);
        assertEquals(3, l.hidden);
        assertEquals(1, l.slots());
        assertTrue(l.lefts[0] >= 0f && l.lefts[0] + l.widths[0] <= 80f + 1e-3f);
        // Narrower than one minimum pill: the "+n" shrinks to the row.
        FoldTabRow.Layout tiny = FoldTabRow.layout(natural, 3, 1, 30f, 4f, 48f, 168f);
        assertEquals(30f, tiny.widths[0], 1e-3f);
        assertEquals(0f, tiny.lefts[0], 1e-3f);
    }

    @Test
    public void everySlotAlwaysFitsTheRow() {
        for (int count = 1; count <= 7; count++) {
            for (float row = 20f; row <= 500f; row += 13f) {
                float[] natural = new float[count];
                java.util.Arrays.fill(natural, 90f);
                FoldTabRow.Layout l = FoldTabRow.layout(natural, count, count / 2, row, 4f, 48f, 168f);
                assertTrue(l.slots() >= 1);
                for (int i = 0; i < l.slots(); i++) {
                    assertTrue("slot " + i + " row " + row, l.lefts[i] >= -1e-3f
                        && l.lefts[i] + l.widths[i] <= row + 1e-2f);
                }
            }
        }
    }

    @Test
    public void thePaletteClearsThePillsOnlyWhileOpen() {
        assertEquals(32, FoldTabRow.paletteClearPx(true, 32));
        assertEquals(0, FoldTabRow.paletteClearPx(false, 32));
        assertEquals(0, FoldTabRow.paletteClearPx(true, 0));
    }

    @Test
    public void aColumnStacksFullPillsFromTheTopWhenTheyFit() {
        FoldTabRow.Layout l = FoldTabRow.columnLayout(3, 1, 300f, 28f, 4f, 20f);
        assertEquals(3, l.shown);
        assertEquals(0, l.hidden);
        for (int i = 0; i < 3; i++) {
            assertEquals(28f, l.widths[i], 1e-3f);
            assertEquals(i * 32f, l.lefts[i], 1e-3f);
        }
    }

    @Test
    public void aColumnShrinksItsPillsBeforeItWindows() {
        // Three 28 px pills and two gaps need 92 px; 80 px shrinks them, none below 20.
        FoldTabRow.Layout l = FoldTabRow.columnLayout(3, 1, 80f, 28f, 4f, 20f);
        assertEquals(3, l.shown);
        assertEquals(0, l.hidden);
        assertEquals(0f, l.lefts[0], 1e-3f);
        for (int i = 0; i < 3; i++) assertTrue(l.widths[i] < 28f && l.widths[i] >= 20f - 1e-3f);
        assertTrue(l.lefts[2] + l.widths[2] <= 80f + 1e-2f);
    }

    @Test
    public void aColumnTooShortWindowsAroundTheFocusedTabWithAMoreCell() {
        FoldTabRow.Layout l = FoldTabRow.columnLayout(6, 3, 100f, 28f, 4f, 20f);
        assertTrue(l.hidden > 0);
        assertEquals(6, l.shown + l.hidden);
        assertEquals(0f, l.lefts[0], 1e-3f);
        int last = l.slots() - 1;
        assertTrue("the +n cell closes the column", last == l.shown);
        assertTrue(l.lefts[last] + l.widths[last] <= 100f + 1e-2f);
        for (int i = 1; i < l.slots(); i++) {
            assertEquals("a gap between two", l.lefts[i - 1] + l.widths[i - 1] + 4f, l.lefts[i], 1e-2f);
        }
    }

    @Test
    public void theColumnRoomIsItsWidthAndTheGapOneNumberForViewPlaceAndWorkspaces() {
        assertEquals(108f, FoldTabRow.columnRoomPx(104f, 4f), 0f);
        assertEquals(4f, FoldTabRow.columnRoomPx(-3f, 4f), 0f);
        // The row's room above a bar is its own number, untouched.
        assertEquals(32f, FoldTabRow.roomPx(28f, 4f), 0f);
    }

    // ---- capsules (spec dock-folders-workspace-view-2026-12-16) ----

    @Test
    public void aFirstSplitsTwoCapsulesFillTheRowInEqualHalves() {
        FoldTabRow.Layout l = FoldTabRow.fill(2, 0, 328f, 4f, 48f);
        assertEquals(2, l.shown);
        assertEquals(0, l.hidden);
        assertEquals(0f, l.lefts[0], 0.01f);
        assertEquals(162f, l.widths[0], 0.01f);
        assertEquals(166f, l.lefts[1], 0.01f);
        assertEquals(328f, l.lefts[1] + l.widths[1], 0.01f);
    }

    @Test
    public void capsulesShrinkAsPanesComeAndStayEqual() {
        FoldTabRow.Layout l = FoldTabRow.fill(5, 0, 328f, 4f, 48f);
        assertEquals(5, l.shown);
        for (int i = 1; i < 5; i++) assertEquals(l.widths[0], l.widths[i], 0.01f);
        assertEquals(328f, l.lefts[4] + l.widths[4], 0.01f);
    }

    @Test
    public void belowTheLeastEachAWindowAroundTheFocusedAndMoreStand() {
        // 328 dp holds six 48 dp slots with 4 dp gaps; eight panes: five tabs and "+3".
        FoldTabRow.Layout l = FoldTabRow.fill(8, 6, 328f, 4f, 48f);
        assertEquals(5, l.shown);
        assertEquals(3, l.hidden);
        assertTrue(l.first <= 6 && 6 < l.first + l.shown);
        assertEquals(6, l.slots());
        assertEquals(328f, l.lefts[5] + l.widths[5], 0.01f);
    }

    @Test
    public void aCapsulesCornerIsThePanesAtMostHalfItsHeight() {
        assertEquals(9f, FoldTabRow.cornerPx(9f, 28f), 0f);
        assertEquals(14f, FoldTabRow.cornerPx(40f, 28f), 0f);
        assertEquals(0f, FoldTabRow.cornerPx(0f, 28f), 0f);
        assertEquals(0f, FoldTabRow.cornerPx(-1f, 28f), 0f);
    }

    @Test
    public void theRowIsTheDocksWidthFloatingAndSixteenInDocked() {
        // Floating: the bar's own margin, its card's width.
        assertEquals(12, FoldTabRow.sidePx(false, 12, 16));
        assertEquals(0, FoldTabRow.sidePx(false, 0, 16));
        // Docked runs edge to edge: the pinned apps' least inset, or a wider margin.
        assertEquals(16, FoldTabRow.sidePx(true, 0, 16));
        assertEquals(20, FoldTabRow.sidePx(true, 20, 16));
    }
}
