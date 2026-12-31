package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.termux.app.page.PlaceSide;

/** The way between the Assistant and the Workspaces round it, and Home's own step, which it must not change. */
public class StackStepTest {

    private static final int W = 400;
    private static final int H = 800;

    @Test public void homesStepIsTheStacksOwn() {
        for (StackAxis axis : StackAxis.values()) {
            StackStep home = StackStep.ofHome(axis);
            assertTrue(home.isHomes(axis));
            assertFalse(new StackStep(PlaceSide.ABOVE, 1).isHomes(axis));
            assertFalse(new StackStep(home.side, 2).isHomes(axis));
            for (int level = 0; level <= 4; level++) {
                assertEquals(level, home.positionOf(level, axis), 0f);
                for (float at = 0f; at <= 4f; at += 0.25f) {
                    assertEquals(axis.offsetXPx(level, at, W), home.offsetXPx(level, at, W, axis), 0f);
                    assertEquals(axis.offsetYPx(level, at, H), home.offsetYPx(level, at, H, axis), 0f);
                    assertEquals(TilingLivePolicy.onScreen(level, at), home.shows(level, at, axis));
                    assertEquals(Math.round(at), home.levelAt(at, axis));
                }
            }
        }
        // The Assistant beside Workspace 1 is not Home's step where the Workspaces stand below Home, and is where they
        // stand beside it: there Home itself is on that side.
        assertFalse(new StackStep(PlaceSide.RIGHT, 1).isHomes(StackAxis.BELOW));
        assertTrue(new StackStep(PlaceSide.RIGHT, 1).isHomes(StackAxis.BESIDE));
    }

    /** The Assistant and the Workspace share an edge all the way, and nothing else shows. */
    @Test public void theWorkspaceComesInWhereTheAssistantLeaves() {
        for (PlaceSide side : PlaceSide.values()) {
            StackStep step = new StackStep(side, 3);
            StackAxis axis = StackAxis.BELOW;
            assertEquals(1f, step.positionOf(3, axis), 0f);
            assertEquals(0f, step.positionOf(0, axis), 0f);
            for (float share = 0f; share <= 1f; share += 0.125f) {
                float x = step.offsetXPx(3, share, W, axis), y = step.offsetYPx(3, share, H, axis);
                float homeX = step.homeShiftXPx(share, W), homeY = step.homeShiftYPx(share, H);
                switch (side) {
                    case RIGHT: assertEquals(homeX + W, x, 0f); assertEquals(0f, y, 0f); assertEquals(0f, homeY, 0f); break;
                    case BELOW: assertEquals(homeY + H, y, 0f); assertEquals(0f, x, 0f); assertEquals(0f, homeX, 0f); break;
                    default: assertEquals(homeY - H, y, 0f); assertEquals(0f, x, 0f); assertEquals(0f, homeX, 0f); break;
                }
                assertEquals(share > 0f, step.shows(3, share, axis));
                assertEquals(share < 1f, step.shows(0, share, axis));
                for (int other : new int[] {1, 2, 4}) assertFalse(step.shows(other, share, axis));
                assertEquals(share < 0.5f ? 0 : 3, step.levelAt(share, axis));
            }
        }
    }
}
