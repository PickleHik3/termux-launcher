package com.termux.app.chrome.scene;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Build;

import org.junit.Test;

/** When a moving wallpaper plays ({@link SceneController#plays}). */
public class SceneControllerPlaysTest {

    @Test
    public void playsOnlyWithLiveBlurOn() {
        assertTrue(SceneController.plays(true, Build.VERSION_CODES.TIRAMISU, true));
        // Live blur off: the glass would stand on one shared frame blurred for whoever asked last.
        assertFalse(SceneController.plays(true, Build.VERSION_CODES.TIRAMISU, false));
    }

    @Test
    public void needsTheLiveGlassApiAndShaderSupport() {
        // Live blur comes with Android 13; below it the switch is hidden and glass is never live.
        assertFalse(SceneController.plays(true, Build.VERSION_CODES.S_V2, true));
        assertFalse(SceneController.plays(false, Build.VERSION_CODES.TIRAMISU, true));
    }
}
