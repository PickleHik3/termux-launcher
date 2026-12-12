package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.wall.WallCanvas;
import org.junit.Test;

/** The scene's own drift down through Trmx's stack, which never reads the managed still. */
public class SceneControllerTest {

    private static final int HEIGHT = 2400;

    @Test public void appOnlySceneDriftsWithoutManagedStill() {
        // A shader: the standard reach below, whatever any managed photo holds.
        assertEquals(300f, SceneController.stackDriftPx(true, false, null, HEIGHT, 2f, 0, 2), 0.5f);
        assertEquals(150f, SceneController.stackDriftPx(true, false, null, HEIGHT, 1f, 0, 2), 0.5f);
        // A framed video: its own room below the home view (a quarter of the frame under 0.75).
        float[] home = {0f, 0.25f, 1f, 0.75f};
        float video = SceneController.stackDriftPx(true, true, home, HEIGHT, 1f, 0, 1);
        assertEquals(0.25f / 0.5f * HEIGHT, video, 0.5f);
        assertTrue(video > 0f);
        // A video with no framing keeps the centre cover: nothing to drift into.
        assertEquals(0f, SceneController.stackDriftPx(true, true, null, HEIGHT, 1f, 0, 1), 0f);
        // Drift off sends zero for both.
        assertEquals(0f, SceneController.stackDriftPx(false, false, null, HEIGHT, 2f, 0, 2), 0f);
        assertEquals(0f, SceneController.stackDriftPx(false, true, home, HEIGHT, 1f, 0, 1), 0f);
    }

    @Test
    public void besideShaderPansWithoutManagedStill() {
        // An app-only shader has no still to borrow a reach from: it pans by the standard reach.
        float atHome = SceneController.besideScenePanPx(true, 1000, 0f, 2, 0, 0f, 0, 2);
        float onWorkspaceTwo = SceneController.besideScenePanPx(true, 1000, 0f, 2, 0, 2f, 0, 2);
        assertEquals(0f, atHome, 0f);
        assertTrue("it drifts sideways along the strip", onWorkspaceTwo > 0f);
        assertEquals("the last stop rests at the reach's end",
            Math.round(WallCanvas.STANDARD_REACH_RIGHT * 1000), onWorkspaceTwo, 1f);
        assertEquals(0f, SceneController.besideScenePanPx(true, 0, 0f, 2, 0, 2f, 0, 2), 0f);
    }

    @Test
    public void besidePanRespectsDriftAndMotionSettings() {
        float active = SceneController.besideScenePanPx(true, 1000, 0f, 2, 0, 2f, 0, 2);
        assertTrue("an active pan to begin with", active > 0f);
        // Drift off, reduced motion or landscape all reach the one gate as false: zero pan, also
        // right after an active one.
        assertEquals(0f, SceneController.besideScenePanPx(false, 1000, 0f, 2, 0, 2f, 0, 2), 0f);
        assertEquals(0f, SceneController.besideScenePanPx(false, 1000, 1f, 2, 0, 1f, 0, 2), 0f);
        assertEquals(active, SceneController.besideScenePanPx(true, 1000, 0f, 2, 0, 2f, 0, 2), 0f);
    }
}
