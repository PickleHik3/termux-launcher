package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
        boolean sourceSet;
        final int[] extents = new int[4];
        final float[] source = new float[4];

        Old(int l, int t, int w, int h, boolean panning, WallCanvasRecord record,
            WallCanvas.MarginRule rule, int mw, int mh) {
            left = l; top = t; right = l + w; bottom = t + h;
            if (record != null) {
                WallCanvas.Layout layout = new WallCanvas.Layout();
                WallCanvas.layout(record.pictureWidth, record.pictureHeight, record.home, w, h,
                    rule, new float[4], layout);
                WallCanvas.frameExtentsInto(layout, panning, extents);
                WallCanvas.frameSourceInto(record.home, h, extents, source);
                sourceSet = true;
                spare = panning ? layout.reach[WallCanvas.RIGHT] : 0;
                panLeft = panning ? layout.reach[WallCanvas.LEFT] : 0;
                panDown = panning ? layout.reach[WallCanvas.BOTTOM] : 0;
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

    private static void assertParity(boolean panning, WallCanvasRecord record,
                                     Kind kind, int mw, int mh) {
        WallCanvas.MarginRule rule = record == null ? null : HomeViewPolicy.marginRule(kind);
        int managedW = record == null && panning ? mw : 0;
        int managedH = record == null && panning ? mh : 0;
        Old old = new Old(0, 40, SW, SH, panning, record, rule, managedW, managedH);
        WallpaperFrame now = WallpaperFrame.of(0, 40, SW, SH, panning, record, rule,
            managedW, managedH);
        String why = "panning=" + panning + " kind=" + kind
            + " record=" + (record != null);
        assertEquals(why, old.left, now.captureLeft());
        assertEquals(why, old.top, now.captureTop());
        assertEquals(why, old.right - old.left, now.captureWidth());
        assertEquals(why, old.bottom - old.top, now.captureHeight());
        assertEquals(why, old.spare, now.sparePx());
        assertEquals(why, old.panLeft, now.panLeftPx());
        assertEquals(why, old.panDown, now.panDownPx());
        assertEquals(why, old.sourceSet, now.hasSource());
        assertArrayEquals(why, old.extents, now.extents());
        if (old.sourceSet) assertArrayEquals(why, old.source, now.source(), 0f);
    }

    @Test
    public void plainPhotoMatches() {
        assertParity(true, framed(), Kind.PLAIN_PHOTO, 0, 0);
        assertParity(false, framed(), Kind.PLAIN_PHOTO, 0, 0);
    }

    @Test
    public void layeredPhotoMatches() {
        assertParity(true, framed(), Kind.LAYERED_PHOTO, 0, 0);
        assertParity(false, framed(), Kind.LAYERED_PHOTO, 0, 0);
    }

    @Test
    public void shaderStillAndVideoMatch() {
        assertParity(true, framed(), Kind.STILL, 0, 0);
        assertParity(false, framed(), Kind.STILL, 0, 0);
    }

    @Test
    public void noRecordMatchesWideAndOneScreenPictures() {
        assertParity(true, null, Kind.PLAIN_PHOTO, 2000, 2412);
        assertParity(true, null, Kind.PLAIN_PHOTO, 1080, 2412);
        assertParity(false, null, Kind.PLAIN_PHOTO, 2000, 2412);
        assertParity(true, null, Kind.PLAIN_PHOTO, 0, 0);
    }

    @Test
    public void aWallpaperWithNoRecordPansOnlyRight() {
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, null, null, 2000, 2412);
        assertFalse(frame.hasSource());
        assertEquals(0, frame.panLeftPx());
        assertEquals(0, frame.panDownPx());
        assertEquals(frame.sparePx(), frame.extents()[WallCanvas.RIGHT]);
        assertEquals(SW + frame.sparePx(), frame.captureWidth());
    }

    @Test
    public void twoOfTheSameInputsAreEqual() {
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, framed(), null, 0, 0);
        assertEquals(frame, WallpaperFrame.of(0, 0, SW, SH, true, framed(), null, 0, 0));
        assertEquals(frame.hashCode(), WallpaperFrame.of(0, 0, SW, SH, true, framed(), null, 0, 0).hashCode());
        assertNotEquals(frame, WallpaperFrame.of(0, 0, SW, SH, false, framed(), null, 0, 0));
        assertNotEquals(frame, WallpaperFrame.of(0, 0, SW, SH, true, null, null, 0, 0));
    }

    @Test
    public void isForAnswersOnlyTheSameInputs() {
        WallCanvasRecord record = framed();
        WallpaperFrame frame = WallpaperFrame.of(0, 0, SW, SH, true, record, null, 0, 0);
        assertTrue(frame.isFor(0, 0, SW, SH, true, framed(), null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH - 1, true, record, null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH, false, record, null, 0, 0));
        assertFalse(frame.isFor(0, 0, SW, SH, true, null, null, 0, 0));
    }
}
