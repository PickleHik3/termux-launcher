package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The one radius the scene's frame is blurred at ({@link LiveSceneFrame#noteBlurRadius}). */
public class LiveSceneFrameRadiusTest {

    private static final long WINDOW = 3001L;

    @Before
    public void setUp() {
        LiveSceneFrame.resetRadius();
    }

    @After
    public void tearDown() {
        LiveSceneFrame.resetRadius();
    }

    @Test
    public void theSmallestAskOfAWindowIsTheRadius() {
        LiveSceneFrame.noteBlurRadius(12, 1L);
        LiveSceneFrame.noteBlurRadius(7, 2L);
        LiveSceneFrame.noteBlurRadius(41, 3L);
        LiveSceneFrame.noteBlurRadius(12, 1L + WINDOW);
        assertEquals(7, LiveSceneFrame.blurRadiusDp());
    }

    @Test
    public void aOneOffLargerAskCannotHoldTheRadiusWhileGlassOnScreenAsks() {
        // A return to Home: the Terminal's own Blur asks once at 41 dp, while the Home glass that
        // stands on the frame asks for its 7 dp with every frame it draws. Before, the 41 dp ask
        // alone filled a window and every Home glass stood on a 41 dp frame until the next redress.
        long t = 1L;
        for (int frame = 0; frame < 4; frame++, t += 1000L) LiveSceneFrame.noteBlurRadius(7, t);
        LiveSceneFrame.noteBlurRadius(41, t);
        for (int frame = 0; frame < 8; frame++, t += 1000L) {
            LiveSceneFrame.noteBlurRadius(7, t);
            assertEquals(7, LiveSceneFrame.blurRadiusDp());
        }
    }

    @Test
    public void followsASliderWithinAWindow() {
        LiveSceneFrame.noteBlurRadius(7, 1L);
        LiveSceneFrame.noteBlurRadius(20, 1L + WINDOW);
        LiveSceneFrame.noteBlurRadius(20, 1L + 2 * WINDOW);
        assertEquals(20, LiveSceneFrame.blurRadiusDp());
    }
}
