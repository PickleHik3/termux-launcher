package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FoldTabRowTest {

    @Test
    public void aRowTooNarrowForACapsuleAndMoreHoldsMoreAlone() {
        // 80 holds one 48 capsule but not a capsule and a "+n" (48 + 4 + 48).
        FoldTabRow.Layout l = FoldTabRow.fill(3, 1, 80f, 4f, 48f);
        assertEquals(0, l.shown);
        assertEquals(3, l.hidden);
        assertEquals(1, l.slots());
        assertEquals(0f, l.lefts[0], 1e-3f);
        assertEquals(80f, l.widths[0], 1e-3f);
    }

    @Test
    public void everyCapsuleAlwaysFitsTheRow() {
        for (int count = 1; count <= 9; count++) {
            for (float row = 20f; row <= 500f; row += 13f) {
                FoldTabRow.Layout l = FoldTabRow.fill(count, count / 2, row, 4f, 48f);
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
        // Hidden above and below the focused one's window: a "+n" cell opens and closes the column.
        assertTrue("above", l.window.moreBefore(0));
        assertTrue("below", l.window.moreAfter(last));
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

    /** "+n" stands on the side its capsules are hidden on (the developer, 2026-12-16). */
    @Test
    public void moreStandsOnTheSideItsCapsulesAreHiddenOn() {
        // Eight panes, the last focused: capsules 4-8 show, 1-3 hide on the left.
        FoldTabRow.Layout end = FoldTabRow.fill(8, 7, 328f, 4f, 48f);
        assertTrue("ahead", end.window.moreBefore(0));
        assertEquals(3, end.window.before);
        assertEquals(0, end.window.after);
        assertEquals(3, end.window.tabAt(1));
        assertEquals("the last capsule ends the row", 7, end.window.tabAt(end.slots() - 1));

        // The first focused: they hide on the right, "+n" behind.
        FoldTabRow.Layout start = FoldTabRow.fill(8, 0, 328f, 4f, 48f);
        assertEquals(0, start.window.before);
        assertTrue("behind", start.window.moreAfter(start.slots() - 1));
        assertEquals(0, start.window.tabAt(0));
    }

    @Test
    public void hiddenOnBothSidesEachSideHasItsOwnMore() {
        // Twelve panes, the seventh focused, six slots: "+n", four capsules, "+n".
        FoldTabRow.Layout l = FoldTabRow.fill(12, 6, 328f, 4f, 48f);
        assertEquals(6, l.slots());
        assertEquals(4, l.shown);
        assertTrue(l.window.moreBefore(0));
        assertTrue(l.window.moreAfter(5));
        assertEquals(12, l.shown + l.window.before + l.window.after);
        assertTrue("the focused capsule shows", l.first <= 6 && 6 < l.first + l.shown);
        assertEquals(0f, l.lefts[0], 0.01f);
        assertEquals(328f, l.lefts[5] + l.widths[5], 0.01f);
    }

    @Test
    public void tooShortForTwoMoresOneStandsOnTheSideThatHidesMore() {
        // Two slots: one capsule and one "+n", on the side with more hidden (eight left, one right).
        FoldTabs.Window w = FoldTabs.sided(10, 8, 100f, 4f, 48f);
        assertEquals(2, w.slots());
        assertEquals(9, w.before);
        assertEquals(0, w.after);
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

    /**
     * Review of feat/fold-mode-capsules: the capsules left on a trip Home and arrived again on the
     * way back. They arrive and leave with their own Workspace's fold alone.
     */
    @Test
    public void theCapsulesMoveOnlyWithTheirOwnWorkspacesFold() {
        assertEquals("first split", FoldTabRow.Motion.ARRIVE, FoldTabRow.motion(1, false, 1, true));
        assertEquals("back to one pane", FoldTabRow.Motion.LEAVE, FoldTabRow.motion(1, true, 1, false));
        assertEquals("to Home", FoldTabRow.Motion.NONE, FoldTabRow.motion(1, true, -1, false));
        assertEquals("back from Home", FoldTabRow.Motion.NONE, FoldTabRow.motion(-1, false, 1, true));
        assertEquals("to a one-pane Workspace", FoldTabRow.Motion.NONE, FoldTabRow.motion(1, true, 2, false));
        assertEquals("from one folded Workspace to another", FoldTabRow.Motion.NONE, FoldTabRow.motion(1, true, 2, true));
        assertEquals("a new title", FoldTabRow.Motion.NONE, FoldTabRow.motion(1, true, 1, true));
        assertEquals("the first rows", FoldTabRow.Motion.NONE, FoldTabRow.motion(FoldTabRow.NO_PLACE, false, 1, true));
    }

    @Test
    public void theReserveIsTheRowsUnderThePanesOrTheColumnsOnTheRailsSide() {
        assertEquals(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, 32f), FoldTabRow.reserve(false, false, 32f, 108f));
        assertEquals(new com.termux.app.tiling.KeyboardFold.Reserve(108f, 0f, 0f), FoldTabRow.reserve(true, true, 32f, 108f));
        assertEquals(new com.termux.app.tiling.KeyboardFold.Reserve(0f, 108f, 0f), FoldTabRow.reserve(true, false, 32f, 108f));
    }
}
