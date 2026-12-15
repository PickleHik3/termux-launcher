package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SceneFramePolicyTest {

    @Test
    public void parseRateKnowsTheChoiceRates() {
        assertEquals(15, SceneFramePolicy.parseRate("15"));
        assertEquals(30, SceneFramePolicy.parseRate("30"));
        assertEquals(60, SceneFramePolicy.parseRate("60"));
        assertEquals(90, SceneFramePolicy.parseRate("90"));
        assertEquals(0, SceneFramePolicy.parseRate("0"));
        assertEquals(30, SceneFramePolicy.parseRate("45"));
        assertEquals(30, SceneFramePolicy.parseRate(null));
        assertEquals(30, SceneFramePolicy.parseRate(""));
    }

    @Test
    public void glassIsHalfTheSceneRate() {
        assertEquals(7, SceneFramePolicy.parseGlassRate("", 15));
        assertEquals(15, SceneFramePolicy.parseGlassRate("", 30));
        assertEquals(30, SceneFramePolicy.parseGlassRate("", 60));
    }

    @Test
    public void ambientPeriodsForTheChoiceRates() {
        assertEquals(66_666_666L, SceneFramePolicy.ambientPeriodNs(15));
        assertEquals(33_333_333L, SceneFramePolicy.ambientPeriodNs(30));
        assertEquals(16_666_666L, SceneFramePolicy.ambientPeriodNs(60));
    }

    @Test
    public void batterySaverHoldsTheStill() {
        assertTrue(SceneFramePolicy.holdAtStill(true, 0));
        assertTrue(SceneFramePolicy.holdAtStill(true, 3));
    }

    @Test
    public void severeHeatOrWorseHoldsTheStill() {
        assertFalse(SceneFramePolicy.holdAtStill(false, 0));   // none
        assertFalse(SceneFramePolicy.holdAtStill(false, 1));   // light
        assertFalse(SceneFramePolicy.holdAtStill(false, 2));   // moderate
        assertTrue(SceneFramePolicy.holdAtStill(false, 3));    // severe
        assertTrue(SceneFramePolicy.holdAtStill(false, 4));    // critical
        assertTrue(SceneFramePolicy.holdAtStill(false, 6));    // shutdown
    }

    @Test
    public void atStillAnEventFrameAlsoRedrawsTheGlass() {
        long still = SceneFramePolicy.ambientPeriodNs(SceneFramePolicy.defaultGlassRate(0));
        assertEquals(Long.MAX_VALUE, still);
        assertTrue(SceneFramePolicy.glassDue(true, true, still, 0L, 1_000_000_000L));
        assertFalse(SceneFramePolicy.glassDue(true, false, still, 0L, 1_000_000_000L));
    }

    @Test
    public void whileAnimatedTheGlassKeepsItsOwnPeriodEvenOnAnEventFrame() {
        long period = SceneFramePolicy.ambientPeriodNs(15);
        assertFalse(SceneFramePolicy.glassDue(false, true, period, 1_000_000_000L, 1_010_000_000L));
        assertTrue(SceneFramePolicy.glassDue(false, false, period, 0L, 1_000_000_000L));
        assertFalse(SceneFramePolicy.glassDue(false, true, Long.MAX_VALUE, 0L, 1_000_000_000L));
    }

    /**
     * The layer's loop on a display's vsync grid: a callback runs on a vsync, draws when the
     * period is up, then sleeps {@link SceneFramePolicy#nextCallbackDelayMs} from the clock after
     * the draw and wakes on the first vsync after that. Returns the vsyncs between draws.
     */
    private static int vsyncsBetweenDraws(int rateHz, long vsyncNs, long drawNs) {
        return vsyncsBetweenDraws(rateHz, vsyncNs, drawNs, false);
    }

    /** {@code fromFrameTime}: the sleep is counted from the frame's own time, as it once was. */
    private static int vsyncsBetweenDraws(int rateHz, long vsyncNs, long drawNs, boolean fromFrameTime) {
        long period = SceneFramePolicy.ambientPeriodNs(rateHz);
        long frame = 0L;
        long lastDraw = 0L;
        int vsyncs = 0;
        for (int guard = 0; guard < 1000; guard++) {
            long posted = frame + (frame == lastDraw ? drawNs : 0L);
            long wake = posted + SceneFramePolicy.nextCallbackDelayMs(false, period, lastDraw,
                fromFrameTime ? frame : posted) * 1_000_000L;
            // The first vsync after the wake-up, at least one after this callback's own.
            long next = Math.max(frame + vsyncNs, (wake / vsyncNs + 1) * vsyncNs);
            vsyncs += (int) ((next - frame) / vsyncNs);
            frame = next;
            if (SceneFramePolicy.shouldDraw(false, period, lastDraw, frame)) return vsyncs;
        }
        throw new AssertionError("never drew again");
    }

    @Test
    public void aDrawThatTakesTimeStillLandsOnTheDueVsync() {
        long hz90 = 1_000_000_000L / 90, hz120 = 1_000_000_000L / 120, hz60 = 1_000_000_000L / 60;
        for (long drawMs = 0; drawMs <= 20; drawMs++) {
            long draw = drawMs * 1_000_000L;
            assertEquals("30 a second at 90 Hz, draw " + drawMs + " ms", 3, vsyncsBetweenDraws(30, hz90, draw));
            assertEquals("30 a second at 120 Hz, draw " + drawMs + " ms", 4, vsyncsBetweenDraws(30, hz120, draw));
            assertEquals("30 a second at 60 Hz, draw " + drawMs + " ms", 2, vsyncsBetweenDraws(30, hz60, draw));
            assertEquals("15 a second at 90 Hz, draw " + drawMs + " ms", 6, vsyncsBetweenDraws(15, hz90, draw));
        }
    }

    @Test
    public void aSleepCountedFromTheFrameTimeSlipsAVsync() {
        // Why the clock is read after the draw: a 5 ms draw at 90 Hz made 30 a second 22.5.
        assertEquals(4, vsyncsBetweenDraws(30, 1_000_000_000L / 90, 5_000_000L, true));
    }

    @Test
    public void typingHoldsAShaderButAVideoPlaysOn() {
        assertTrue(SceneFramePolicy.typingHoldsMotion(true, false));
        assertFalse("a video wallpaper keeps playing while keys are typed",
            SceneFramePolicy.typingHoldsMotion(true, true));
        assertFalse(SceneFramePolicy.typingHoldsMotion(false, false));
        assertFalse(SceneFramePolicy.typingHoldsMotion(false, true));
    }
}
