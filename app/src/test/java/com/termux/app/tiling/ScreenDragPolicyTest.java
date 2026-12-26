package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How far a drag of the screen goes before it lands, and when a finger's way is clear. */
public class ScreenDragPolicyTest {

    private static final float D = 2f;
    private static final float SLOP = 16f;

    @Test public void aFingerWithLittleRoomLandsAtHalfOfIt() {
        float full = ScreenDragPolicy.PLACE_COMMIT_DP * D;
        assertEquals("room to spare", full, ScreenDragPolicy.commitPx(full, 2000f, D), 0f);
        assertEquals("a pull down from the bottom Dock", 60f, ScreenDragPolicy.commitPx(full, 120f, D), 0f);
        assertEquals("never a twitch", ScreenDragPolicy.LEAST_COMMIT_DP * D, ScreenDragPolicy.commitPx(full, 10f, D), 0f);
    }

    @Test public void aSlowLiftLandsByDistanceAndAFlickByItsWay() {
        assertEquals("short of it goes back", 0, ScreenDragPolicy.release(-90f, 0f, 100f, D));
        assertEquals("up brings the place below", 1, ScreenDragPolicy.release(-110f, 0f, 100f, D));
        assertEquals("down the one above", -1, ScreenDragPolicy.release(110f, 0f, 100f, D));
        assertEquals("a short flick lands", 1, ScreenDragPolicy.release(-30f, -3000f, 100f, D));
        assertEquals("flicked back from past it", 0, ScreenDragPolicy.release(-110f, 3000f, 100f, D));
    }

    @Test public void aDiagonalWaitsUntilOneWayWins() {
        assertFalse("inside the slop", ScreenDragPolicy.wayClear(15f, 0f, SLOP));
        assertTrue(ScreenDragPolicy.wayClear(17f, 4f, SLOP));
        assertFalse("either way still", ScreenDragPolicy.wayClear(14f, 13f, SLOP));
        assertTrue("the longer one, by then", ScreenDragPolicy.wayClear(25f, 24f, SLOP));
    }
}
