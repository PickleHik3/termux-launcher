package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.mood.MoodChemicals;
import com.termux.app.assistant.mood.MoodEngine;
import com.termux.app.assistant.mood.MoodProjection;

import org.junit.Test;

import java.util.Random;

public class BotDirectorTest {

    /** Virtual clock (frames 16 ms after they are posted), an engine and a director that counts draws. */
    static final class Rig implements BotDirector.Sink {
        final FakeClock clock = new FakeClock();
        final MoodEngine engine;
        final BotDirector director;
        int frames;
        /** How shut the lids are drawn, and the most they opened from one frame to the next. */
        float lids, widestLidStep;
        float maxJaw;

        /** Without idle life: the event-driven rules alone, so a settled face has nothing pending. */
        Rig(float scale) {
            this(scale, false);
        }

        Rig(float scale, boolean idleLife) {
            engine = new MoodEngine(scale);
            director = new BotDirector(clock, new Random(7), engine);
            director.setIdleLife(idleLife);
            director.setSink(this);
            frames = 0;
        }

        @Override
        public void onBotFrame(float[] coverage, float[] head) {
            float shut = director.shut();
            frames++;
            widestLidStep = Math.max(widestLidStep, lids - shut);
            lids = shut;
            maxJaw = Math.max(maxJaw, director.speechJaw());
        }

        /** Active and past the activation blink: nothing is pending. */
        void settle() {
            director.setActive(true);
            clock.advance(1500);
            assertEquals("settled", 0, clock.pending());
        }

        void joy(float delta) {
            director.advanceEngine();
            engine.impulse(MoodChemicals.DOPAMINE, delta, 0f, MoodEngine.NO_SOURCE);
            engine.impulse(MoodChemicals.SEROTONIN, delta, 0f, MoodEngine.NO_SOURCE);
            director.onMoodChanged();
        }
    }

    private static void worn(MoodEngine engine, float[] out) {
        float[] mood = new float[MoodProjection.MUSCLE_COUNT];
        MoodProjection.muscles(engine, mood);
        FaceManner.wear(mood, out);
    }

    @Test
    public void withoutIdleLifeAtRestActiveNothingIsScheduledAndNothingDraws() {
        Rig r = new Rig(1f);
        r.settle();
        int draws = r.frames;
        r.clock.advance(60_000);
        assertEquals(0, r.clock.pending());
        assertEquals(draws, r.frames);
    }

    @Test
    public void aChangeOfMoodStopsSchedulingFramesWithinThreeSeconds() {
        Rig r = new Rig(1f);
        r.settle();
        r.joy(0.5f);
        assertTrue(r.clock.frame != null);
        r.clock.advance(3000);
        assertEquals("no frame task (the drift tick is the only thing left)", null, r.clock.frame);
        assertEquals(1, r.clock.pending());
        float[] target = new float[12];
        worn(r.engine, target);
        for (int i = 0; i < 12; i++) assertEquals(target[i], r.director.muscle(i), 1e-6f);
    }

    /** Twelve muscles that jump at once, or reverse at speed, are what made the face look restless. */
    @Test
    public void aChangeOfMoodStartsGentlyAndIsMostlyThereWithinItsTime() {
        Rig r = new Rig(1f);
        r.settle();
        r.joy(0.5f);
        float[] target = new float[12];
        worn(r.engine, target);
        int i = MoodProjection.LIP_CORNER_PULL;
        float from = r.director.restMuscle(i), gap = target[i] - from;
        float before = r.director.muscle(i), most = 0f;
        r.clock.advance(17);
        assertTrue("the first frame hardly moves it", Math.abs(r.director.muscle(i) - from) < 0.01f * gap);
        for (int t = 0; t < 60; t++) {
            before = r.director.muscle(i);
            r.clock.advance(17);
            float step = (r.director.muscle(i) - before) / gap;
            assertTrue("it never turns back", step >= 0f);
            most = Math.max(most, step);
        }
        assertTrue("no frame takes more than a thirtieth of the way: " + most, most < 1f / 30f);
        assertTrue("a second later it is there", (r.director.muscle(i) - from) / gap > 0.7f);
    }

    @Test
    public void inactiveLeavesNoCallbackAfterAnyEvent() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.setActive(false);
        assertEquals(0, r.clock.pending());
        r.director.onSend();
        r.joy(0.5f);
        r.director.setWaiting(true);
        r.director.setFieldFocused(true);
        r.director.onSpeechText(r.clock.nowMs());
        r.director.onAnswerEnd();
        r.director.setAsleep(true);
        r.director.setAsleep(false);
        r.director.setReducedMotion(true);
        r.director.setReducedMotion(false);
        assertEquals(0, r.clock.pending());
        int draws = r.frames;
        r.clock.advance(60_000);
        assertEquals(draws, r.frames);
    }

    @Test
    public void goingInactiveCancelsEverythingAndGoingActiveDrawsOnceAtTheTargets() {
        Rig r = new Rig(1f);
        r.settle();
        r.joy(0.5f);
        r.director.setWaiting(true);
        r.director.onSpeechText(r.clock.nowMs());
        assertTrue(r.clock.pending() > 0);
        r.director.setActive(false);
        assertEquals(0, r.clock.pending());
        r.joy(0.2f);
        int draws = r.frames;
        r.director.setActive(true);
        r.clock.advance(20);
        assertEquals(draws + 1, r.frames);
        float[] target = new float[12];
        worn(r.engine, target);
        for (int i = 0; i < 12; i++) assertEquals("no ease", target[i], r.director.muscle(i), 1e-6f);
        // Only the arrival blink and, as the mood is away, the drift tick are pending.
        r.director.setActive(false);
        assertEquals(0, r.clock.pending());
    }

    @Test
    public void driftTickBacksOffThirtySixtyOneTwentyAndStopsWhenBackAtRest() {
        Rig r = new Rig(1f);
        r.settle();
        r.joy(0.3f);
        r.clock.advance(3000);
        assertEquals(30_000, r.director.driftPeriodMs());
        assertTrue(r.director.driftArmed());
        r.clock.advance(30_000);
        assertEquals(60_000, r.director.driftPeriodMs());
        r.clock.advance(60_000);
        assertEquals(120_000, r.director.driftPeriodMs());

        // On the page's fast clock the mood is gone within an hour, and then nothing is armed.
        Rig fast = new Rig(MoodEngine.PAGE_HALF_LIFE_SCALE);
        fast.settle();
        fast.joy(0.5f);
        for (int s = 0; s < 3600; s += 10) {
            fast.clock.advance(10_000);
            assertTrue(fast.director.driftPeriodMs() <= BotDirector.DRIFT_MAX_MS);
        }
        assertFalse(fast.director.driftArmed());
        assertEquals(0, fast.clock.pending());
    }

    @Test
    public void aDriftTickDrawsOneFrameOrNone() {
        Rig r = new Rig(MoodEngine.PAGE_HALF_LIFE_SCALE);
        r.settle();
        r.joy(0.5f);
        r.clock.advance(3000);
        int draws = r.frames;
        r.clock.advance(28_001);
        // The first tick: the dopamine pulse has decayed far more than 0.03 of a muscle: one frame.
        assertEquals(draws + 1, r.frames);
    }

    @Test
    public void waitingGlancesStopAtThirtySecondsAndEndAtTheFirstWord() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.onSend();
        r.director.setWaiting(true);
        r.clock.advance(5000);
        assertTrue("glancing", r.clock.tasks.size() > 0);
        r.clock.advance(26_000);
        assertEquals(0, r.clock.pending());
        float y = r.director.gazeY();
        assertEquals(BotDirector.WAIT_GAZE_Y, y, 0.02f);

        Rig q = new Rig(1f);
        q.settle();
        q.director.setWaiting(true);
        q.clock.advance(3000);
        q.director.setWaiting(false);
        q.clock.advance(2000);
        assertEquals(0, q.clock.pending());
        assertEquals(0f, q.director.gazeX(), 0.02f);
        assertEquals(BotDirector.REST_GAZE_Y, q.director.gazeY(), 0.02f);
    }

    @Test
    public void gazeFollowsTheFieldAndRestsThere() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.setFieldFocused(true);
        r.clock.advance(2000);
        assertEquals(0, r.clock.pending());
        assertEquals(BotDirector.FIELD_GAZE_Y, r.director.gazeY(), 1e-6f);
        r.director.setFieldFocused(false);
        r.clock.advance(2000);
        assertEquals(BotDirector.REST_GAZE_Y, r.director.gazeY(), 1e-6f);
        assertEquals(0, r.clock.pending());
    }

    @Test
    public void withoutIdleLifeBlinksOnlyAtTheThreeEvents() {
        Rig r = new Rig(1f);
        r.director.setActive(true);
        // Arrival: one blink 0.5 to 1.0 s after, so nothing at 400 ms and a frame task by 1.0 s.
        r.clock.advance(400);
        assertTrue(r.clock.tasks.size() == 1);
        int draws = r.frames;
        r.clock.advance(1300);
        assertTrue(r.frames > draws);
        assertEquals(0, r.clock.pending());

        draws = r.frames;
        r.clock.advance(120_000);
        assertEquals("no timed blinks", draws, r.frames);

        r.director.onSend();
        r.clock.advance(400);
        assertTrue("send blink", r.frames > draws);
        assertEquals(0, r.clock.pending());

        draws = r.frames;
        r.director.onAnswerEnd();
        r.clock.advance(250);
        assertEquals("blink waits 0.3 s", draws, r.frames);
        r.clock.advance(500);
        assertTrue("answer blink", r.frames > draws);
        assertEquals(0, r.clock.pending());
    }

    @Test
    public void asleepHoldsTheEyesShutAndWakesWithOneBlink() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.setAsleep(true);
        r.clock.advance(500);
        assertEquals(0, r.clock.pending());
        // Eyes shut: only their lower edge is left, as a curve, so the row above it is dark.
        assertEquals(0f, r.director.coverage()[11 * BotRaster.COLS + 13], 0f);
        int draws = r.frames;
        r.director.setAsleep(false);
        r.clock.advance(500);
        assertTrue(r.frames > draws);
        assertEquals(0, r.clock.pending());
        assertEquals(1f, r.director.coverage()[11 * BotRaster.COLS + 13], 0f);
    }

    @Test
    public void flapDrawsAtMostThirtyHertzWithTheJawInItsBand() {
        Rig r = new Rig(1f);
        r.settle();
        r.maxJaw = 0f;
        int draws = r.frames;
        long t0 = r.clock.nowMs();
        for (int i = 0; i < 10; i++) {
            r.director.onSpeechText(r.clock.nowMs());
            r.clock.advance(100);
        }
        int in1s = r.frames - draws;
        assertTrue("frames in 1 s: " + in1s, in1s <= 31 && in1s >= 10);
        assertTrue("jaw " + r.maxJaw, r.maxJaw <= 0.22f + 1e-3f && r.maxJaw >= 0.06f);
        assertEquals(1000, r.clock.nowMs() - t0);
    }

    @Test
    public void flapPausesAfterOneAndAHalfSecondsAndResumes() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.onSpeechText(r.clock.nowMs());
        r.clock.advance(500);
        r.director.onSpeechText(r.clock.nowMs());
        r.clock.advance(1500 + 500);
        assertEquals("paused and shut", 0, r.clock.pending());
        assertEquals(0f, r.director.speechJaw(), 0f);
        int draws = r.frames;
        r.director.onSpeechText(r.clock.nowMs());
        r.clock.advance(300);
        assertTrue("resumed", r.frames > draws);
        assertTrue(r.director.speechJaw() > 0f);
    }

    @Test
    public void flapEndsWithinHalfASecondAfterDoneStopErrorAndInactive() {
        // Done, stop, error and retry all end through endSpeech or onAnswerEnd.
        for (int how = 0; how < 3; how++) {
            Rig r = new Rig(1f);
            r.settle();
            for (int i = 0; i < 5; i++) {
                r.director.onSpeechText(r.clock.nowMs());
                r.clock.advance(100);
            }
            if (how == 0) r.director.onAnswerEnd();
            else if (how == 1) r.director.endSpeech();
            else r.director.setActive(false);
            r.clock.advance(1000);
            assertEquals("how " + how, 0, r.clock.pending());
            assertEquals(0f, r.director.speechJaw(), 0f);
        }
    }

    @Test
    public void reducedMotionNeverFlapsEasesBlinksOrGlances() {
        Rig r = new Rig(1f);
        r.director.setReducedMotion(true);
        r.director.setActive(true);
        r.clock.advance(100);
        assertEquals("no blink", 0, r.clock.pending());
        int draws = r.frames;
        r.director.onSpeechText(r.clock.nowMs());
        r.director.setWaiting(true);
        r.director.onSend();
        r.clock.advance(5000);
        assertEquals(0f, r.director.speechJaw(), 0f);
        assertEquals(0, r.clock.pending());
        r.joy(0.5f);
        r.clock.advance(20);
        float[] target = new float[12];
        worn(r.engine, target);
        for (int i = 0; i < 12; i++) assertEquals(target[i], r.director.muscle(i), 1e-6f);
        assertTrue(r.frames > draws);
        assertEquals(null, r.clock.frame);
    }

    @Test
    public void aTickAllocatesNothing() {
        Rig r = new Rig(1f);
        r.settle();
        for (int i = 0; i < 40; i++) {
            r.director.onSpeechText(r.clock.nowMs());
            r.clock.advance(16);
        }
        long before = AllocProbe.bytes();
        for (int i = 0; i < 100; i++) {
            r.director.onSpeechText(r.clock.nowMs());
            r.clock.advance(16);
        }
        long grown = AllocProbe.bytes() - before;
        assertTrue("allocated " + grown, grown < 4096);
    }

    @Test
    public void releaseDropsTheSinkAndEveryTask() {
        Rig r = new Rig(1f);
        r.settle();
        r.joy(0.5f);
        r.director.release();
        assertEquals(0, r.clock.pending());
        int draws = r.frames;
        r.clock.advance(10_000);
        assertEquals(draws, r.frames);
    }

    // ---- Looks that are not the mood --------------------------------

    @Test
    public void aLookForAMomentIsWornAndGivesWayToTheMood() {
        Rig r = new Rig(1f);
        r.settle();
        float[] look = new float[MoodProjection.MUSCLE_COUNT];
        BotDirector.Bearing.GLAD.wear(look);
        r.director.showLook(BotDirector.Bearing.GLAD);
        r.clock.advance(BotDirector.LOOK_MS - 100);
        for (int i = 0; i < look.length; i++) assertEquals(look[i], r.director.muscle(i), 0.01f);
        r.clock.advance(3_000);
        for (int i = 0; i < look.length; i++) assertEquals(r.director.restMuscle(i), r.director.muscle(i), 0.01f);
        assertEquals("nothing is left waiting", 0, r.clock.pending());
    }

    @Test
    public void theTerminalsLookComesFirstAndTheOtherIsThereAfterIt() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.setBearing(BotDirector.Bearing.WATCH);
        r.director.setLook(BotDirector.Bearing.ANSWER);
        r.clock.advance(3_000);
        float[] worn = new float[MoodProjection.MUSCLE_COUNT];
        BotDirector.Bearing.WATCH.wear(worn);
        for (int i = 0; i < worn.length; i++) assertEquals(worn[i], r.director.muscle(i), 0.01f);
        r.director.setBearing(null);
        r.clock.advance(3_000);
        BotDirector.Bearing.ANSWER.wear(worn);
        for (int i = 0; i < worn.length; i++) assertEquals(worn[i], r.director.muscle(i), 0.01f);
    }

    @Test
    public void aLookForAMomentDoesNotOutliveThePage() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.showLook(BotDirector.Bearing.GLAD);
        r.clock.advance(500);
        r.director.setActive(false);
        assertEquals(0, r.clock.pending());
        r.director.setActive(true);
        for (int i = 0; i < MoodProjection.MUSCLE_COUNT; i++) assertEquals(r.director.restMuscle(i), r.director.muscle(i), 0.01f);
        r.clock.advance(1_500);
        r.director.setActive(false);
        r.director.showLook(BotDirector.Bearing.GLAD);
        assertEquals("one that comes while nobody looks is not kept", 0, r.clock.pending());
        r.director.setActive(true);
        for (int i = 0; i < MoodProjection.MUSCLE_COUNT; i++) assertEquals(r.director.restMuscle(i), r.director.muscle(i), 0.01f);
    }

    @Test
    public void atWorkTheEyesAreOnTheWorkAndNotUpWaiting() {
        Rig r = new Rig(1f);
        r.settle();
        r.director.setWaiting(true);
        r.director.setLook(BotDirector.Bearing.WORK);
        r.clock.advance(3_000);
        assertEquals(BotDirector.FIELD_GAZE_Y, r.director.gazeY(), 0.02f);
        r.director.setLook(BotDirector.Bearing.PONDER);
        r.clock.advance(2_000);
        assertEquals(BotDirector.WAIT_GAZE_Y, r.director.gazeY(), 0.02f);
    }

    // ---- Idle life --------------------------------------------------

    @Test
    public void idleLifeBlinksAndNowAndThenLooksAsideWhileShown() {
        Rig r = new Rig(1f, true);
        r.director.setActive(true);
        r.clock.advance(1300);
        int blinks0 = r.director.blinksStarted();
        float minGx = 0f, maxGx = 0f;
        int parkedSamples = 0;
        for (int t = 0; t < 600; t++) {
            r.clock.advance(100);
            minGx = Math.min(minGx, r.director.gazeX());
            maxGx = Math.max(maxGx, r.director.gazeX());
            if (r.clock.frame == null) parkedSamples++;
            assertTrue("only the idle blink, the idle glance and maybe the drift tick wait",
                    r.clock.tasks.size() <= 3);
        }
        int blinks = r.director.blinksStarted() - blinks0;
        assertTrue("60 s of 4-9 s gaps: " + blinks, blinks >= 60 / 9 && blinks <= 60 / 4 + 1);
        assertTrue("looked aside: " + minGx + " " + maxGx, maxGx - minGx > 0.1f);
        assertTrue(minGx >= -BotDirector.IDLE_GLANCE_X - 1e-4f && maxGx <= BotDirector.IDLE_GLANCE_X + 1e-4f);
        assertTrue("no frame between events most of the time: " + parkedSamples, parkedSamples > 400);
    }

    @Test
    public void idleLifeStopsWhenHiddenOrReleasedAndResumesWhenShown() {
        Rig r = new Rig(1f, true);
        r.director.setActive(true);
        r.clock.advance(10_000);
        assertTrue(r.clock.pending() > 0);
        r.director.setActive(false);
        assertEquals("hidden or detached: nothing posted", 0, r.clock.pending());
        int frames = r.frames;
        r.clock.advance(60_000);
        assertEquals(frames, r.frames);
        assertEquals(0, r.clock.pending());

        r.director.setActive(true);
        assertEquals("back centred", 0f, r.director.gazeX(), 0f);
        int blinks = r.director.blinksStarted();
        r.clock.advance(10_000);
        assertTrue(r.director.blinksStarted() > blinks);

        r.director.release();
        assertEquals(0, r.clock.pending());
    }

    @Test
    public void reducedMotionHasNoIdleLife() {
        Rig r = new Rig(1f, true);
        r.director.setReducedMotion(true);
        r.director.setActive(true);
        int frames = r.frames;
        r.clock.advance(60_000);
        assertEquals(0, r.director.blinksStarted());
        assertEquals(0, r.clock.pending());
        assertTrue(r.frames - frames <= 1);

        Rig s = new Rig(1f, true);
        s.director.setActive(true);
        s.clock.advance(5_000);
        s.director.setReducedMotion(true);
        s.clock.advance(100);
        assertEquals("turned off while shown: idle tasks cancelled", 0, s.clock.pending());
        assertEquals(0f, s.director.gazeX(), 0f);
    }

    @Test
    public void asleepHasNoIdleLifeAndWakingStartsIt() {
        Rig r = new Rig(1f, true);
        r.director.setActive(true);
        r.director.setAsleep(true);
        r.clock.advance(2_000);
        int blinks = r.director.blinksStarted();
        r.clock.advance(30_000);
        assertEquals(blinks, r.director.blinksStarted());
        assertEquals(0, r.clock.pending());
        r.director.setAsleep(false);
        r.clock.advance(10_000);
        assertTrue(r.director.blinksStarted() > blinks);
    }

    @Test
    public void reactivationAfterAnimationsAreOffDrawsOnceAndSchedulesNoIdleLife() {
        Rig r = new Rig(1f, true);
        boolean[] off = {false};
        r.director.setReducedMotionSource(() -> off[0]);
        r.director.setActive(true);
        r.clock.advance(10_000);
        assertTrue(r.director.blinksStarted() > 0);
        r.director.setActive(false);
        off[0] = true;
        int blinks = r.director.blinksStarted();
        int frames = r.frames;
        r.director.setActive(true);
        r.clock.advance(50);
        assertTrue("the face is drawn", r.frames > frames);
        frames = r.frames;
        r.clock.advance(60_000);
        assertEquals(blinks, r.director.blinksStarted());
        assertEquals(0, r.clock.pending());
        assertEquals(frames, r.frames);
    }

    @Test
    public void aSendDuringABlinkLetsTheLidsOpenSmoothly() {
        Rig r = new Rig(1f, true);
        r.director.setActive(true);
        r.clock.advance(1300);
        int before = r.director.blinksStarted();
        while (r.director.blinksStarted() == before) r.clock.advance(16);
        while (r.lids < 0.9f) r.clock.advance(16);
        r.widestLidStep = 0f;
        r.director.onSend();
        r.clock.advance(400);
        assertTrue("the lids opened again", r.lids < 0.05f);
        assertTrue("in steps: " + r.widestLidStep, r.widestLidStep < 0.4f);
    }

    @Test
    public void sendAndAnswerEndBlink() {
        Rig r = new Rig(1f, false);
        r.director.setActive(true);
        r.clock.advance(1300);
        int before = r.director.blinksStarted();
        r.director.onSend();
        assertEquals(before + 1, r.director.blinksStarted());
        r.clock.advance(1000);
        r.director.onAnswerEnd();
        r.clock.advance(350);
        assertEquals(before + 2, r.director.blinksStarted());
    }
}
