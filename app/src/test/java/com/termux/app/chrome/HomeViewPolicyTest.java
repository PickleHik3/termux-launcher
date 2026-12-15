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

/** The reach a home view keeps below, and when a stored framing is re-fitted, per kind and place. */
public class HomeViewPolicyTest {

    private static final int W = 3000;
    private static final int H = 4000;
    private final float[] scratch = new float[8];

    /** A photo framed with no reach below: its home view runs to the picture's bottom edge. */
    private static WallCanvasRecord framedWithNoReachBelow() {
        return new WallCanvasRecord(W, H, new int[] {0, 0, 1800, H}, 0, 0, null);
    }

    private WallCanvasRecord shown(Kind kind, boolean below, WallCanvasRecord record) {
        return HomeViewPolicy.shown(kind, below, record, W, H, 1080, 2412, scratch);
    }

    @Test
    public void besideAPhotoFramedWithNoReachBelowIsReadBackUnchanged() {
        WallCanvasRecord record = framedWithNoReachBelow();
        assertSame(record, shown(Kind.PLAIN_PHOTO, false, record));
    }

    @Test
    public void besideAPhotoWithNoRecordStaysWithNone() {
        assertNull(shown(Kind.PLAIN_PHOTO, false, null));
    }

    @Test
    public void belowAnOldRecordWithoutReachIsRefittedByTheStandard() {
        WallCanvasRecord record = framedWithNoReachBelow();
        WallCanvasRecord next = shown(Kind.PLAIN_PHOTO, true, record);
        assertNotSame(record, next);
        int home = next.home[WallCanvas.BOTTOM] - next.home[WallCanvas.TOP];
        assertTrue(H - next.home[WallCanvas.BOTTOM] >= WallCanvas.STANDARD_REACH_BELOW * home - 1);
    }

    @Test
    public void belowAPhotoWithNoRecordGetsOne() {
        assertNotNull(shown(Kind.PLAIN_PHOTO, true, null));
    }

    @Test
    public void aLayeredPhotoOrAStillIsNeverRefitted() {
        WallCanvasRecord record = framedWithNoReachBelow();
        for (boolean axis : new boolean[] {true, false}) {
            assertSame(record, shown(Kind.LAYERED_PHOTO, axis, record));
            assertSame(record, shown(Kind.STILL, axis, record));
            assertFalse(HomeViewPolicy.refits(Kind.LAYERED_PHOTO, axis));
            assertFalse(HomeViewPolicy.refits(Kind.STILL, axis));
        }
    }

    @Test
    public void reachBelowIsTheStandardOnlyForAPhotoWithTheWorkspacesBelow() {
        assertEquals(WallCanvas.STANDARD_REACH_BELOW,
            HomeViewPolicy.reachBelow(Kind.PLAIN_PHOTO, true), 0f);
        assertEquals(0f, HomeViewPolicy.reachBelow(Kind.PLAIN_PHOTO, false), 0f);
        assertEquals(0f, HomeViewPolicy.reachBelow(Kind.LAYERED_PHOTO, true), 0f);
        assertEquals(0f, HomeViewPolicy.reachBelow(Kind.STILL, true), 0f);
        assertTrue(HomeViewPolicy.framesReachBelow(true));
        assertFalse(HomeViewPolicy.framesReachBelow(false));
        assertEquals(WallCanvas.STANDARD_REACH_BELOW, HomeViewPolicy.driftReachBelow(), 0f);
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
