package com.termux.app.chrome.scene;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Build;

import org.junit.Test;

/** When a moving wallpaper plays ({@link SceneController#plays}). */
public class SceneControllerPlaysTest {

    @Test
    public void playsOnlyWithLiveBlurOn() {
        assertTrue(SceneController.plays(true, Build.VERSION_CODES.S, true));
        // Live blur off: the glass would stand on one shared frame blurred for whoever asked last.
        assertFalse(SceneController.plays(true, Build.VERSION_CODES.S, false));
    }

    @Test
    public void needsTheLiveGlassApiAndShaderSupport() {
        assertFalse(SceneController.plays(true, Build.VERSION_CODES.R, true));
        assertFalse(SceneController.plays(false, Build.VERSION_CODES.S, true));
    }
}
