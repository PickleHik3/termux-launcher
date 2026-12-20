package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When a shader wallpaper's clock runs: rest, wake, the eases, and Keep moving (ADR 0066). */
public class SceneWakeTest {

    private static final long EASED_IN = SceneWake.EASE_IN_MS;
    private static final long EASE_STARTS = SceneWake.AWAKE_MS;
    private static final long RESTS = SceneWake.AWAKE_MS + SceneWake.EASE_OUT_MS;

    @Test
    public void restsUntilTheFirstWake() {
        SceneWake wake = new SceneWake();
        assertEquals(0f, wake.clockRate(5_000L), 0f);
        assertFalse(wake.needsFrames(5_000L));
    }

    @Test
    public void aWakeEasesInRunsThenEasesToAStop() {
        SceneWake wake = new SceneWake();
        wake.wake(10_000L);
        assertTrue(wake.needsFrames(10_000L));
        assertEquals(0f, wake.clockRate(10_000L), 1e-6);
        float midIn = wake.clockRate(10_000L + EASED_IN / 2);
        assertTrue(midIn > 0f && midIn < 1f);
        assertEquals(1f, wake.clockRate(10_000L + EASED_IN), 0f);
        assertEquals(1f, wake.clockRate(10_000L + EASE_STARTS - 1), 0f);
        float midOut = wake.clockRate(10_000L + EASE_STARTS + SceneWake.EASE_OUT_MS / 2);
        assertEquals(0.5f, midOut, 1e-6);
        assertTrue(wake.needsFrames(10_000L + RESTS - 1));
        assertEquals(0f, wake.clockRate(10_000L + RESTS), 0f);
        assertFalse(wake.needsFrames(10_000L + RESTS));
    }

    @Test
    public void aWakeWhileAwakeExtendsWithoutRestartingTheEaseIn() {
        SceneWake wake = new SceneWake();
        wake.wake(0L);
        wake.wake(3_000L);
        assertEquals(1f, wake.clockRate(3_000L), 0f);
        assertEquals(1f, wake.clockRate(3_000L + EASE_STARTS - 1), 0f);
        assertTrue(wake.needsFrames(3_000L + RESTS - 1));
        assertFalse(wake.needsFrames(3_000L + RESTS));
    }

    @Test
    public void aWakeDuringTheEaseOutPicksUpFromTheCurrentRate() {
        SceneWake wake = new SceneWake();
        wake.wake(0L);
        long mid = EASE_STARTS + SceneWake.EASE_OUT_MS / 2;
        float before = wake.clockRate(mid);
        wake.wake(mid);
        assertEquals(before, wake.clockRate(mid), 1e-6);
        assertTrue(wake.clockRate(mid + EASED_IN / 2) > before);
        assertEquals(1f, wake.clockRate(mid + EASED_IN), 0f);
    }

    @Test
    public void keepMovingRunsAtFullRateWithoutAWake() {
        SceneWake wake = new SceneWake();
        wake.setKeepMoving(true);
        assertEquals(1f, wake.clockRate(0L), 0f);
        assertTrue(wake.needsFrames(999_999L));
        wake.setKeepMoving(false);
        assertFalse(wake.needsFrames(999_999L));
    }

    @Test
    public void aWakeFromThePastIsIgnored() {
        SceneWake wake = new SceneWake();
        wake.wake(10_000L);
        wake.wake(2_000L);
        assertTrue(wake.needsFrames(10_000L + RESTS - 1));
        assertFalse(wake.needsFrames(10_000L + RESTS));
    }
}
