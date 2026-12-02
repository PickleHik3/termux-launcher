package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowKind;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The bar's Workspaces capsule (spec terl-tiling-rework, decision 6): the front Workspace on a lit
 * plate with at most four pips and "+n", the other Workspaces as plain numbers, corners concentric
 * with the bar's.
 */
public class WorkspaceCapsuleTest {

    private static final float EPS = 1e-3f;
    /** Numbers 10 px long, pips 28 with gap 2, pads 7, plain cells at least 34, inset 3. */
    private static final float NUMBER = 10f;
    private static final float CELL = 28f;
    private static final float GAP = 2f;
    private static final float PAD = 7f;
    private static final float MIN = 34f;
    private static final float INSET = 3f;

    private static float[] numbers(int count) {
        float[] out = new float[count];
        Arrays.fill(out, NUMBER);
        return out;
    }

    // ---- pips: at most four, then "+n"

    @Test
    public void atMostFourPipsShowAndTheRestAreCounted() {
        assertEquals(3, WorkspaceCapsule.shownPips(3));
        assertEquals(0, WorkspaceCapsule.hiddenPips(3));
        assertEquals(4, WorkspaceCapsule.shownPips(4));
        assertEquals(0, WorkspaceCapsule.hiddenPips(4));
        assertEquals(4, WorkspaceCapsule.shownPips(9));
        assertEquals(5, WorkspaceCapsule.hiddenPips(9));
        assertEquals(0, WorkspaceCapsule.shownPips(0));
    }

    @Test
    public void thePipsSlideOnlyAsFarAsKeepsTheFocusedOneInView() {
        assertEquals(0, WorkspaceCapsule.firstPip(9, -1));
        assertEquals(0, WorkspaceCapsule.firstPip(9, 3));
        assertEquals(1, WorkspaceCapsule.firstPip(9, 4));
        assertEquals(5, WorkspaceCapsule.firstPip(9, 8));
        assertEquals(0, WorkspaceCapsule.firstPip(3, 2));
    }

    // ---- corners

    @Test
    public void theCornerIsTheBarsLessTheInsetSoBothArcsShareACentre() {
        assertEquals(14f, WorkspaceCapsule.innerRadiusPx(20f, 6f, 6f, 40f), EPS);
        // Unequal insets: the nearer edge sets it.
        assertEquals(16f, WorkspaceCapsule.innerRadiusPx(20f, 6f, 4f, 40f), EPS);
    }

    @Test
    public void aRoundBarGivesACapsuleAndNeverPastHalfTheBreadth() {
        // A 52 px bar at its full 26 px round: the 40 px capsule 6 in is a capsule (20).
        assertEquals(20f, WorkspaceCapsule.innerRadiusPx(26f, 6f, 6f, 40f), EPS);
        assertEquals(20f, WorkspaceCapsule.innerRadiusPx(100f, 6f, 6f, 40f), EPS);
    }

    @Test
    public void aSquareOrSmallBarGivesNoNegativeCorner() {
        assertEquals(0f, WorkspaceCapsule.innerRadiusPx(4f, 6f, 6f, 40f), EPS);
        assertEquals(0f, WorkspaceCapsule.innerRadiusPx(0f, 6f, 6f, 40f), EPS);
        // A short capsule clamps to half its breadth.
        assertEquals(5f, WorkspaceCapsule.innerRadiusPx(20f, 2f, 2f, 10f), EPS);
    }

    // ---- the capsule's layout

    @Test
    public void theFrontStandsOnItsPlateNumberThenPipsAndTheOthersFollowInOrder() {
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(3), 0, 4, CELL, GAP, 0f, 0f, PAD, MIN, INSET, 1000f);
        assertEquals(0, plan.first);
        assertEquals(2, plan.last);
        assertEquals(INSET, plan.plateStart, EPS);
        assertEquals(INSET + PAD, plan.numberStart, EPS);
        assertEquals(INSET + PAD + NUMBER, plan.numberEnd, EPS);
        assertEquals(plan.numberEnd + PAD, plan.pipsStart, EPS);
        float pips = 4 * CELL + 3 * GAP;
        assertEquals(pips, plan.pipsRoom, EPS);
        assertEquals(plan.pipsStart + pips, plan.plateEnd, EPS);
        assertEquals(plan.plateEnd, plan.cellStart(1), EPS);
        assertEquals(plan.cellStart(1) + MIN, plan.cellEnd(1), EPS);
        assertEquals(plan.cellEnd(1), plan.cellStart(2), EPS);
        assertEquals(plan.cellEnd(2) + INSET, plan.lengthPx, EPS);
    }

    @Test
    public void aFrontInTheMiddleKeepsTheNumbersInOrder() {
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(3), 1, 1, CELL, GAP, 0f, 0f, PAD, MIN, INSET, 1000f);
        assertEquals(INSET, plan.cellStart(0), EPS);
        assertEquals(INSET + MIN, plan.plateStart, EPS);
        assertEquals(plan.plateEnd, plan.cellStart(2), EPS);
    }

    @Test
    public void hiddenWindowsReadAsPlusNAfterThePips() {
        float more = 16f;
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(1), 0, 4, CELL, GAP, more, 0f, PAD, MIN, INSET, 1000f);
        assertEquals(plan.pipsStart + plan.pipsRoom, plan.moreStart, EPS);
        assertEquals(plan.moreStart + more, plan.moreEnd, EPS);
        assertEquals(plan.moreEnd + PAD, plan.plateEnd, EPS);
        WorkspaceCapsule.Plan none = WorkspaceCapsule.plan(numbers(1), 0, 4, CELL, GAP, 0f, 0f, PAD, MIN, INSET, 1000f);
        assertEquals(none.moreStart, none.moreEnd, EPS);
    }

    @Test
    public void anEmptyWorkspaceIsItsNumberAlone() {
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(1), 0, 0, CELL, GAP, 0f, 0f, PAD, MIN, INSET, 1000f);
        assertEquals(INSET + PAD + NUMBER + PAD, plan.plateEnd, EPS);
        assertEquals(0f, plan.pipsRoom, EPS);
        assertEquals(plan.plateEnd + INSET, plan.lengthPx, EPS);
    }

    @Test
    public void pastTheCapTheFarthestNumbersDropFirstAndTheFrontStaysWhole() {
        // The front (Workspace 3 of 5) and its 2 pips, with room for two more numbers.
        float plate = PAD + NUMBER + PAD + 2 * CELL + GAP;
        float cap = 2 * INSET + plate + 2 * MIN + MIN;
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(5), 2, 2, CELL, GAP, 0f, 0f, PAD, MIN, INSET, cap);
        assertEquals("the \"...\" cell keeps its room, for the two dropped", 2, plan.hiddenNumbers);
        assertEquals("the one before joins after the one after", 1, plan.first);
        assertEquals(3, plan.last);
        assertFalse(plan.shows(0));
        assertFalse(plan.shows(4));
        assertEquals(2 * CELL + GAP, plan.pipsRoom, EPS);
        assertTrue(plan.lengthPx <= cap + EPS);
    }

    @Test
    public void aCapShorterThanTheFrontNarrowsItsPipsAlone() {
        float plate = PAD + NUMBER + PAD + 4 * CELL + 3 * GAP;
        float cap = 2 * INSET + plate - 20f;
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(3), 0, 4, CELL, GAP, 0f, 0f, PAD, MIN, INSET, cap);
        assertEquals(0, plan.first);
        assertEquals(0, plan.last);
        assertEquals(4 * CELL + 3 * GAP - 20f, plan.pipsRoom, EPS);
        assertEquals(cap, plan.lengthPx, EPS);
    }

    @Test
    public void withNoPipsTheCapStillHolds() {
        // The number alone fits; "+n" and the pads must give way when the cap is below them.
        float more = 24f;
        float full = 2 * INSET + PAD + NUMBER + PAD + more + PAD;
        for (float cap : new float[] {full - 5f, full - 25f, 2 * INSET + NUMBER, 5f}) {
            WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(1), 0, 0, CELL, GAP, more, 0f, PAD, MIN,
                INSET, cap);
            assertTrue("cap " + cap + " got " + plan.lengthPx, plan.lengthPx <= cap + EPS);
        }
        WorkspaceCapsule.Plan shy = WorkspaceCapsule.plan(numbers(1), 0, 0, CELL, GAP, more, 0f, PAD, MIN, INSET,
            full - 5f);
        assertEquals("+n goes first", shy.moreStart, shy.moreEnd, EPS);
    }

    @Test
    public void droppedNumbersLeaveOneEllipsisCellAtTheEnd() {
        float ellipsis = 12f;
        float plate = PAD + NUMBER + PAD;
        float cap = 2 * INSET + plate + MIN + WorkspaceCapsule.plainCell(ellipsis, PAD, MIN);
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(6), 0, 0, CELL, GAP, 0f, ellipsis, PAD, MIN,
            INSET, cap);
        assertEquals(1, plan.last);
        assertEquals(4, plan.hiddenNumbers);
        assertEquals(plan.cellEnd(1), plan.ellipsisStart, EPS);
        assertEquals(plan.ellipsisStart + WorkspaceCapsule.plainCell(ellipsis, PAD, MIN), plan.ellipsisEnd, EPS);
        assertEquals(plan.ellipsisEnd + INSET, plan.lengthPx, EPS);
        assertTrue(plan.lengthPx <= cap + EPS);
    }

    @Test
    public void noEllipsisWhenEveryNumberFits() {
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers(3), 0, 0, CELL, GAP, 0f, 12f, PAD, MIN, INSET,
            1000f);
        assertEquals(0, plan.hiddenNumbers);
        assertEquals(plan.ellipsisStart, plan.ellipsisEnd, EPS);
    }

    @Test
    public void thePlanNamesTheFront() {
        assertEquals(2, WorkspaceCapsule.plan(numbers(4), 2, 0, CELL, GAP, 0f, 0f, PAD, MIN, INSET, 1000f).front);
    }

    @Test
    public void aLongNumberWidensItsPlainCell() {
        assertEquals(MIN, WorkspaceCapsule.plainCell(NUMBER, PAD, MIN), EPS);
        assertEquals(30f + 2 * PAD, WorkspaceCapsule.plainCell(30f, PAD, MIN), EPS);
    }

    // ---- the rows the capsule reads

    private static List<ControlBarFront.Window> windows(int count, int markedAt, WindowStateMark mark) {
        List<ControlBarFront.Window> out = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            out.add(new ControlBarFront.Window(i, WindowKind.SHELL, null, false,
                i == markedAt ? mark : WindowStateMark.NONE));
        }
        return out;
    }

    @Test
    public void aWorkspaceOfSixShowsFourPipsAndCountsTwo() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(6, -1, WindowStateMark.NONE), 1));
        assertEquals(0, rows.pipFirst);
        assertEquals(4, rows.pipCount);
        assertEquals(2, rows.hiddenPips);
        // Every window keeps its mark: a slide or a step still reaches the hidden ones.
        assertEquals(6, rows.marks.size());
    }

    @Test
    public void focusPastTheFourthSlidesThePips() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(6, -1, WindowStateMark.NONE), 6));
        assertEquals(2, rows.pipFirst);
        assertEquals(4, rows.pipCount);
    }

    @Test
    public void aHiddenWindowsStateShowsOnPlusN() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(6, 6, WindowStateMark.ATTENTION), 1));
        assertEquals(WindowStateMark.ATTENTION, rows.hiddenState);
        ControlBarRows shown = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(6, 2, WindowStateMark.ATTENTION), 1));
        assertEquals(WindowStateMark.NONE, shown.hiddenState);
    }

    @Test
    public void theRowsCarryEveryWorkspaceAndFindTheFront() {
        List<ControlBarFront.Workspace> all = Arrays.asList(
            new ControlBarFront.Workspace(1, WindowStateMark.NONE),
            new ControlBarFront.Workspace(2, WindowStateMark.FINISHED),
            new ControlBarFront.Workspace(3, WindowStateMark.NONE));
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(3, WindowKind.SHELL,
            windows(1, -1, WindowStateMark.NONE), 1).withWorkspaces(all));
        assertEquals(all, rows.workspaces);
        assertEquals(2, rows.frontWorkspaceIndex());
        assertFalse(rows.equals(ControlBarRows.of(ControlBarFront.workspace(3, WindowKind.SHELL,
            windows(1, -1, WindowStateMark.NONE), 1))));
    }

    @Test
    public void homeKeepsNoWorkspacesAndShowsEveryPageNumber() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.home(6, 0));
        assertTrue(rows.workspaces.isEmpty());
        assertEquals(0, rows.pipFirst);
        assertEquals(6, rows.pipCount);
        assertEquals(0, rows.hiddenPips);
    }

    // ---- folded tabs take the row

    @Test
    public void foldedTabsTakeTheWorkspacesRowWhole() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(3, -1, WindowStateMark.NONE), 1).withFoldTabs(Arrays.asList(
                new ControlBarFront.FoldTab(2, 2, WindowKind.SHELL, "~", WindowStateMark.NONE),
                new ControlBarFront.FoldTab(3, 3, WindowKind.SHELL, "~", WindowStateMark.NONE))));
        assertTrue(rows.folded());
        List<List<ControlBarRows.Zone>> expected = Collections.singletonList(
            Collections.singletonList(ControlBarRows.Zone.FOLD_TABS));
        for (ControlBarForm form : ControlBarForm.values()) {
            assertEquals(expected, ControlBarRows.lines(rows, form, false, true));
        }
    }

    @Test
    public void keyboardDownTheBarReturns() {
        ControlBarRows rows = ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL,
            windows(3, -1, WindowStateMark.NONE), 1));
        assertFalse(rows.folded());
        assertEquals(ControlBarRows.lines(ControlBarForm.ONE_ROW, false, false, true),
            ControlBarRows.lines(rows, ControlBarForm.ONE_ROW, false, true));
    }
}
