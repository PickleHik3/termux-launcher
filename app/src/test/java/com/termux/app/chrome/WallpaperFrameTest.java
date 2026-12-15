package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.HomeViewPolicy.Kind;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallParallax;

import org.junit.Test;

/**
 * The wallpaper's frame and pan numbers. {@link Old} is the arithmetic the activity did on every
 * ask before the value existed, kept here as the parity reference.
 */
public class WallpaperFrameTest {

    private static final int SW = 1080;
    private static final int SH = 2412;

    /** A photo framed with reach on every side of its home view. */
    private static WallCanvasRecord framed() {
        return new WallCanvasRecord(3600, 3200, new int[] {600, 200, 1600, 2600}, 0, 0, null);
    }

    /** The old getWallpaperCaptureFrameRect and its field writes, as plain numbers. */
    private static final class Old {
        int left, top, right, bottom, spare, panLeft, panDown;
        boolean anchored, sourceSet;
        final int[] extents = new int[4];
        final float[] source = new float[4];

        Old(int l, int t, int w, int h, boolean panning, boolean stacked, WallCanvasRecord record,
            WallCanvas.MarginRule rule, int mw, int mh) {
            left = l; top = t; right = l + w; bottom = t + h;
            if (record != null) {
                WallCanvas.Layout layout = new WallCanvas.Layout();
                WallCanvas.layout(record.pictureWidth, record.pictureHeight, record.home, w, h,
                    rule, new float[4], layout);
                WallCanvas.frameExtentsInto(layout, panning, stacked, extents);
                WallCanvas.frameSourceInto(record.home, h, extents, source);
                sourceSet = true;
                anchored = true;
                spare = panning ? layout.reach[WallCanvas.RIGHT] : 0;
                panLeft = panning ? layout.reach[WallCanvas.LEFT] : 0;
                panDown = panning && stacked ? layout.reach[WallCanvas.BOTTOM] : 0;
                left -= extents[WallCanvas.LEFT];
                top -= extents[WallCanvas.TOP];
                right += extents[WallCanvas.RIGHT];
                bottom += extents[WallCanvas.BOTTOM];
                return;
            }
            int span = w;
            if (panning && mw > 0 && mh > 0) span = WallParallax.spanPx(mw, mh, w, h);
            spare = Math.max(0, span - w);
            extents[WallCanvas.RIGHT] = spare;
            right = l + span;
        }
    }

    private static void assertParity(boolean panning, boolean stacked, WallCanvasRecord record,
                                     Kind kind, int mw, int mh) {
        WallCanvas.MarginRule rule = record == null ? null : HomeViewPolicy.marginRule(kind);
        int managedW = record == null && panning ? mw : 0;
        int managedH = record == null && panning ? mh : 0;
        Old old = new Old(0, 40, SW, SH, panning, stacked, record, rule, managedW, managedH);
        WallpaperFrame now = WallpaperFrame.of(0, 40, SW, SH, panning, stacked, record, rule,
            managedW, managedH);
        String why = "panning=" + panning + " stacked=" + stacked + " kind=" + kind
            + " record=" + (record != null);
        assertEquals(why, old.left, now.captureLeft());
        assertEquals(why, old.top, now.captureTop());
        assertEquals(why, old.right - old.left, now.captureWidth());
        assertEquals(why, old.bottom - old.top, now.captureHeight());
        assertEquals(why, old.spare, now.sparePx());
        assertEquals(why, old.panLeft, now.panLeftPx());
        assertEquals(why, old.panDown, now.panDownPx());
        assertEquals(why, old.anchored, now.anchored());
        assertEquals(why, old.sourceSet, now.hasSource());
        assertArrayEquals(why, old.extents, now.extents());
        if (old.sourceSet) assertArrayEquals(why, old.source, now.source(), 0f);
    }

    @Test
    public void plainPhotoWithWorkspacesBelowMatches() {
        assertParity(true, true, framed(), Kind.PLAIN_PHOTO, 0, 0);
        assertParity(false, true, framed(), Kind.PLAIN_PHOTO, 0, 0);
    }

    @Test
    public void plainPhotoWithWorkspacesBesideMatches() {
        assertParity(true, false, framed(), Kind.PLAIN_PHOTO, 0, 0);
        assertParity(false, false, framed(), Kind.PLAIN_PHOTO, 0, 0);
    }

    @Test
    public void layeredPhotoMatches() {
        assertParity(true, false, framed(), Kind.LAYERED_PHOTO, 0, 0);
        assertParity(true, true, framed(), Kind.LAYERED_PHOTO, 0, 0);
        assertParity(false, true, framed(), Kind.LAYERED_PHOTO, 0, 0);
    }

    @Test
    public void shaderStillAndVideoMatch() {
        assertParity(true, true, framed(), Kind.STILL, 0, 0);
        assertParity(true, false, framed(), Kind.STILL, 0, 0);
        assertParity(false, false, framed(), Kind.STILL, 0, 0);
    }

    @Test
    public void noRecordMatchesWideAndOneScreenPictures() {
        assertParity(true, true, null, Kind.PLAIN_PHOTO, 2000, 2412);
        assertParity(true, false, null, Kind.PLAIN_PHOTO, 1080, 2412);
        assertParity(false, true, null, Kind.PLAIN_PHOTO, 2000, 2412);
        assertParity(true, true, null, Kind.PLAIN_PHOTO, 0, 0);
    }

    @Test
    public void aPanningPhotoWithReachAnchorsAndPans() {
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, true, framed(), null, 0, 0);
        assertTrue(frame.anchored());
        assertTrue(frame.sparePx() > 0 || frame.panLeftPx() > 0);
        assertTrue(frame.captureWidth() >= SW);
    }

    @Test
    public void aWallpaperWithNoRecordIsNotAnchoredAndPansOnlyRight() {
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, true, null, null, 2000, 2412);
        assertFalse(frame.anchored());
        assertFalse(frame.hasSource());
        assertEquals(0, frame.panLeftPx());
        assertEquals(0, frame.panDownPx());
        assertEquals(frame.sparePx(), frame.extents()[WallCanvas.RIGHT]);
        assertEquals(SW + frame.sparePx(), frame.captureWidth());
    }

    @Test
    public void isForAnswersOnlyTheSameInputs() {
        WallCanvasRecord record = framed();
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, true, record, null, 0, 0);
        assertTrue(frame.isFor(0, 0, SW, SH, true, true, framed(), null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH, true, false, record, null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH - 1, true, true, record, null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH, false, true, record, null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH, true, true, null, null, 0, 0));
    }

    @Test
    public void theKeyboardIsNotAnInputOfTheFrame() {
        // The frame is the decor's rect, which the keyboard does not resize (the app's window
        // does not pan or resize for it); the same inputs give the same numbers.
        WallpaperFrame a = WallpaperFrame.of(0, 0, SW, SH, true, true, framed(), null, 0, 0);
        WallpaperFrame b = WallpaperFrame.of(0, 0, SW, SH, true, true, framed(), null, 0, 0);
        assertEquals(a.captureWidth(), b.captureWidth());
        assertArrayEquals(a.extents(), b.extents());
    }
}
