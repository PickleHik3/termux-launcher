package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** When the clock's whole outline shows over the subject on the making screen's preview. */
public class ClockHintTest {
    private static final long T = 10_000L;

    @Test
    public void atRestNothingShowsAndNothingRedraws() {
        assertEquals(0f, ClockHint.strength(T, ClockHint.NEVER, false), 0f);
        assertEquals(-1L, ClockHint.nextDrawInMs(T, ClockHint.NEVER, false));
        long long_after = T + ClockHint.HOLD_MS + ClockHint.FADE_MS;
        assertEquals(0f, ClockHint.strength(long_after, T, false), 0f);
        assertEquals(-1L, ClockHint.nextDrawInMs(long_after, T, false));
    }

    @Test
    public void whileDraggingItShowsAtItsStrengthAndWaitsForTheNextChange() {
        assertEquals(ClockHint.STRENGTH, ClockHint.strength(T, ClockHint.NEVER, true), 0f);
        assertEquals(ClockHint.STRENGTH, ClockHint.strength(T + 60_000L, T, true), 0f);
        assertEquals(-1L, ClockHint.nextDrawInMs(T, T, true));
    }

    @Test
    public void afterAChangeItHoldsThenFadesFrameByFrame() {
        assertEquals(ClockHint.STRENGTH, ClockHint.strength(T, T, false), 0f);
        assertEquals(ClockHint.HOLD_MS, ClockHint.nextDrawInMs(T, T, false));
        assertEquals(ClockHint.STRENGTH, ClockHint.strength(T + ClockHint.HOLD_MS, T, false), 0f);
        long half = T + ClockHint.HOLD_MS + ClockHint.FADE_MS / 2;
        assertEquals(ClockHint.STRENGTH / 2f, ClockHint.strength(half, T, false), 1e-6f);
        assertEquals(0L, ClockHint.nextDrawInMs(half, T, false));
    }

    @Test
    public void aClockThatWentBackwardsStillOnlyHolds() {
        assertEquals(ClockHint.STRENGTH, ClockHint.strength(T - 50L, T, false), 0f);
        assertEquals(ClockHint.HOLD_MS + 50L, ClockHint.nextDrawInMs(T - 50L, T, false));
    }
}
