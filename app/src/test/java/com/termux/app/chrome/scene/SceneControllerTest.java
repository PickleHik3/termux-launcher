package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import com.termux.app.wall.WallCanvas;
import org.junit.Test;

/** The scene's own pan over the map of places, which never reads the managed still. */
public class SceneControllerTest {

    private static final int HEIGHT = 2400;

    @Test public void anAppOnlySceneGoesDownWithoutAManagedStill() {
        // A shader: a row's step, held to the standard reach below, whatever any managed photo holds.
        assertEquals(240f, SceneController.panDownPx(true, false, null, HEIGHT, 1f), 0.5f);
        assertEquals(WallCanvas.STANDARD_REACH_BELOW * HEIGHT, SceneController.panDownPx(true, false, null, HEIGHT, 9f), 0.5f);
        // A framed video: its own room below the home view (a quarter of the frame under 0.75).
        float[] home = {0f, 0.25f, 1f, 0.75f};
        assertEquals(240f, SceneController.panDownPx(true, true, home, HEIGHT, 1f), 0.5f);
        assertEquals(0.25f / 0.5f * HEIGHT, SceneController.panDownPx(true, true, home, HEIGHT, 9f), 0.5f);
        // A video with no framing keeps the centre cover: nothing to go down into.
        assertEquals(0f, SceneController.panDownPx(true, true, null, HEIGHT, 1f), 0f);
        // Drift off sends zero for both.
        assertEquals(0f, SceneController.panDownPx(false, false, null, HEIGHT, 2f), 0f);
        assertEquals(0f, SceneController.panDownPx(false, true, home, HEIGHT, 1f), 0f);
    }

    @Test public void anAppOnlyShaderGoesAcrossByTheStandardReach() {
        assertEquals(0f, SceneController.panAcrossPx(true, 1000, 0f), 0f);
        assertEquals(125f, SceneController.panAcrossPx(true, 1000, 1f), 0.5f);
        assertEquals(-125f, SceneController.panAcrossPx(true, 1000, -1f), 0.5f);
        assertEquals("the reach's end", WallCanvas.STANDARD_REACH_RIGHT * 1000, SceneController.panAcrossPx(true, 1000, 20f), 1f);
        assertEquals("a screen with no width", 0f, SceneController.panAcrossPx(true, 0, 1f), 0f);
        // Drift off, reduced motion or landscape all reach the one gate as false.
        assertEquals(0f, SceneController.panAcrossPx(false, 1000, 2f), 0f);
    }
}
