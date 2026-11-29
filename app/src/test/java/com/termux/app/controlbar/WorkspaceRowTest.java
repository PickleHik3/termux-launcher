package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A Workspace's bottom row: two matched capsules, 48 dp targets, 44 dp when tight. */
public class WorkspaceRowTest {

    private static final float DELTA = 0.01f;

    /** The row on a screen {@code screenDp} wide: the bar stands 6 dp in from each side, and its row 6 dp more. */
    private static WorkspaceRow.Plan row(float screenDp, int left, int right) {
        return WorkspaceRow.plan(6f, screenDp - 18f, left, right, 1f);
    }

    @Test public void theDefaultTerminalRowHoldsFortyEightAtThreeSixty() {
        WorkspaceRow.Plan plan = row(360f, 4, 2);
        assertEquals(48f, plan.targetPx, DELTA);
        assertEquals(4, plan.leftCount);
        assertEquals(2, plan.rightCount);
        // Left: 4 x 48 and 2 dp each side; right: 2 x 48 and the same.
        assertEquals(6f, plan.leftStart, DELTA);
        assertEquals(6f + 196f, plan.leftEnd, DELTA);
        assertEquals(360f - 18f - 100f, plan.rightStart, DELTA);
        assertEquals(360f - 18f, plan.rightEnd, DELTA);
        assertTrue(plan.leftEnd + 6f <= plan.rightStart);
    }

    @Test public void theSameRowAtFourTwelve() {
        WorkspaceRow.Plan plan = row(412f, 4, 2);
        assertEquals(48f, plan.targetPx, DELTA);
        assertEquals(6f + 196f, plan.leftEnd, DELTA);
        assertEquals(412f - 18f - 100f, plan.rightStart, DELTA);
    }

    @Test public void aTightRowTakesFortyFourBeforeLosingATool() {
        // 4 + 2 targets at 48 need 302; at 44 they need 278.
        WorkspaceRow.Plan plan = WorkspaceRow.plan(0f, 290f, 4, 2, 1f);
        assertEquals(44f, plan.targetPx, DELTA);
        assertEquals(4, plan.leftCount);
        assertEquals(2, plan.rightCount);
    }

    @Test public void aRowTooNarrowEvenAtFortyFourGivesUpLeftTools() {
        WorkspaceRow.Plan plan = WorkspaceRow.plan(0f, 200f, 4, 2, 1f);
        assertEquals(44f, plan.targetPx, DELTA);
        assertEquals(2, plan.rightCount);
        assertTrue(plan.leftCount < 4);
        assertTrue(plan.leftEnd <= plan.rightStart);
    }

    @Test public void targetsSitInsideTheirCapsule() {
        WorkspaceRow.Plan plan = row(360f, 4, 2);
        assertEquals(plan.leftStart + 2f, plan.leftCellStart(0), DELTA);
        assertEquals(plan.leftEnd - 2f, plan.leftCellStart(3) + 48f, DELTA);
        assertEquals(plan.rightEnd - 2f, plan.rightCellStart(1) + 48f, DELTA);
    }

    @Test public void anEmptyCapsuleTakesNoRoom() {
        WorkspaceRow.Plan plan = row(360f, 0, 2);
        assertEquals(plan.leftStart, plan.leftEnd, DELTA);
        WorkspaceRow.Plan alone = row(360f, 1, 0);
        assertEquals(alone.rightEnd, alone.rightStart, DELTA);
    }

    @Test public void theCapsulesAreTheRowsTargetHigh() {
        // The 52 dp row holds the 48 dp capsule with 2 dp over and under.
        assertTrue(WorkspaceRow.TARGET_DP <= ControlBarPlacement.WORKSPACE_BOTTOM_ROW_DP);
        assertTrue(WorkspaceRow.TARGET_TIGHT_DP >= 44f);
    }
}
