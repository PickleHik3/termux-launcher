package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarPlacement.Place;

import org.junit.Test;

/** One dock between Home and a Workspace (#489): its height, fades, rows and pill as progress runs. */
public class PlaceMorphTest {

    private static final float EPS = 1e-3f;
    private static final float DENSITY = 2.75f;

    @Test
    public void theDockRunsFromHomesTwoRowsToAWorkspacesOneRow() {
        assertEquals(108f, PlaceMorph.homeDp(false), EPS);
        assertEquals(52f, PlaceMorph.workspaceDp(), EPS);
        assertEquals(108f, PlaceMorph.heightDp(0f, false), EPS);
        assertEquals(52f, PlaceMorph.heightDp(1f, false), EPS);
        // Held inside the move.
        assertEquals(108f, PlaceMorph.heightDp(-1f, false), EPS);
        assertEquals(52f, PlaceMorph.heightDp(2f, false), EPS);
    }

    /**
     * Parity (motion invariants): the height the move predicts at each end is the thickness the
     * layout keeps for that place and the room the morph settles on, with and without Home's A–Z row.
     */
    @Test
    public void bothEndsAreTheLayoutsThicknessAndTheMorphsRoom() {
        for (boolean az : new boolean[] {false, true}) {
            float home = ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, Place.HOME, az);
            assertEquals(home, PlaceMorph.heightDp(0f, az), EPS);
            assertEquals(home, ControlBarMorph.roomDp(ControlBarMorph.State.HOME, Place.HOME, az), EPS);
            ControlBarForm form = ControlBarForm.of(false, false, false, true, false);
            float workspace = ControlBarPlacement.thicknessDp(form, Place.WORKSPACE, false); // a Workspace keeps no A–Z row
            assertEquals(workspace, PlaceMorph.heightDp(1f, az), EPS);
            ControlBarMorph.State state = ControlBarMorph.State.of(form, Place.WORKSPACE, false);
            assertEquals(workspace, ControlBarMorph.roomDp(state, Place.WORKSPACE, false), EPS);
        }
    }

    @Test
    public void theHeightFollowsTheEmphasizedCurveAndOnlyShrinks() {
        float last = Float.MAX_VALUE;
        for (int i = 0; i <= 30; i++) {
            float p = i / 30f;
            float h = PlaceMorph.heightDp(p, false);
            assertEquals(108f + (52f - 108f) * CubicCurve.EMPHASIZED.at(p), h, EPS);
            assertTrue(h <= last + EPS);
            last = h;
        }
        // Emphasized starts slowly: a tenth of the time covers well under half the way.
        assertTrue(PlaceMorph.heightDp(0.1f, false) > 82f);
        assertEquals(300L, PlaceMorph.HEIGHT_MS);
    }

    @Test
    public void theMorphsRunCanTakeTheEmphasizedCurve() {
        ControlBarMorph.Run run = new ControlBarMorph.Run(330f);
        run.retarget(143f, 1000L, false, PlaceMorph.CURVE);
        assertEquals(PlaceMorph.heightPx(330f, 143f, 0.25f), run.heightAt(1075L), EPS);
        assertEquals(143f, run.heightAt(1300L), EPS);
        // Without a curve it keeps the morph's own.
        ControlBarMorph.Run own = new ControlBarMorph.Run(330f);
        own.retarget(143f, 1000L, false);
        assertEquals(ControlBarMorph.heightPx(330f, 143f, 0.25f), own.heightAt(1075L), EPS);
    }

    @Test
    public void pipsFadeOutIn120msAndInIn160msLinear() {
        assertEquals(1f, PlaceMorph.leavingAlpha(0L, false), EPS);
        assertEquals(0.5f, PlaceMorph.leavingAlpha(60L, false), EPS);
        assertEquals(0f, PlaceMorph.leavingAlpha(120L, false), EPS);
        assertEquals(0f, PlaceMorph.leavingAlpha(200L, false), EPS);
        assertEquals(0f, PlaceMorph.arrivingAlpha(0L, false), EPS);
        assertEquals(0.5f, PlaceMorph.arrivingAlpha(80L, false), EPS);
        assertEquals(1f, PlaceMorph.arrivingAlpha(160L, false), EPS);
        assertTrue(PlaceMorph.runningAt(299L, false));
        assertFalse(PlaceMorph.runningAt(300L, false));
    }

    @Test
    public void reducedMotionIsAShortCrossFade() {
        assertEquals(100L, PlaceMorph.FADE_MS);
        assertEquals(0.5f, PlaceMorph.leavingAlpha(50L, true), EPS);
        assertEquals(0.5f, PlaceMorph.arrivingAlpha(50L, true), EPS);
        assertEquals(1f, PlaceMorph.progress(100L, true), EPS);
        assertTrue(PlaceMorph.runningAt(99L, true));
        assertFalse(PlaceMorph.runningAt(100L, true));
    }

    @Test
    public void theRowsRideTheOutlinesTop() {
        // Bounds hold Home's 112 dp while the outline closes to 52 from the top.
        assertEquals(0f, PlaceMorph.rowTopPx(330f, 330f), EPS);
        assertEquals(330f - 143f, PlaceMorph.rowTopPx(330f, 143f), EPS);
        // At rest the rows stand where the layout puts them: the bounds are the outline.
        assertEquals(0f, PlaceMorph.rowTopPx(143f, 143f), EPS);
        assertEquals(0f, PlaceMorph.rowTopPx(143f, 400f), EPS);
    }

    @Test
    public void theThumbIsOneShapeThatTravels() {
        float[] from = {10f, 20f, 70f, 50f};
        float[] to = {200f, 22f, 228f, 50f};
        float[] out = new float[4];
        PlaceMorph.lerp(from, to, 0f, out);
        assertEquals(10f, out[0], EPS);
        assertEquals(70f, out[2], EPS);
        PlaceMorph.lerp(from, to, 1f, out);
        assertEquals(200f, out[0], EPS);
        assertEquals(228f, out[2], EPS);
        float last = 10f;
        for (int i = 1; i <= 20; i++) {
            PlaceMorph.lerp(from, to, i / 20f, out);
            // Always there, always as wide as one of its ends or between them: it never blinks.
            assertTrue(out[2] - out[0] >= 28f - EPS);
            assertTrue(out[0] >= last - EPS);
            last = out[0];
        }
        assertEquals(14f, PlaceMorph.cornerPx(28f, 28f), EPS);
        assertEquals(15f, PlaceMorph.cornerPx(60f, 30f), EPS);
    }

    @Test
    public void bothPillsShareTheirTrackAndPutTheThumbOnTheLitPip() {
        float cell = 28f * DENSITY;
        MarkStrip strip = new MarkStrip(3, cell, 0f, 1000f);
        float bandFrom = 4f * DENSITY;
        float bandTo = 48f * DENSITY;
        float[] pagesTrack = new float[4];
        float[] pagesThumb = new float[4];
        float[] along = new float[2];
        assertTrue(PlaceMorph.pagesPill(strip, 100f, bandFrom, bandTo, 1f, DENSITY, pagesTrack, pagesThumb,
            along));
        float[] windowTrack = new float[4];
        float[] windowThumb = new float[4];
        assertTrue(PlaceMorph.windowPill(strip, 3, 100f, bandFrom, bandTo, 1, DENSITY, windowTrack,
            windowThumb));
        // The same strip makes the same track: the pill stays put.
        for (int i = 0; i < 4; i++) assertEquals(pagesTrack[i], windowTrack[i], EPS);
        // The thumb sits on pip 1 in both, centred on it.
        float centre = 100f + strip.cellStart(1) + cell / 2f;
        assertEquals(centre, (pagesThumb[0] + pagesThumb[2]) / 2f, EPS);
        assertEquals(centre, (windowThumb[0] + windowThumb[2]) / 2f, EPS);
        // None lit, or no pips: no pill to morph.
        assertFalse(PlaceMorph.windowPill(strip, 3, 100f, bandFrom, bandTo, -1, DENSITY, windowTrack,
            windowThumb));
        assertFalse(PlaceMorph.windowPill(strip, 0, 100f, bandFrom, bandTo, 0, DENSITY, windowTrack,
            windowThumb));
        assertFalse(PlaceMorph.pagesPill(new MarkStrip(0, 0f, 0f, 0f), 0f, bandFrom, bandTo, 0f, DENSITY,
            pagesTrack, pagesThumb, along));
    }
}
