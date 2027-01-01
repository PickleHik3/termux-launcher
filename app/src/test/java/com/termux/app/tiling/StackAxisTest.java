package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where the Workspaces stand against Home: every place that reads the axis reads it here. */
public class StackAxisTest {

    @Test
    public void belowIsTheDefaultAndAnythingUnknownReadsAsBelow() {
        assertEquals(StackAxis.BELOW, StackAxis.read(null));
        assertEquals(StackAxis.BELOW, StackAxis.read("below"));
        assertEquals(StackAxis.BELOW, StackAxis.read("sideways"));
        assertEquals(StackAxis.BESIDE, StackAxis.read("beside"));
        assertEquals("beside", StackAxis.BESIDE.word());
        assertEquals("below", StackAxis.BELOW.word());
    }

    @Test
    public void belowEveryPlaceStandsOnY() {
        assertEquals(800f, StackAxis.BELOW.offsetYPx(1, 0f, 800), 0f);
        assertEquals(0f, StackAxis.BELOW.offsetXPx(1, 0f, 400), 0f);
        assertEquals(-400f, StackAxis.BELOW.offsetYPx(1, 1.5f, 800), 0f);
    }

    /**
     * Two Workspaces meet in a slide: a pixel row each half covers lets the wallpaper through, a
     * thin dark line across the screen between two terminals (emulator, 12-23).
     */
    @Test
    public void inASlideBetweenWorkspacesOneEndsOnThePixelTheNextStartsOn() {
        for (StackAxis axis : StackAxis.values()) {
            for (int step = 0; step <= 1000; step++) {
                float position = 1f + step / 1000f;
                float above = axis.offsetYPx(1, position, 2424);
                float below = axis.offsetYPx(2, position, 2424);
                assertEquals(axis + " at " + position, Math.rint(above), above, 0f);
                assertEquals(axis + " at " + position, above + 2424f, below, 0f);
            }
        }
    }

    /** Beside: Workspace 1 ends Home's line, the other Workspaces hang below it (spec panes-and-workspaces-2026-12-12). */
    @Test
    public void besideWorkspaceOneIsRightOfHomeAndTheRestBelowIt() {
        // From Home: Workspace 1 one width right, Workspace 2 below that.
        assertEquals(400f, StackAxis.BESIDE.offsetXPx(1, 0f, 400), 0f);
        assertEquals(0f, StackAxis.BESIDE.offsetYPx(1, 0f, 800), 0f);
        assertEquals(400f, StackAxis.BESIDE.offsetXPx(2, 0f, 400), 0f);
        assertEquals(800f, StackAxis.BESIDE.offsetYPx(2, 0f, 800), 0f);
        // Half way from Home to Workspace 1: a sideways slide.
        assertEquals(-200f, StackAxis.BESIDE.offsetXPx(0, 0.5f, 400), 0f);
        assertEquals(0f, StackAxis.BESIDE.offsetYPx(0, 0.5f, 800), 0f);
        // Half way from Workspace 1 to 2: a slide up, nothing sideways.
        assertEquals(0f, StackAxis.BESIDE.offsetXPx(1, 1.5f, 400), 0f);
        assertEquals(-400f, StackAxis.BESIDE.offsetYPx(1, 1.5f, 800), 0f);
        assertEquals(400f, StackAxis.BESIDE.offsetYPx(2, 1.5f, 800), 0f);
        assertEquals("and in Workspace 1's row", -400f, StackAxis.BESIDE.offsetYPx(0, 1.5f, 800), 0f);
        assertEquals("Home stays left of it", -400f, StackAxis.BESIDE.offsetXPx(0, 1.5f, 400), 0f);
    }

    @Test
    public void aPlaceIsOneScreenExtentFromTheNext() {
        assertEquals(800, StackAxis.BELOW.extentPx(0f, 1f, 400, 800));
        assertEquals(400, StackAxis.BESIDE.extentPx(0f, 1f, 400, 800));
        assertEquals("down the Workspaces", 800, StackAxis.BESIDE.extentPx(1f, 2f, 400, 800));
        assertTrue(StackAxis.BESIDE.onHomesLine(0.5f));
        assertFalse(StackAxis.BESIDE.onHomesLine(1f));
        assertFalse(StackAxis.BELOW.onHomesLine(0.5f));
    }

    @Test
    public void aThrowFollowsTheFingerAlongTheStep() {
        // A finger moving down (+y) moves the view toward the places above: negative.
        assertEquals(-1f, StackAxis.BELOW.placeVelocity(500f, 800f, 0.5f, 400, 800), 0f);
        assertEquals("along Home's line", -1.25f, StackAxis.BESIDE.placeVelocity(500f, 800f, 0.5f, 400, 800), 0f);
        assertEquals("down the Workspaces", -1f, StackAxis.BESIDE.placeVelocity(500f, 800f, 1.5f, 400, 800), 0f);
        assertEquals(0f, StackAxis.BESIDE.placeVelocity(500f, 800f, 0.5f, 0, 800), 0f);
        assertEquals(0f, StackAxis.BESIDE.settleCrossVelocity(800f, 0.5f), 0f);
        assertEquals(800f, StackAxis.BESIDE.settleCrossVelocity(800f, 1.5f), 0f);
    }

    @Test
    public void aFocusDirectionStepsAsThePlacesStand() {
        assertEquals(-1, StackAxis.BELOW.stepOf(Windows.UP, 1));
        assertEquals(1, StackAxis.BELOW.stepOf(Windows.DOWN, 1));
        assertEquals(0, StackAxis.BELOW.stepOf(Windows.LEFT, 1));
        assertEquals(0, StackAxis.BELOW.stepOf(Windows.RIGHT, 2));
        assertEquals("Home's last page to Workspace 1", 1, StackAxis.BESIDE.stepOf(Windows.RIGHT, 0));
        assertEquals(0, StackAxis.BESIDE.stepOf(Windows.DOWN, 0));
        assertEquals("Workspace 1 back to Home", -1, StackAxis.BESIDE.stepOf(Windows.LEFT, 1));
        assertEquals(0, StackAxis.BESIDE.stepOf(Windows.UP, 1));
        assertEquals(1, StackAxis.BESIDE.stepOf(Windows.DOWN, 1));
        assertEquals("nothing right of a Workspace", 0, StackAxis.BESIDE.stepOf(Windows.RIGHT, 1));
        assertEquals(-1, StackAxis.BESIDE.stepOf(Windows.UP, 2));
        assertEquals(0, StackAxis.BESIDE.stepOf(Windows.LEFT, 2));
    }

    @Test
    public void theStripTakesADragUntilItsEndsAndTheRestRunsOnToTheNextPlace() {
        assertEquals(0f, StackAxis.overflowPx(100f, 300f, 150f), 0f);
        assertEquals(0f, StackAxis.overflowPx(100f, 300f, -100f), 0f);
        assertEquals(50f, StackAxis.overflowPx(250f, 300f, 100f), 0f);
        assertEquals(-20f, StackAxis.overflowPx(30f, 300f, -50f), 0f);
        // A strip that cannot scroll passes the whole drag on.
        assertEquals(40f, StackAxis.overflowPx(0f, 0f, 40f), 0f);
        assertEquals(-40f, StackAxis.overflowPx(0f, 0f, -40f), 0f);
    }

    @Test
    public void homeLeavesUpBelowAndLeftBeside() {
        assertEquals(-800f, StackStep.ofHome(StackAxis.BELOW).homeShiftYPx(1f, 800), 0f);
        assertEquals(0f, StackStep.ofHome(StackAxis.BELOW).homeShiftXPx(1f, 400), 0f);
        assertEquals(-200f, StackStep.ofHome(StackAxis.BESIDE).homeShiftXPx(0.5f, 400), 0f);
        assertEquals(0f, StackStep.ofHome(StackAxis.BESIDE).homeShiftYPx(0.5f, 800), 0f);
    }
}
