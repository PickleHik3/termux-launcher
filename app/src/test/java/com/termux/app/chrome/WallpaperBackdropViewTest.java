package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** When the self-drawn wallpaper shows, what it keeps, and when it gets out of the way. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallpaperBackdropViewTest {

    private static final Rect PORTRAIT = new Rect(0, 0, 100, 200);
    private static final Rect LANDSCAPE = new Rect(0, 0, 200, 100);
    private static final int DIM = 0x80000000;

    private WallpaperBackdropView backdrop;

    @Before
    public void setUp() {
        backdrop = new WallpaperBackdropView((Application) RuntimeEnvironment.getApplication());
        layout(backdrop, PORTRAIT.width(), PORTRAIT.height());
    }

    private static void layout(@androidx.annotation.NonNull View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static Bitmap frame(@androidx.annotation.NonNull Rect rect) {
        return Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888);
    }

    @Test
    public void startsOutOfTheWayWithNothingToShow() {
        assertEquals(View.INVISIBLE, backdrop.getVisibility());
        assertNull(backdrop.heldFrame());
        assertFalse(backdrop.isOpaque());
    }

    @Test
    public void aFrameShowsOpaqueAndIsHeldForTheCache() {
        Bitmap wallpaper = frame(PORTRAIT);
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);
        assertEquals(View.VISIBLE, backdrop.getVisibility());
        assertSame(wallpaper, backdrop.heldFrame());
        assertTrue(backdrop.isOpaque());
    }

    @Test
    public void noFrameYetLeavesTheSystemWallpaperShowing() {
        backdrop.showFrame(null, PORTRAIT, DIM);
        assertEquals(View.INVISIBLE, backdrop.getVisibility());
        assertNull(backdrop.heldFrame());
    }

    /** Emulator, 12-24: with Android's animations switched off or on, the next change was black until the new cut landed. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aCutWithOtherMarginsKeepsTheOneAlreadyUpAndCoversTheScreen() {
        Rect wide = new Rect(-10, 0, 110, 220);
        WallpaperParallax parallax = new WallpaperParallax();
        backdrop.setParallax(parallax);
        for (Rect[] change : new Rect[][] {{wide, PORTRAIT}, {PORTRAIT, wide}}) {
            Bitmap up = frame(change[0]);
            up.eraseColor(Color.GREEN);
            backdrop.showFrame(up, change[0], 0);
            backdrop.showFrame(null, change[1], 0);
            assertEquals(View.VISIBLE, backdrop.getVisibility());
            assertSame(up, backdrop.heldFrame());
            for (float offset : new float[] {-10f, 0f, 10f}) {
                parallax.setOffsetPx(offset);
                parallax.setOffsetYPx(offset + 10f);
                Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
                backdrop.draw(new android.graphics.Canvas(drawn));
                assertEquals("left, " + offset, Color.GREEN, drawn.getPixel(0, 100));
                assertEquals("right, " + offset, Color.GREEN, drawn.getPixel(99, 100));
                assertEquals("bottom, " + offset, Color.GREEN, drawn.getPixel(50, 199));
            }
            Bitmap next = frame(change[1]);
            backdrop.showFrame(next, change[1], 0);
            assertSame("the new one takes over", next, backdrop.heldFrame());
        }
    }

    @Test
    public void aPendingFrameKeepsTheOneAlreadyUpWhileTheGeometryHolds() {
        Bitmap wallpaper = frame(PORTRAIT);
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);
        backdrop.showFrame(null, PORTRAIT, DIM);
        assertEquals(View.VISIBLE, backdrop.getVisibility());
        assertSame(wallpaper, backdrop.heldFrame());
    }

    @Test
    public void aMovedFrameRectDropsTheHeldFrameRatherThanShowItShifted() {
        backdrop.showFrame(frame(PORTRAIT), PORTRAIT, DIM);
        layout(backdrop, LANDSCAPE.width(), LANDSCAPE.height());
        backdrop.showFrame(null, LANDSCAPE, DIM);
        assertEquals(View.INVISIBLE, backdrop.getVisibility());
        assertNull(backdrop.heldFrame());
    }

    @Test
    public void aRecycledFrameIsNeverDrawn() {
        Bitmap wallpaper = frame(PORTRAIT);
        wallpaper.recycle();
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);
        assertEquals(View.INVISIBLE, backdrop.getVisibility());
        assertNull(backdrop.heldFrame());
    }

    @Test
    public void hidingLetsGoOfTheFrameSoTheCacheCanRecycleIt() {
        backdrop.showFrame(frame(PORTRAIT), PORTRAIT, DIM);
        backdrop.hide();
        assertEquals(View.INVISIBLE, backdrop.getVisibility());
        assertNull(backdrop.heldFrame());
        assertFalse(backdrop.isOpaque());
    }

    @Test
    public void aFrameThatDoesNotCoverTheViewIsNotClaimedOpaque() {
        Rect halfHeight = new Rect(0, 0, PORTRAIT.width(), PORTRAIT.height() / 2);
        backdrop.showFrame(frame(halfHeight), halfHeight, Color.TRANSPARENT);
        assertEquals(View.VISIBLE, backdrop.getVisibility());
        assertFalse(backdrop.isOpaque());
    }

    /**
     * A managed wallpaper's frame is wider than the screen by the parallax's whole travel and
     * anchored at the screen's left edge, so it covers the view at every offset the pan reaches.
     */
    @Test
    public void aWideParallaxFrameStillCoversTheViewAndFollowsTheOffset() {
        Rect wide = new Rect(0, 0, PORTRAIT.width() * 3 / 2, PORTRAIT.height());
        WallpaperParallax parallax = new WallpaperParallax();
        backdrop.setParallax(parallax);
        backdrop.showFrame(frame(wide), wide, DIM);
        assertEquals(View.VISIBLE, backdrop.getVisibility());
        assertTrue(backdrop.isOpaque());
        assertTrue("an offset the pan can reach is accepted", parallax.setOffsetPx(50f));
        assertFalse("and the same offset again is not a move", parallax.setOffsetPx(50f));
        assertTrue(backdrop.isOpaque());
    }

    // ------------------------------------------------------------- crossfade

    @Test
    public void aCrossfadedSwapKeepsTheOldFrameAliveWhileItFades() {
        Bitmap wallpaper = frame(PORTRAIT);
        Bitmap replacement = frame(PORTRAIT);
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);

        backdrop.showFrame(replacement, PORTRAIT, DIM, true);

        assertSame("the target frame is up right away for the next obtain() to compare against",
            replacement, backdrop.heldFrame());
        assertSame("the previous frame is still held so the cache cannot recycle it mid-fade",
            wallpaper, backdrop.fadingFrame());
    }

    @Test
    public void aSwapWithoutCrossfadeNeverKeepsAPreviousFrame() {
        Bitmap wallpaper = frame(PORTRAIT);
        Bitmap replacement = frame(PORTRAIT);
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);

        backdrop.showFrame(replacement, PORTRAIT, DIM, false);

        assertSame(replacement, backdrop.heldFrame());
        assertNull("a rotation or a radius change lands outright, nothing to fade from",
            backdrop.fadingFrame());
    }

    @Test
    public void aCrossfadeIsNeverOfferedAcrossAMovedFrameRect() {
        Bitmap wallpaper = frame(PORTRAIT);
        backdrop.showFrame(wallpaper, PORTRAIT, DIM);
        layout(backdrop, LANDSCAPE.width(), LANDSCAPE.height());

        backdrop.showFrame(frame(LANDSCAPE), LANDSCAPE, DIM, true);

        assertNull("the pixels would land in the wrong place, so this still swaps outright",
            backdrop.fadingFrame());
    }

    @Test
    public void theFirstFrameEverShownNeverFadesFromAnything() {
        backdrop.showFrame(frame(PORTRAIT), PORTRAIT, DIM, true);
        assertNull(backdrop.fadingFrame());
    }

    @Test
    public void destRectIsTheFrameRectMinusTheLaidOutOrigin() {
        Rect dest = new Rect();
        // The decor's rect reaches under the status bar; the view sits below it at (10, 30). The
        // origin is the laid-out one, so a root the editor has scaled to 0.76 changes nothing.
        WallpaperBackdropView.destFor(new Rect(0, 0, 100, 200), 10, 30, dest);
        assertEquals(new Rect(-10, -30, 90, 170), dest);
    }
}
