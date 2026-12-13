package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;

import com.termux.app.chrome.scene.SceneLowRes.Path;

import org.junit.Test;

/** How a glass frame leaves the scene's low-res pass ({@link SceneLowRes#path}). */
public class SceneLowResPathTest {

    @Test
    public void aCpuReadableReaderNeverWrapsWhateverThePropertySaysLater() {
        // The pass was made under "soft"; debug.tl.scene_glass_copy flipped to copy or hw after:
        // wrapping its buffer threw on the scene thread and took the launcher down.
        assertEquals(Path.POOLED, SceneLowRes.path(true, false, "copy"));
        assertEquals(Path.POOLED, SceneLowRes.path(true, false, "hw"));
        assertEquals(Path.POOLED, SceneLowRes.path(true, false, "soft"));
    }

    @Test
    public void aCpuReadableReaderWhosePlaneFailedHasNoPathLeft() {
        assertEquals(Path.NONE, SceneLowRes.path(false, false, "soft"));
    }

    @Test
    public void aSampleableReaderWrapsUnlessSoftCanReadIt() {
        assertEquals(Path.WRAPPED, SceneLowRes.path(false, true, "copy"));
        assertEquals(Path.WRAPPED, SceneLowRes.path(false, true, "soft"));
        assertEquals(Path.WRAPPED, SceneLowRes.path(true, true, "hw"));
        assertEquals(Path.POOLED, SceneLowRes.path(true, true, "soft"));
    }
}
