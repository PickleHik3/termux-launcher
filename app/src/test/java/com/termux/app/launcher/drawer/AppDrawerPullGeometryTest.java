package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** How far a finger opens the drawer, from a row or a rail, and under a finger it follows. */
public class AppDrawerPullGeometryTest {

    @Test public void aRailsPullCrossesTheScreensWidthAndHasNoHop() {
        assertEquals(1080f, AppDrawerPullGeometry.travelSpanPx(true, 1080f, 2400f), 0f);
        assertEquals(2400f, AppDrawerPullGeometry.travelSpanPx(false, 1080f, 2400f), 0f);
        // The hop is a vertical lift written to the dock's glass and its rows; a plane seeded from
        // a column would be hopping a rectangle the finger is not on.
        assertEquals(0f, AppDrawerPullGeometry.liftPxFor(true, 24f), 0f);
        assertEquals(24f, AppDrawerPullGeometry.liftPxFor(false, 24f), 0f);
    }

    // ---- Home's swipe up: the plane's top edge follows the finger 1:1 ------------------------

    /** A 2400 px host with the dock at 2100-2280 and the open plane from 0: a 2100 px crossing. */
    private static final AppDrawerTransitionGeometry.Frame DOCK =
        new AppDrawerTransitionGeometry.Frame(24f, 2100f, 1056f, 2280f);
    private static final AppDrawerTransitionGeometry.Frame OPEN =
        new AppDrawerTransitionGeometry.Frame(24f, 0f, 1056f, 2400f);
    /** The row pull's own travel on that host (0.3 of it, inside the 120-260 dp bounds at 2.75). */
    private static final float ROW_TRAVEL = 715f;
    private static final float MIN_TRAVEL = 330f;
    private static final float CLAIM_RAW_Y = 1500f;

    /**
     * The plane's top for a finger at {@code rawY}, composed the way the controller does it: the
     * pull axis is mirrored (up is positive), anchored at the claim, no slop, no hop.
     */
    private static float followTop(float rawY) {
        float travel = AppDrawerPullGeometry.followTravelPx(DOCK.top, OPEN.top, MIN_TRAVEL,
            ROW_TRAVEL);
        float p = AppDrawerTransitionGeometry.progressForDrag(-rawY, -CLAIM_RAW_Y, 0f, travel);
        float lift = -AppDrawerPullGeometry.FOLLOW_LIFT_PX
            * AppDrawerTransitionGeometry.dockLiftFraction(p);
        return AppDrawerTransitionGeometry.resolvePlaneFrame(DOCK, OPEN, p, lift).top;
    }

    @Test public void aFingerMovedUpNPixelsMovesTheDrawerTopNPixels() {
        assertEquals(DOCK.top, followTop(CLAIM_RAW_Y), 0f);
        for (float n : new float[] {1f, 7f, 40f, 100f, 333f, 800f, 1499f}) {
            assertEquals("finger up " + n, n, DOCK.top - followTop(CLAIM_RAW_Y - n), 0.01f);
        }
    }

    @Test public void aFingerComingBackDownTakesTheDrawerTopBackDownWithIt() {
        float up = 900f;
        float topAtPeak = followTop(CLAIM_RAW_Y - up);
        for (float n : new float[] {1f, 25f, 300f, 899f}) {
            float rawY = CLAIM_RAW_Y - up + n;
            assertEquals("finger down " + n, n, followTop(rawY) - topAtPeak, 0.01f);
        }
        // Below the claim point the drawer stays where it started rather than sinking under it.
        assertEquals(DOCK.top, followTop(CLAIM_RAW_Y + 200f), 0f);
    }

    @Test public void theFollowedEdgeStopsAtTheOpenTop() {
        assertEquals(OPEN.top, followTop(CLAIM_RAW_Y - DOCK.top - 400f), 0f);
    }

    @Test public void aFollowReleasesAtTheSameFingerDistanceAsARowPull() {
        float follow = AppDrawerPullGeometry.followTravelPx(DOCK.top, OPEN.top, MIN_TRAVEL,
            ROW_TRAVEL);
        for (float finger : new float[] {30f, 100f, 286f, 500f}) {
            float rowP = AppDrawerTransitionGeometry.progressForDrag(finger, 0f, 0f, ROW_TRAVEL);
            float followP = AppDrawerTransitionGeometry.progressForDrag(finger, 0f, 0f, follow);
            assertEquals("open " + finger, rowP,
                AppDrawerPullGeometry.releaseProgress(followP, 0f, follow, ROW_TRAVEL), 1e-4f);
            // A close drag on the plane a follow opened keeps the follow's travel.
            assertEquals("close " + finger, 1f - rowP,
                AppDrawerPullGeometry.releaseProgress(1f - followP, 1f, follow, ROW_TRAVEL), 1e-4f);
        }
        // A row pull reads its own progress unchanged.
        assertEquals(0.37f, AppDrawerPullGeometry.releaseProgress(0.37f, 0f, ROW_TRAVEL, ROW_TRAVEL),
            0f);
    }

    @Test public void aSeedWithLittleToCrossKeepsTheRowTravel() {
        assertEquals(2100f, AppDrawerPullGeometry.followTravelPx(2100f, 0f, MIN_TRAVEL, ROW_TRAVEL),
            0f);
        // A top row: its top is barely below the open plane's, so a full open would take a few
        // pixels of finger.
        assertEquals(ROW_TRAVEL, AppDrawerPullGeometry.followTravelPx(60f, 0f, MIN_TRAVEL,
            ROW_TRAVEL), 0f);
        assertEquals(ROW_TRAVEL, AppDrawerPullGeometry.followTravelPx(-10f, 0f, MIN_TRAVEL,
            ROW_TRAVEL), 0f);
    }
}
