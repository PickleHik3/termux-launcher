package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SliderPaceTest {

    private static final int OPACITY = 1;
    private static final int HEIGHT = 2;

    private static void fast(SliderPace pace, int key, int n) {
        for (int i = 0; i < n; i++) pace.sample(key, SliderPace.FAST_MS);
    }

    @Test public void aNormalPhoneStartsLiveAndAWeakOneSettled() {
        SliderPace normal = new SliderPace(false);
        normal.begin(OPACITY);
        assertFalse(normal.settledNow(OPACITY));
        SliderPace weak = new SliderPace(true);
        weak.begin(OPACITY);
        assertTrue(weak.settledNow(OPACITY));
        assertTrue(weak.verdictSettled(HEIGHT));
    }

    @Test public void slowAppliesFallToSettledInsideTheDragAndItStaysThereForTheDrag() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        assertFalse("one slow frame can be a GC", pace.settledNow(OPACITY));
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        assertTrue("two are the phone", pace.settledNow(OPACITY));
        fast(pace, OPACITY, 3 * SliderPace.FAST_RUN);
        assertTrue("fast samples of the drag that fell do not bring it back in that drag",
            pace.settledNow(OPACITY));
        pace.begin(OPACITY);
        assertTrue("nor at the next start: they were not counted", pace.settledNow(OPACITY));
    }

    @Test public void oneStallFallsAtOnce() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.STALL_MS);
        assertTrue(pace.settledNow(OPACITY));
    }

    @Test public void settledReturnsToLiveOnlyAtALaterDragAfterAFullRunOfFastSamples() {
        SliderPace pace = new SliderPace(true);
        pace.begin(OPACITY);
        fast(pace, OPACITY, SliderPace.FAST_RUN - 1);
        pace.begin(OPACITY);
        assertTrue("one short of the run is not enough", pace.settledNow(OPACITY));
        pace.sample(OPACITY, SliderPace.FAST_MS);
        assertTrue("the run completes inside a drag: that drag stays settled", pace.settledNow(OPACITY));
        assertFalse(pace.verdictSettled(OPACITY));
        pace.begin(OPACITY);
        assertFalse("the next drag is live", pace.settledNow(OPACITY));
    }

    @Test public void aPhoneAlternatingAroundTheLineDoesNotFlap() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        pace.sample(OPACITY, SliderPace.FAST_MS);
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        assertTrue("two slow in four fell", pace.settledNow(OPACITY));
        // Settled now: fast, slow, fast, slow ... never FAST_RUN in a row.
        for (int drag = 0; drag < 10; drag++) {
            pace.begin(OPACITY);
            assertTrue(pace.settledNow(OPACITY));
            for (int i = 0; i < 4; i++) {
                fast(pace, OPACITY, SliderPace.FAST_RUN - 1);
                pace.sample(OPACITY, SliderPace.FAST_MS + 1);
            }
        }
        assertTrue(pace.verdictSettled(OPACITY));
    }

    @Test public void aSampleBetweenTheBarsBreaksTheRunButIsNotSlow() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.FAST_MS + 1);
        pace.sample(OPACITY, SliderPace.SLOW_MS);
        pace.sample(OPACITY, SliderPace.FAST_MS + 1);
        assertFalse("middling frames never fall a live setting", pace.settledNow(OPACITY));
    }

    @Test public void oneSettingsCostsDoNotCondemnAnother() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        assertFalse(pace.settledNow(OPACITY));
        assertTrue(pace.verdictSettled(HEIGHT));
    }

    @Test public void stateIsBoundedAndTheOldestSettingIsForgottenBackToTheSeed() {
        SliderPace pace = new SliderPace(false);
        pace.begin(0);
        pace.sample(0, SliderPace.STALL_MS);
        assertTrue(pace.verdictSettled(0));
        for (int key = 1; key <= SliderPace.MAX_KEYS; key++) pace.begin(key);
        assertFalse("key 0 was evicted and reads as a fresh setting", pace.verdictSettled(0));
        pace.sample(12345, SliderPace.STALL_MS);
        assertFalse("a sample for a setting that never began is dropped", pace.verdictSettled(12345));
    }

    @Test public void theDebugCountsFollowTheDrag() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.sample(OPACITY, 10);
        pace.sample(OPACITY, 30);
        assertEquals(2, pace.dragSamples(OPACITY));
        assertEquals(30, pace.dragWorst(OPACITY));
        pace.begin(OPACITY);
        assertEquals(0, pace.dragSamples(OPACITY));
    }
}
