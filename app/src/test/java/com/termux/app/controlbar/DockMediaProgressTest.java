package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.Test;

/** The progress line counts on from the last report while playing, and is redrawn only when it moves a pixel. */
public class DockMediaProgressTest {

    private static TopPaneMediaState state(boolean playing, long position, long duration, long at) {
        return new TopPaneMediaState("pkg", "t", "a", "l", null, position, duration, playing, at, 1, "id", true);
    }

    @Test public void playingCountsOnFromTheLastReport() {
        TopPaneMediaState s = state(true, 60_000L, 240_000L, 1_000L);
        assertEquals(0.25f, DockMediaProgress.fraction(s, 1_000L), 0.001f);
        assertEquals(0.5f, DockMediaProgress.fraction(s, 61_000L), 0.001f);
        assertEquals("never past the end", 1f, DockMediaProgress.fraction(s, 10_000_000L), 0.001f);
    }

    @Test public void pausedStandsStill() {
        TopPaneMediaState s = state(false, 60_000L, 240_000L, 1_000L);
        assertEquals(0.25f, DockMediaProgress.fraction(s, 100_000L), 0.001f);
        assertEquals(-1L, DockMediaProgress.nextTickMs(s, 200f, 1_000L));
    }

    @Test public void anUnknownLengthShowsNothing() {
        assertEquals(0f, DockMediaProgress.fraction(state(true, 5_000L, 0L, 1L), 9_000L), 0f);
        assertEquals(-1L, DockMediaProgress.nextTickMs(state(true, 5_000L, 0L, 1L), 200f, 1L));
    }

    @Test public void theLineIsRedrawnWhenItMovesAPixel() {
        // 240 s over 200 px: a pixel every 1.2 s.
        assertEquals(1_200L, DockMediaProgress.nextTickMs(state(true, 0L, 240_000L, 1L), 200f, 1L));
        assertEquals("a short track over a long line is held to the least", DockMediaProgress.LEAST_TICK_MS,
            DockMediaProgress.nextTickMs(state(true, 0L, 10_000L, 1L), 400f, 1L));
        assertEquals("an hour over a short line is held to the most", DockMediaProgress.MOST_TICK_MS,
            DockMediaProgress.nextTickMs(state(true, 0L, 3_600_000L, 1L), 100f, 1L));
    }

    @Test public void aLineThatCannotMoveIsNotRedrawn() {
        assertEquals("no report time", -1L, DockMediaProgress.nextTickMs(state(true, 0L, 240_000L, 0L), 200f, 50_000L));
        assertEquals("past the end", -1L, DockMediaProgress.nextTickMs(state(true, 230_000L, 240_000L, 1L), 200f, 60_000L));
    }
}
