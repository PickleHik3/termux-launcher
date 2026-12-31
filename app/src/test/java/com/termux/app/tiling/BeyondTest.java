package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.termux.app.page.PlaceSide;

/** Which place a swipe, a key or a drag goes to, from everywhere, with the Workspaces below Home and beside it. */
public class BeyondTest {

    private static final int[] DIRECTIONS = {Windows.LEFT, Windows.RIGHT, Windows.UP, Windows.DOWN};
    private static final int LAST = 4;

    private static Beyond of(int direction, int level, int by, StackAxis axis) {
        return Beyond.of(direction, level, by, true, axis, 0, LAST);
    }

    private static void leads(String what, Beyond there, PlaceSide side, int stepLevel, int level) {
        assertNotNull(what, there);
        assertTrue(what, there.exists);
        assertEquals(what, new StackStep(side, stepLevel), there.step);
        assertEquals(what, level, there.level);
    }

    @Test public void theAssistantStandsLeftOfEveryWorkspace() {
        for (int n = 1; n <= LAST; n++) {
            Beyond left = of(Windows.LEFT, n, 0, StackAxis.BELOW);
            leads("Workspace " + n, left, PlaceSide.RIGHT, n, 0);
            assertTrue(left.assistant);
            leads("and back", of(Windows.RIGHT, 0, n, StackAxis.BELOW), PlaceSide.RIGHT, n, n);
            assertNull("the AI page is off", Beyond.of(Windows.LEFT, n, 0, false, StackAxis.BELOW, 0, LAST));
        }
        // Beside Home, Workspace 1 has Home there.
        Beyond home = of(Windows.LEFT, 1, 0, StackAxis.BESIDE);
        assertTrue(home.exists);
        assertFalse(home.assistant);
        assertEquals(0, home.level);
        assertTrue(of(Windows.LEFT, 2, 0, StackAxis.BESIDE).assistant);
    }

    /** The developer, 2026-12-31: up and down on the Assistant go to the next Workspace, the one it came from in between. */
    @Test public void upAndDownFromTheAssistantGoToTheNeighbours() {
        for (StackAxis axis : StackAxis.values()) {
            leads("on to 4", of(Windows.DOWN, 0, 3, axis), PlaceSide.BELOW, 4, 4);
            leads("back to 2", of(Windows.UP, 0, 3, axis), PlaceSide.ABOVE, 2, 2);
            assertFalse("nothing below the last", of(Windows.DOWN, 0, LAST, axis).exists);
            assertFalse("nothing left of it", of(Windows.LEFT, 0, 3, axis).exists);
        }
        Beyond home = of(Windows.UP, 0, 1, StackAxis.BELOW);
        assertTrue(home.exists);
        assertEquals("above Workspace 1 is Home", 0, home.level);
        assertFalse("which does not come in under the finger", home.follows);
    }

    /** Beside Home, the Assistant is a page of Home's: only the Workspaces are the stack's, as from Home itself. */
    @Test public void besideHomeNothingChanges() {
        assertNull(of(Windows.LEFT, 0, 0, StackAxis.BELOW));
        assertNull(of(Windows.RIGHT, 0, 0, StackAxis.BELOW));
        assertFalse(of(Windows.UP, 0, 0, StackAxis.BELOW).exists);
        leads("down", of(Windows.DOWN, 0, 0, StackAxis.BELOW), PlaceSide.BELOW, 1, 1);
        leads("right", of(Windows.RIGHT, 0, 0, StackAxis.BESIDE), PlaceSide.RIGHT, 1, 1);
        assertNull(of(Windows.DOWN, 0, 0, StackAxis.BESIDE));
    }

    /** Every step taken can be taken back, along the same step of the stack: what came in from below leaves there. */
    @Test public void theWayBackIsTheWayThere() {
        for (StackAxis axis : StackAxis.values()) {
            for (int level = 0; level <= LAST; level++) {
                for (int by = 0; by <= (level == 0 ? LAST : 0); by++) {
                    if (axis.sideways() && by == 1) continue;
                    for (int direction : DIRECTIONS) {
                        Beyond there = of(direction, level, by, axis);
                        if (there == null || !there.exists || by > 0 && direction != Windows.RIGHT) continue;
                        int back = direction ^ 1;
                        Beyond home = of(back, there.level, there.assistant ? level : 0, axis);
                        String what = axis + " " + level + "/" + by + " " + direction;
                        assertNotNull(what, home);
                        assertEquals(what, there.step, home.step);
                        assertEquals(what, level, home.level);
                        assertTrue(what, there.grows != home.grows);
                    }
                }
            }
        }
    }

    /** A tap, a key and a swipe to one place go one way; to a Workspace further off the screen fades. */
    @Test public void theWayToAPlaceIsTheSwipes() {
        for (StackAxis axis : StackAxis.values()) {
            for (int by = axis.sideways() ? 2 : 1; by <= LAST; by++) {
                for (int direction : DIRECTIONS) {
                    Beyond there = of(direction, 0, by, axis);
                    if (there.exists && there.level > 0)
                        assertEquals(there.step, Beyond.wayTo(there.level, 0, by, axis));
                }
            }
            assertNull(Beyond.wayTo(4, 0, 2, axis));
            assertEquals(StackStep.ofHome(axis), Beyond.wayTo(4, 0, 0, axis));
            assertEquals(StackStep.ofHome(axis), Beyond.wayTo(2, 1, 0, axis));
        }
    }
}
