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

    @Test public void oneSettingsCostsDoNotCondemnAnotherThatHasItsOwnSamples() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        fast(pace, OPACITY, 2);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        assertFalse(pace.settledNow(OPACITY));
        assertTrue(pace.verdictSettled(HEIGHT));
    }

    @Test public void stateIsBoundedAndASampleForASettingThatNeverBeganIsDropped() {
        SliderPace pace = new SliderPace(false);
        pace.sample(12345, SliderPace.STALL_MS);
        assertFalse("a sample for a setting that never began is dropped", pace.verdictSettled(12345));
    }

    @Test public void aStallInALiveDragPresumesTheRestSettled() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        assertTrue("never seen", pace.verdictSettled(OPACITY));
        assertTrue(pace.settledNow(OPACITY));
        pace.begin(OPACITY);
        assertTrue("its first drag does not pay again", pace.settledNow(OPACITY));
    }

    @Test public void aFallOnSlowSamplesAloneDoesNotPresumeAnotherSettled() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.SLOW_MS + 1);
        pace.sample(HEIGHT, SliderPace.SLOW_MS + 1);
        assertTrue("Height itself fell", pace.verdictSettled(HEIGHT));
        pace.begin(OPACITY);
        assertFalse("a fast phone's resize slider says nothing of the rest", pace.settledNow(OPACITY));
    }

    @Test public void aStallWhileSettledDoesNotSetTheFlag() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.SLOW_MS + 1);
        pace.sample(HEIGHT, SliderPace.SLOW_MS + 1);
        pace.begin(HEIGHT);
        assertTrue(pace.settledNow(HEIGHT));
        pace.sample(HEIGHT, SliderPace.STALL_MS + 30);
        pace.begin(OPACITY);
        assertFalse("a settled apply's stall is not a live drag's", pace.settledNow(OPACITY));
    }

    @Test public void aPresumedSettledSettingGoesLiveOnItsFirstSampleUnderSlow() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        assertTrue("presumed settled for this drag", pace.settledNow(OPACITY));
        pace.sample(OPACITY, SliderPace.SLOW_MS - 1);
        assertTrue("the drag it began in stays settled", pace.settledNow(OPACITY));
        assertFalse(pace.verdictSettled(OPACITY));
        pace.begin(OPACITY);
        assertFalse("the next drag is live", pace.settledNow(OPACITY));
    }

    @Test public void aPresumedSettledSettingThatReadsSlowKeepsItsOwnSettledVerdict() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        pace.begin(OPACITY);
        assertTrue("its own verdict now", pace.settledNow(OPACITY));
        fast(pace, OPACITY, SliderPace.FAST_RUN - 1);
        pace.begin(OPACITY);
        assertTrue("and the fast run applies", pace.settledNow(OPACITY));
        pace.sample(OPACITY, SliderPace.FAST_MS);
        pace.begin(OPACITY);
        assertFalse(pace.settledNow(OPACITY));
    }

    @Test public void aWeakSeededPhoneStillStartsSettledAndNeedsTheFastRun() {
        SliderPace pace = new SliderPace(true);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.FAST_MS);
        pace.begin(OPACITY);
        assertTrue("one fast sample is not the presumption's release: the seed holds", pace.settledNow(OPACITY));
        fast(pace, OPACITY, SliderPace.FAST_RUN - 1);
        pace.begin(OPACITY);
        assertFalse("the run of fast samples frees it", pace.settledNow(OPACITY));
    }

    @Test public void oneSlowSampleAloneDoesNotShowThePhoneSlow() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.SLOW_MS + 1);
        pace.begin(OPACITY);
        assertFalse(pace.settledNow(OPACITY));
    }

    @Test public void aSettingThatHasEarnedLiveKeepsItWhenAnotherStalls() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        fast(pace, OPACITY, 3);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        assertFalse("it has samples of its own: its verdict stands", pace.settledNow(OPACITY));
    }

    @Test public void aSettingBegunBeforeAnyStallButNeverSampledTakesThePresumptionAtItsNextDrag() {
        SliderPace pace = new SliderPace(false);
        pace.begin(OPACITY);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        assertTrue(pace.settledNow(OPACITY));
    }

    @Test public void anUnseenSettingOnAPresumedSlowPhoneCanStillEarnLive() {
        SliderPace pace = new SliderPace(false);
        pace.begin(HEIGHT);
        pace.sample(HEIGHT, SliderPace.STALL_MS);
        pace.begin(OPACITY);
        pace.sample(OPACITY, SliderPace.SLOW_MS + 1);
        fast(pace, OPACITY, SliderPace.FAST_RUN);
        pace.begin(OPACITY);
        assertFalse(pace.settledNow(OPACITY));
    }

    @Test public void anEvictedSettledVerdictDoesNotComeBackLive() {
        SliderPace pace = new SliderPace(false);
        pace.begin(0);
        pace.sample(0, SliderPace.STALL_MS);
        for (int key = 1; key <= SliderPace.MAX_KEYS; key++) pace.begin(key);
        assertTrue("key 0 was evicted, and reads as the phone does", pace.verdictSettled(0));
        pace.begin(0);
        assertTrue(pace.settledNow(0));
    }

    @Test public void theLeastRecentlyUsedSettingIsTheOneForgotten() {
        SliderPace pace = new SliderPace(false);
        for (int key = 0; key < SliderPace.MAX_KEYS; key++) pace.begin(key);
        pace.sample(0, SliderPace.FAST_MS);
        pace.begin(0); // key 0 is the first made and now the most recent
        pace.begin(1000);
        // Key 1 (the least recent) went; key 0 stays.
        pace.sample(0, SliderPace.FAST_MS);
        assertEquals("key 0 kept its drag's counts", 1, pace.dragSamples(0));
        assertEquals("key 1 went", 0, pace.dragSamples(1));
        pace.begin(1);
        pace.sample(1, SliderPace.FAST_MS);
        assertEquals(1, pace.dragSamples(1));
    }

    @Test public void everySliderSettingInBothPlacesAndTheWidgetFitsAtOnce() {
        java.util.Set<EditSession.Setting> sliders = new java.util.HashSet<>();
        for (EditModeControls.Control control : EditModeControls.all()) {
            if (control.setting.settlesOnPause()) sliders.add(control.setting);
        }
        assertTrue("the count the constant's reason is written from: " + sliders.size(),
            sliders.size() >= 20);
        assertTrue("settings x two places + the widget's own", 2 * sliders.size() + 1 <= SliderPace.MAX_KEYS);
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
