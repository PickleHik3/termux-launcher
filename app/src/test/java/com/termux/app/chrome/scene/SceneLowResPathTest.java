package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.scene.SceneLowRes.FenceWait;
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

    @Test
    public void byDefaultGlassSamplesTheRenderedBufferItself() {
        // No CPU copy: the reader is made GPU-sampleable and each frame is wrapped as it lands.
        assertEquals("hw", SceneLowRes.DEFAULT_COPY);
        assertFalse(SceneLowRes.cpuReader(SceneLowRes.DEFAULT_COPY));
        assertEquals(Path.WRAPPED, SceneLowRes.path(false, true, SceneLowRes.DEFAULT_COPY));
        assertTrue(SceneLowRes.cpuReader("soft"));
    }

    @Test
    public void aWrappedFrameReachesGlassOnlyOnceTheGpuHasFinishedIt() {
        // Glass draws the buffer with no fence of its own: a frame still being written would show
        // torn or stale on GPUs that do not order the two.
        assertTrue(SceneLowRes.publishesAfter(FenceWait.SIGNALLED));
        assertFalse(SceneLowRes.publishesAfter(FenceWait.TIMED_OUT));
        // Nothing to wait on, or a fence that cannot be read: publish as before rather than freeze.
        assertTrue(SceneLowRes.publishesAfter(FenceWait.NO_FENCE));
        assertTrue(SceneLowRes.publishesAfter(FenceWait.UNREADABLE));
    }
}
