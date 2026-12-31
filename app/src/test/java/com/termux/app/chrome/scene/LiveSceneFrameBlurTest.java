package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Shader;
import android.os.Looper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** When the scene's frame changes its blur ({@link LiveSceneFrame#blurRadiusDp}). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LiveSceneFrameBlurTest {

    private int mMoved;
    private final LiveSceneFrame.Surface mDock = () -> { };
    private final LiveSceneFrame.Surface mWindow = () -> { };

    @Before
    public void setUp() {
        LiveSceneFrame.clear();
        LiveSceneFrame.setBlurListener(() -> mMoved++);
        frameDrawnBy(mDock, 25);
        mMoved = 0;
    }

    @After
    public void tearDown() {
        LiveSceneFrame.clear();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** A frame comes out and {@code surface} draws it. */
    private void frameDrawnBy(LiveSceneFrame.Surface surface, int blurDp) {
        publish();
        LiveSceneFrame.noteDrawn(surface, blurDp);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void publish() {
        Bitmap bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        LiveSceneFrame.publish(bitmap,
            new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void glassWithASmallerBlurIsFollowedAndTheSceneToldOnce() {
        LiveSceneFrame.noteDrawn(mWindow, 8);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        LiveSceneFrame.noteDrawn(mWindow, 8);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(8, LiveSceneFrame.blurRadiusDp());
        assertEquals(1, mMoved);
    }

    @Test
    public void theBlurIsReadOnceEveryGlassOfTheFrameHasDrawn() {
        LiveSceneFrame.noteDrawn(mWindow, 8);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(8, LiveSceneFrame.blurRadiusDp());
        mMoved = 0;
        publish();
        // Both redraw in one window frame, the larger one first.
        LiveSceneFrame.noteDrawn(mDock, 25);
        LiveSceneFrame.noteDrawn(mWindow, 8);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(8, LiveSceneFrame.blurRadiusDp());
        assertEquals(0, mMoved);
    }

    @Test
    public void theBlurComesBackWhenThatGlassHasLeft() {
        frameDrawnBy(mWindow, 8);
        assertEquals(8, LiveSceneFrame.blurRadiusDp());
        frameDrawnBy(mDock, 25);
        assertEquals(25, LiveSceneFrame.blurRadiusDp());
    }

    @Test
    public void newGlassThatWantsMoreAsksForAFrameToSeeWhoIsStillThere() {
        // A restyled window is a new glass beside its old one, which draws no more: at rest the old
        // one's smaller blur stood until something woke the shader.
        frameDrawnBy(mWindow, 8);
        mMoved = 0;
        LiveSceneFrame.Surface restyled = () -> { };
        LiveSceneFrame.noteDrawn(restyled, 25);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("one more frame is asked for", 1, mMoved);
        assertEquals("the old glass may still show", 8, LiveSceneFrame.blurRadiusDp());
        frameDrawnBy(restyled, 25);
        assertEquals(25, LiveSceneFrame.blurRadiusDp());
        assertEquals(2, mMoved);
    }

    @Test
    public void glassOfTwoBlursSideBySideAsksForNoFrameAfterFrame() {
        frameDrawnBy(mWindow, 8);
        LiveSceneFrame.noteDrawn(mDock, 25);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        mMoved = 0;
        for (int i = 0; i < 5; i++) {
            frameDrawnBy(mWindow, 8);
            LiveSceneFrame.noteDrawn(mDock, 25);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(0, mMoved);
        assertEquals(8, LiveSceneFrame.blurRadiusDp());
    }

    @Test
    public void theFirstBlurIsTakenOnlyBeforeAnyGlassHasDrawn() {
        LiveSceneFrame.startBlur(12);
        assertEquals(25, LiveSceneFrame.blurRadiusDp());
    }
}
