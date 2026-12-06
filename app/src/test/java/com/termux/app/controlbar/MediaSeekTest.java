package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Media tab's seek bar: where playback stands, and the time under a point of the track. */
public class MediaSeekTest {

    @Test public void playingCountsForwardFromTheLastReportAndStopsAtTheEnd() {
        assertEquals(15_000L, MediaSeek.positionAt(10_000L, true, 1_000L, 1f, 60_000L, 6_000L));
        assertEquals(60_000L, MediaSeek.positionAt(59_000L, true, 1_000L, 1f, 60_000L, 9_000L));
        assertEquals(10_000L, MediaSeek.positionAt(10_000L, true, 1_000L, 0f, 60_000L, 6_000L));
        // An unknown report time, or a stream with no length, still holds or counts as it can.
        assertEquals(10_000L, MediaSeek.positionAt(10_000L, true, 0L, 1f, 60_000L, 6_000L));
        assertEquals(15_000L, MediaSeek.positionAt(10_000L, true, 1_000L, 1f, 0L, 6_000L));
    }

    @Test public void positionAtUsesReportedSpeedAndKeepsUnknownPositionUnknown() {
        // Twice as fast counts twice as far; half speed half as far.
        assertEquals(20_000L, MediaSeek.positionAt(10_000L, true, 1_000L, 2f, 60_000L, 6_000L));
        assertEquals(12_500L, MediaSeek.positionAt(10_000L, true, 1_000L, 0.5f, 60_000L, 6_000L));
        // Buffering reports speed 0: it holds.
        assertEquals(10_000L, MediaSeek.positionAt(10_000L, true, 1_000L, 0f, 60_000L, 600_000L));
        // No reported position stays unknown, playing or not, and never counts up from 0.
        assertEquals(MediaSeek.UNKNOWN, MediaSeek.positionAt(0L, false, 1_000L, 1f, 60_000L, 6_000L));
        assertEquals(MediaSeek.UNKNOWN, MediaSeek.positionAt(0L, false, 1_000L, 0f, 60_000L, 6_000L));
    }

    @Test public void onlyTheDrawnTrackTakesATouch() {
        assertTrue(MediaSeek.onTrack(100f, 14f, 50f, 350f, 14f, 8f, 14f));
        assertTrue(MediaSeek.onTrack(44f, 20f, 50f, 350f, 14f, 8f, 14f));
        assertFalse(MediaSeek.onTrack(20f, 14f, 50f, 350f, 14f, 8f, 14f));
        assertFalse(MediaSeek.onTrack(100f, 40f, 50f, 350f, 14f, 8f, 14f));
        assertFalse(MediaSeek.onTrack(50f, 14f, 50f, 50f, 14f, 8f, 14f));
        assertFalse(MediaSeek.onTrack(50f, 14f, 60f, 50f, 14f, 8f, 14f));
    }

    @Test public void aPointOnTheTrackIsATimeAndBack() {
        assertEquals(0.25f, MediaSeek.fractionAt(50f, 25f, 125f), 1e-6f);
        assertEquals(0f, MediaSeek.fractionAt(0f, 25f, 125f), 0f);
        assertEquals(1f, MediaSeek.fractionAt(300f, 25f, 125f), 0f);
        assertEquals(0f, MediaSeek.fractionAt(50f, 25f, 25f), 0f);
        assertEquals(45_000L, MediaSeek.timeAt(0.25f, 180_000L));
        assertEquals(0.25f, MediaSeek.fractionOf(45_000L, 180_000L), 1e-6f);
        assertEquals(180_000L, MediaSeek.timeAt(2f, 180_000L));
        assertEquals(0L, MediaSeek.timeAt(0.5f, 0L));
        assertEquals(0f, MediaSeek.fractionOf(5_000L, 0L), 0f);
    }

    @Test public void timesReadAsClocksAndAddUpToTheLength() {
        assertEquals("0:00", MediaSeek.clock(0L));
        assertEquals("3:07", MediaSeek.clock(187_400L));
        assertEquals("1:02:07", MediaSeek.clock(3_727_000L));
        assertEquals("-2:53", MediaSeek.remaining(187_400L, 360_000L));
        assertEquals("-0:00", MediaSeek.remaining(400_000L, 360_000L));
        // 3:07 elapsed and 2:53 left make the 6:00 track.
        assertEquals("-6:00", MediaSeek.remaining(0L, 360_000L));
    }
}
