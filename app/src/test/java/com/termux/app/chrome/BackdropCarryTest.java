package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * What Home's wallpaper shows across a relaunch (dark mode, font size, language): the frame the
 * last activity drew, until the new one's own lands ({@link BackdropCarry}).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class BackdropCarryTest {

    private static final Rect PORTRAIT = new Rect(0, 0, 100, 200);
    private static final Rect LANDSCAPE = new Rect(0, 0, 200, 100);
    private static final int DIM = 0;

    private final BackdropCarry carry = new BackdropCarry();
    private WallpaperBackdropView relaunched;
    private Bitmap lastFrame;

    @Before
    public void relaunch() {
        WallpaperBackdropView old = backdrop();
        lastFrame = frame(PORTRAIT);
        old.showFrame(lastFrame, PORTRAIT, DIM);
        Rect rect = new Rect();
        old.copyHeldFrameRect(rect);
        carry.hold(old.heldFrame(), rect);
        relaunched = backdrop();
    }

    private static WallpaperBackdropView backdrop() {
        WallpaperBackdropView view =
            new WallpaperBackdropView((Application) RuntimeEnvironment.getApplication());
        view.measure(View.MeasureSpec.makeMeasureSpec(PORTRAIT.width(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(PORTRAIT.height(), View.MeasureSpec.EXACTLY));
        view.layout(0, 0, PORTRAIT.width(), PORTRAIT.height());
        return view;
    }

    private static Bitmap frame(@NonNull Rect rect) {
        return Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888);
    }

    private void pass(Bitmap fresh, Rect rect) {
        relaunched.showFrame(carry.frameFor(fresh, rect, false), rect, DIM);
    }

    @Test
    public void theNewHomeShowsTheLastFrameWhileItsOwnDecodes() {
        pass(null, PORTRAIT);
        assertEquals(View.VISIBLE, relaunched.getVisibility());
        assertTrue(relaunched.isOpaque());
        assertSame(lastFrame, relaunched.heldFrame());
    }

    @Test
    public void itsOwnFrameTakesOverForGood() {
        pass(null, PORTRAIT);
        Bitmap own = frame(PORTRAIT);
        pass(own, PORTRAIT);
        assertSame(own, relaunched.heldFrame());
        // The carried frame is let go: a later miss on new geometry falls back to nothing.
        pass(null, LANDSCAPE);
        assertNull(relaunched.heldFrame());
        pass(null, PORTRAIT);
        assertNull(relaunched.heldFrame());
    }

    @Test
    public void theTornDownActivitysLastPassesLeaveTheFrameForTheNextOne() {
        // The old activity, after its teardown: its own frame lands, then it leaves self-drawn.
        carry.frameFor(frame(PORTRAIT), PORTRAIT, true);
        carry.leaveSelfDrawn(true);
        pass(null, PORTRAIT);
        assertSame(lastFrame, relaunched.heldFrame());
    }

    @Test
    public void aFrameForOtherGeometryIsNeverShownAsAShiftedCrop() {
        pass(null, LANDSCAPE);
        assertEquals(View.INVISIBLE, relaunched.getVisibility());
        assertNull(relaunched.heldFrame());
    }

    @Test
    public void theBlurredFramesAreTakenOnceAndGoUnderPressure() {
        WallpaperBlurCache cache = new WallpaperBlurCache(new FakeWallpaperBlurSource());
        cache.obtain(12, new android.view.View(org.robolectric.RuntimeEnvironment.getApplication()));
        WallpaperBlurCache.HandOver blurred = cache.handOver();
        assertNotNull(blurred);
        assertFalse("a start, not a relaunch", carry.takeRelaunch());
        carry.relaunch(blurred);
        assertSame(blurred, carry.takeBlurred());
        assertNull(carry.takeBlurred());
        assertTrue(carry.takeRelaunch());
        assertFalse(carry.takeRelaunch());
        carry.relaunch(blurred);
        carry.drop();
        assertNull(carry.takeBlurred());
        assertTrue("it waits for the terminals all the same", carry.takeRelaunch());
    }
}
