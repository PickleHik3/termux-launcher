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
    public void aPlaceStandsOnYBelowAndOnXBeside() {
        assertEquals(800f, StackAxis.BELOW.offsetYPx(1, 0f, 800), 0f);
        assertEquals(0f, StackAxis.BELOW.offsetXPx(1, 0f, 400), 0f);
        assertEquals(400f, StackAxis.BESIDE.offsetXPx(1, 0f, 400), 0f);
        assertEquals(0f, StackAxis.BESIDE.offsetYPx(1, 0f, 800), 0f);
        // Mid-move: the place in front leaves by the fraction of one extent.
        assertEquals(-200f, StackAxis.BESIDE.offsetXPx(1, 1.5f, 400), 0f);
        assertEquals(-400f, StackAxis.BELOW.offsetYPx(1, 1.5f, 800), 0f);
    }

    @Test
    public void aPlaceIsOneScreenExtentFromTheNext() {
        assertEquals(800, StackAxis.BELOW.extentPx(400, 800));
        assertEquals(400, StackAxis.BESIDE.extentPx(400, 800));
    }

    @Test
    public void aDragMovesTheStackAlongItsAxisOnly() {
        assertEquals(30f, StackAxis.BELOW.stackPanPx(10f, 30f), 0f);
        assertEquals(10f, StackAxis.BESIDE.stackPanPx(10f, 30f), 0f);
    }

    @Test
    public void aThrowFollowsTheFingerAlongTheAxis() {
        // A finger moving down (+y) moves the view toward the places above: negative.
        assertEquals(-1f, StackAxis.BELOW.placeVelocity(500f, 800f, 800), 0f);
        assertEquals(-1.25f, StackAxis.BESIDE.placeVelocity(500f, 800f, 400), 0f);
        assertEquals(0f, StackAxis.BESIDE.placeVelocity(500f, 800f, 0), 0f);
    }

    @Test
    public void aFocusDirectionStepsThroughThePlacesOnlyAlongTheAxis() {
        assertEquals(-1, StackAxis.BELOW.stepOf(Bays.UP));
        assertEquals(1, StackAxis.BELOW.stepOf(Bays.DOWN));
        assertEquals(0, StackAxis.BELOW.stepOf(Bays.LEFT));
        assertEquals(0, StackAxis.BELOW.stepOf(Bays.RIGHT));
        assertEquals(-1, StackAxis.BESIDE.stepOf(Bays.LEFT));
        assertEquals(1, StackAxis.BESIDE.stepOf(Bays.RIGHT));
        assertEquals(0, StackAxis.BESIDE.stepOf(Bays.UP));
        assertEquals(0, StackAxis.BESIDE.stepOf(Bays.DOWN));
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
        assertEquals(-800f, StackAxis.BELOW.homeShiftYPx(1f, 800), 0f);
        assertEquals(0f, StackAxis.BELOW.homeShiftXPx(1f, 400), 0f);
        assertEquals(-200f, StackAxis.BESIDE.homeShiftXPx(0.5f, 400), 0f);
        assertEquals(0f, StackAxis.BESIDE.homeShiftYPx(0.5f, 800), 0f);
    }

    @Test
    public void onlyBelowDriftsTheWallpaperDown() {
        assertTrue(StackAxis.BELOW.wallpaperDriftsDown());
        assertFalse(StackAxis.BESIDE.wallpaperDriftsDown());
    }

    @Test
    public void besideRightDwellCrossesWorkspace() {
        // At a row's end with a next Workspace, Beside crosses; the last Workspace arms a new bay.
        assertTrue("below always arms at the end", StackAxis.BELOW.rightDwellArmsNewBay(true, true));
        assertFalse(StackAxis.BESIDE.rightDwellArmsNewBay(true, true));
        assertTrue(StackAxis.BESIDE.rightDwellArmsNewBay(true, false));
        assertFalse("not at the end nothing arms", StackAxis.BESIDE.rightDwellArmsNewBay(false, false));
    }
}
