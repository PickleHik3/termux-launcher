package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VideoPacerTest {

    private static final long MS = 1_000_000L;

    @Test
    public void theFirstFrameIsDueNowAndTheRestFollowTheirTimes() {
        VideoPacer p = new VideoPacer();
        assertEquals(1000 * MS, p.dueNs(0L, 1000 * MS));
        assertEquals(1000 * MS + 33_333_000L, p.dueNs(33_333L, 1005 * MS));
        assertEquals(1000 * MS + 66_666_000L, p.dueNs(66_666L, 1040 * MS));
    }

    @Test
    public void aFrameIsDrawnOnTheVsyncItFallsDueWithinTheSlack() {
        assertTrue(VideoPacer.dueBy(100 * MS, 100 * MS));
        assertTrue(VideoPacer.dueBy(100 * MS, 97 * MS));
        assertFalse(VideoPacer.dueBy(100 * MS, 95 * MS));
    }

    /** Vsyncs between the frames of a clip shown on a display: the clock, not the last draw, sets each one. */
    private static int[] cadence(long frameUs, long vsyncNs, int frames) {
        VideoPacer p = new VideoPacer();
        int[] out = new int[frames - 1];
        long vsync = 0L;
        long lastShown = 0L;
        p.dueNs(0L, 0L);
        for (int i = 1; i < frames; i++) {
            long pts = i * frameUs;
            long due = p.dueNs(pts, vsync);
            while (!VideoPacer.dueBy(due, vsync)) vsync += vsyncNs;
            out[i - 1] = (int) ((vsync - lastShown) / vsyncNs);
            lastShown = vsync;
        }
        return out;
    }

    @Test
    public void thirtyFramesASecondTakeThreeVsyncsEachAtNinetyHertz() {
        for (int n : cadence(33_333L, 1_000_000_000L / 90, 60)) assertEquals(3, n);
    }

    @Test
    public void twentyFourFramesASecondKeepTheirSpeedAtNinetyHertz() {
        // 3.75 vsyncs a frame: the cadence mixes 4s and 3s and never drifts to 4 throughout.
        int total = 0;
        int[] c = cadence(41_667L, 1_000_000_000L / 90, 97);
        for (int n : c) {
            assertTrue(n == 3 || n == 4);
            total += n;
        }
        assertEquals(360, total, 1);
    }

    @Test
    public void sixtyFramesASecondAverageOneAndAHalfVsyncsAtNinetyHertz() {
        int total = 0;
        for (int n : cadence(16_667L, 1_000_000_000L / 90, 61)) total += n;
        assertEquals(90, total, 1);
    }

    @Test
    public void aStallStartsTheClockAgainInsteadOfRushingFrames() {
        VideoPacer p = new VideoPacer();
        p.dueNs(0L, 0L);
        // Half a second passed with nothing shown: the next frame is due now, the one after a frame later.
        assertEquals(500 * MS, p.dueNs(33_333L, 500 * MS));
        assertEquals(500 * MS + 33_333_000L, p.dueNs(66_666L, 501 * MS));
    }

    @Test
    public void aLateFrameWithinTheStallKeepsTheClock() {
        VideoPacer p = new VideoPacer();
        p.dueNs(0L, 0L);
        assertEquals(33_333_000L, p.dueNs(33_333L, 100 * MS));
    }

    @Test
    public void afterAPauseTheNextFrameIsDueAtOnce() {
        VideoPacer p = new VideoPacer();
        p.dueNs(0L, 0L);
        p.pause();
        assertEquals(60_000 * MS, p.dueNs(33_333L, 60_000 * MS));
    }

    @Test
    public void aRateCapDropsFramesByTheVideosOwnTime() {
        VideoPacer p = new VideoPacer();
        p.setMaxRateHz(30);
        // A 60 fps file at 30: every other frame, counted from the last one kept, not shown.
        assertTrue(p.accept(0L));
        assertFalse(p.accept(16_667L));
        assertTrue(p.accept(33_333L));
        assertFalse(p.accept(50_000L));
        assertTrue(p.accept(66_667L));
        assertTrue("a 24 fps file at 30 keeps every frame", p.accept(66_667L + 41_667L));
        VideoPacer all = new VideoPacer();
        assertTrue(all.accept(0L));
        assertTrue(all.accept(16_667L));
    }

    @Test
    public void aThirtyPointThreeFpsFileIsNotThinnedByACapOfThirty() {
        VideoPacer p = new VideoPacer();
        p.setMaxRateHz(30);
        assertTrue(p.accept(0L));
        assertTrue(p.accept(33_003L));
    }

    @Test
    public void framesReplayedAfterARestartAreNotKeptAgain() {
        VideoPacer p = new VideoPacer();
        assertTrue(p.accept(500_000L));
        assertFalse(p.accept(400_000L));
        assertFalse(p.accept(500_000L));
        assertTrue(p.accept(533_333L));
    }

    @Test
    public void theDelayToAFrameStopsShortByTheSlackAndRoundsUp() {
        assertEquals(0L, VideoPacer.delayMs(100 * MS, 100 * MS));
        assertEquals(0L, VideoPacer.delayMs(100 * MS, 96 * MS));
        assertEquals(26L, VideoPacer.delayMs(100 * MS, 70 * MS));
        assertEquals(27L, VideoPacer.delayMs(100 * MS + 1, 70 * MS));
    }

    @Test
    public void aLoopFollowsTheLastFrameByOneFrame() {
        VideoPacer.Loop loop = new VideoPacer.Loop(30f);
        assertEquals(0L, loop.pts(0L));
        assertEquals(33_333L, loop.pts(33_333L));
        assertEquals(66_666L, loop.pts(66_666L));
        assertTrue(loop.wrap());
        assertEquals(99_999L, loop.pts(0L));
        assertEquals(133_332L, loop.pts(33_333L));
    }

    @Test
    public void aLoopWithNoFrameRateAveragesItsFrames() {
        VideoPacer.Loop loop = new VideoPacer.Loop(0f);
        loop.pts(0L);
        loop.pts(40_000L);
        loop.pts(80_000L);
        assertTrue(loop.wrap());
        assertEquals(120_000L, loop.pts(0L));
    }

    @Test
    public void aFileThatDoesNotStartAtZeroStillStartsItsLineAtZero() {
        VideoPacer.Loop loop = new VideoPacer.Loop(25f);
        assertEquals(0L, loop.pts(80_000L));
        assertEquals(40_000L, loop.pts(120_000L));
        assertTrue(loop.wrap());
        assertEquals(80_000L, loop.pts(80_000L));
    }

    @Test
    public void samplesOutOfOrderDoNotShortenThePass() {
        // B-frames: the decode order is not the presentation order.
        VideoPacer.Loop loop = new VideoPacer.Loop(30f);
        loop.pts(0L);
        loop.pts(100_000L);
        loop.pts(33_333L);
        loop.pts(66_666L);
        assertTrue(loop.wrap());
        assertEquals(133_333L, loop.pts(0L));
    }

    @Test
    public void aSinglePictureHasNothingToLoop() {
        VideoPacer.Loop loop = new VideoPacer.Loop(30f);
        loop.pts(0L);
        assertFalse(loop.wrap());
    }

    @Test
    public void aLateFrameIsLookedForEveryVsyncAStalledVideoNowAndThen() {
        assertEquals(0L, VideoPacer.idleDelayMs(0L));
        assertEquals(0L, VideoPacer.idleDelayMs(VideoPacer.STALL_NS - 1));
        assertEquals(VideoPacer.IDLE_LOOK_MS, VideoPacer.idleDelayMs(VideoPacer.STALL_NS));
    }

    /** Plays {@code frames} frames {@code framePeriodUs} apart on a display of {@code vsyncNs}, with jitter; returns the gaps in vsyncs. */
    private static int[] gaps(long framePeriodUs, long vsyncNs, int frames) {
        VideoPacer pacer = new VideoPacer();
        java.util.Random jitter = new java.util.Random(7);
        int[] gaps = new int[frames - 1];
        int shown = 0;
        long lastVsync = 0;
        for (long n = 0; shown < frames; n++) {
            long frameTime = 1_000_000_000L + n * vsyncNs + jitter.nextInt(400_000) - 200_000;
            long pts = shown * framePeriodUs;
            long due = pacer.dueNs(pts, frameTime);
            if (!VideoPacer.dueBy(due, frameTime)) continue;
            pacer.shown(pts, frameTime);
            if (shown > 0) gaps[shown - 1] = (int) (n - lastVsync);
            lastVsync = n;
            shown++;
        }
        return gaps;
    }

    @Test
    public void thirtyASecondKeepsStepWithADisplayThatIsNotQuiteNinety() {
        // Pong's panel runs at 89 Hz: three of its frames are 33.7 ms, a video frame 33.3 ms.
        for (int gap : gaps(33_333L, 11_236_000L, 600)) assertEquals(3, gap);
    }

    @Test
    public void twentyFourASecondKeepsItsOwnTimeOnNinety() {
        int[] gaps = gaps(41_667L, 11_111_000L, 480);
        long vsyncs = 0;
        for (int gap : gaps) {
            assertTrue(gap == 3 || gap == 4);
            vsyncs += gap;
        }
        // 479 frame times of 41.667 ms are 1796 vsyncs of 11.111 ms.
        assertEquals(1796.0, vsyncs, 4.0);
    }


    @Test
    public void aFrameShownBetweenEmptyLooksRestartsTheStall() {
        // A video keeping pace: each time the layer looks after a frame, the next is not sent yet.
        VideoPacer pacer = new VideoPacer();
        long now = 1_000 * MS;
        for (int frame = 0; frame < 20; frame++) {
            assertEquals("frame " + frame, 0L, pacer.sleepMs(Long.MAX_VALUE, now));
            now += 33 * MS;
            pacer.shown(frame * 33_333L, now);
        }
        // Without the frames shown, the same looks would long since read as a stall.
        VideoPacer still = new VideoPacer();
        assertEquals(0L, still.sleepMs(Long.MAX_VALUE, 1_000 * MS));
        assertEquals(VideoPacer.IDLE_LOOK_MS, still.sleepMs(Long.MAX_VALUE, 1_000 * MS + VideoPacer.STALL_NS));
    }

    @Test
    public void aPauseForgetsTheStall() {
        VideoPacer pacer = new VideoPacer();
        long now = 1_000 * MS;
        assertEquals(0L, pacer.sleepMs(Long.MAX_VALUE, now));
        assertEquals(VideoPacer.IDLE_LOOK_MS, pacer.sleepMs(Long.MAX_VALUE, now + VideoPacer.STALL_NS));
        pacer.pause();
        assertEquals(0L, pacer.sleepMs(Long.MAX_VALUE, now + 2 * VideoPacer.STALL_NS));
    }

    @Test
    public void aFrameComingIsWaitedForByItsTime() {
        VideoPacer pacer = new VideoPacer();
        long now = 1_000 * MS;
        assertEquals(VideoPacer.delayMs(now + 20 * MS, now), pacer.sleepMs(now + 20 * MS, now));
        // And a frame coming ends any wait that had begun.
        assertEquals(0L, pacer.sleepMs(Long.MAX_VALUE, now));
        pacer.sleepMs(now + VideoPacer.STALL_NS + 5 * MS, now + VideoPacer.STALL_NS);
        assertEquals(0L, pacer.sleepMs(Long.MAX_VALUE, now + VideoPacer.STALL_NS + MS));
    }
}
