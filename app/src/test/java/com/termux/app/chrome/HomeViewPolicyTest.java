package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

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
        assertFalse("it has all the room", WallCanvas.roomInto(W, H, next.home, new int[4]));
        assertSame("asked again, nothing changes", next, shown(Kind.PLAIN_PHOTO, true, next));
        assertNotNull("one stored without a framing too", shown(Kind.PLAIN_PHOTO, true, null));
    }

    @Test
    public void aLayeredPhotoOrAStillKeepsItsOwnFraming() {
        WallCanvasRecord record = framedToItsEdges();
        assertSame(record, shown(Kind.LAYERED_PHOTO, true, record));
        assertSame(record, shown(Kind.STILL, true, record));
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
