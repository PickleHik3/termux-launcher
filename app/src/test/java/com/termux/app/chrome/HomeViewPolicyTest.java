package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.HomeViewPolicy.Kind;
import com.termux.app.wall.WallCanvas;

import org.junit.Test;

/** How a stored framing is shown, per kind of wallpaper. */
public class HomeViewPolicyTest {

    private static final int W = 3000;
    private static final int H = 4000;

    /** A photo framed from edge to edge. */
    private static WallCanvasRecord framedToItsEdges() {
        return new WallCanvasRecord(W, H, new int[] {0, 0, 1800, H}, 0, 0, null);
    }

    private static WallCanvasRecord shown(Kind kind, boolean moves, WallCanvasRecord record) {
        return HomeViewPolicy.shown(kind, moves, record, W, H, 1080, 2412);
    }

    @Test
    public void withParallaxOffAPhotoIsShownAsItWasFramed() {
        WallCanvasRecord record = framedToItsEdges();
        assertSame(record, shown(Kind.PLAIN_PHOTO, false, record));
        assertNull(shown(Kind.PLAIN_PHOTO, false, null));
    }

    @Test
    public void aPhotoThatMovesGetsItsRoomAndTheStoredFramingStays() {
        WallCanvasRecord record = framedToItsEdges();
        WallCanvasRecord next = shown(Kind.PLAIN_PHOTO, true, record);
        assertNotSame(record, next);
        assertEquals(framedToItsEdges(), record);
        assertFalse("it has all the room", WallCanvas.roomInto(W, H, next.home, null, new int[4]));
        assertSame("asked again, nothing changes", next, shown(Kind.PLAIN_PHOTO, true, next));
        assertNotNull("one stored without a framing too", shown(Kind.PLAIN_PHOTO, true, null));
    }

    @Test
    public void aPhotoTheUserFramedWhileItMovedIsShownAsTheyLeftIt() {
        WallCanvasRecord whole = framedToItsEdges();
        WallCanvasRecord chosen = new WallCanvasRecord(W, H, whole.home, 0, 0, null, true);
        assertSame(chosen, shown(Kind.PLAIN_PHOTO, true, chosen));
        assertSame("with Parallax off", chosen, shown(Kind.LAYERED_PHOTO, false, chosen));
    }

    @Test
    public void aPhotoTheUserFramedKeepsRoomForItsLayersToFollowATilt() {
        // Zoomed out until Home shows it whole; at the opening zoom, with nothing kept above; and zoomed in.
        int[][] homes = {framedToItsEdges().home, {W / 10, 0, W / 10 + W * 7 / 10, H * 7 / 10},
            {W / 4, H / 4, W * 3 / 4, H * 3 / 4}};
        for (int[] home : homes) {
            WallCanvasRecord chosen = new WallCanvasRecord(W, H, home, 0, 0, null, true);
            WallCanvasRecord next = shown(Kind.LAYERED_PHOTO, true, chosen);
            assertTrue(next.roomChosen);
            WallCanvas.Layout layout = new WallCanvas.Layout();
            WallCanvas.layout(W, H, next.home, 1080, 2412, HomeViewPolicy.marginRule(Kind.LAYERED_PHOTO), new float[4], layout);
            for (int side = 0; side < 4; side++) assertTrue("margin " + side, layout.margin[side] > 0);
            float shrunk = (float) (next.home[2] - next.home[0]) / (home[2] - home[0]);
            assertTrue("hardly larger than framed: " + shrunk, shrunk > 0.9f);
        }
        WallCanvasRecord inside = new WallCanvasRecord(W, H, homes[2], 0, 0, null, true);
        assertSame("one with the room is left alone", inside, shown(Kind.LAYERED_PHOTO, true, inside));
    }

    @Test
    public void aStillKeepsItsOwnFraming() {
        WallCanvasRecord record = framedToItsEdges();
        assertSame(record, shown(Kind.STILL, true, record));
    }

    @Test
    public void aPhotoWithLayersHasEveryStepWholeAndItsMarginsAround() {
        WallCanvasRecord record = framedToItsEdges();
        assertSame("with Parallax off as it was framed", record, shown(Kind.LAYERED_PHOTO, false, record));
        for (WallCanvasRecord stored : new WallCanvasRecord[] {record, null}) {
            WallCanvasRecord next = shown(Kind.LAYERED_PHOTO, true, stored);
            WallCanvas.Layout layout = new WallCanvas.Layout();
            WallCanvas.layout(W, H, next.home, 1080, 2412, HomeViewPolicy.marginRule(Kind.LAYERED_PHOTO), new float[4], layout);
            assertEquals(1080 * WallCanvas.STANDARD_REACH_LEFT, layout.reach[WallCanvas.LEFT], 2);
            assertTrue(layout.reach[WallCanvas.RIGHT] >= 1080 * WallCanvas.ROOM_RIGHT - 3);
            assertTrue(layout.reach[WallCanvas.BOTTOM] >= 2412 * WallCanvas.ROOM_BELOW - 2);
            for (int side = 0; side < 4; side++) assertTrue("margin " + side, layout.margin[side] > 0);
        }
    }

    @Test
    public void onlyALayeredPhotoKeepsMargins() {
        assertNotNull(HomeViewPolicy.marginRule(Kind.LAYERED_PHOTO));
        assertNull(HomeViewPolicy.marginRule(Kind.PLAIN_PHOTO));
        assertNull(HomeViewPolicy.marginRule(Kind.STILL));
    }

    @Test
    public void theKindFollowsTheActiveWallpaper() {
        assertEquals(Kind.LAYERED_PHOTO, HomeViewPolicy.kindOf(true, true));
        assertEquals(Kind.STILL, HomeViewPolicy.kindOf(false, true));
        assertEquals(Kind.PLAIN_PHOTO, HomeViewPolicy.kindOf(false, false));
    }
}
