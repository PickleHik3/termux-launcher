package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** What a sample is: the worst of the next two frames that carry the apply. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaceProbeTest {

    private final List<Long> samples = new ArrayList<>();
    private final PaceProbe probe = new PaceProbe(samples::add);
    private static final long MS = 1_000_000L;

    /** A frame that began at {@code start} and whose main-thread part ended at {@code mainEnd}, in ms. */
    private void frame(long start, long mainEnd, long total) {
        probe.frame(start * MS, mainEnd * MS, total * MS);
    }

    @Test public void aSampleIsTheWorstOfTheNextTwoFramesThatCarryTheApply() {
        frame(80, 90, 200); // nothing armed: ignored
        probe.armed(100 * MS);
        frame(80, 99, 300); // still on the RenderThread, its main thread done before the apply
        frame(100, 130, 30);
        assertEquals(0, samples.size());
        frame(116, 160, 60);
        assertEquals(1, samples.size());
        assertEquals(60L, samples.get(0).longValue());
    }

    @Test public void aLiveTicksOwnFrameCountsBecauseTheTickRanInsideIt() {
        // The frame began at 90, the tick ran in its input stage at 100, its draw ended at 112.
        probe.armed(100 * MS);
        frame(90, 112, 25);
        frame(106, 120, 40);
        assertEquals(1, samples.size());
        assertEquals(40L, samples.get(0).longValue());
    }

    @Test public void anApplyWhileOneIsBeingReadIsNotCountedTwice() {
        probe.armed(100 * MS);
        probe.armed(110 * MS);
        frame(116, 130, 20);
        frame(132, 150, 20);
        frame(148, 170, 20); // nothing armed any more
        assertEquals(1, samples.size());
    }

    @Test public void anApplyThatDrawsNothingIsDroppedAndNotCreditedWithLaterFrames() {
        probe.armed(100 * MS);
        frame(100 + PaceProbe.ARM_LIMIT_MS + 1, 100 + PaceProbe.ARM_LIMIT_MS + 20, 10);
        frame(100 + PaceProbe.ARM_LIMIT_MS + 17, 100 + PaceProbe.ARM_LIMIT_MS + 30, 10);
        assertEquals("an expired arm gives no sample", 0, samples.size());
    }

    @Test public void anApplyWhoseSecondFrameNeverComesIsReadFromItsOwnFrame() {
        probe.armed(100 * MS);
        frame(100, 110, 30);
        assertEquals(0, samples.size());
        frame(100 + PaceProbe.ARM_LIMIT_MS + 1, 100 + PaceProbe.ARM_LIMIT_MS + 10, 12);
        assertEquals(1, samples.size());
        assertEquals(30L, samples.get(0).longValue());
    }

    @Test public void aNextApplyArmingAfterTheLimitReportsThePartialReadFirst() {
        probe.armed(100 * MS);
        frame(100, 110, 30);
        probe.armed((100 + PaceProbe.ARM_LIMIT_MS + 5) * MS);
        assertEquals(1, samples.size());
        assertEquals(30L, samples.get(0).longValue());
    }

    @Test public void aLiftOnAStillScreenReportsThePartialReadAtTheLimit() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        long armed = System.nanoTime();
        probe.armed(armed);
        probe.frame(armed, armed + 5 * MS, 40 * MS);
        probe.release(System.nanoTime());
        assertEquals(0, samples.size());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PaceProbe.ARM_LIMIT_MS + 50));
        assertEquals("drag, pause, lift on the same value: the pause's frame is the read", 1, samples.size());
        assertEquals(40L, samples.get(0).longValue());
        assertFalse(probe.isListening());
    }

    @Test public void aLiftLongAfterThePartialReadReportsItAtOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.armed(100 * MS);
        frame(100, 110, 35);
        probe.release((100 + PaceProbe.ARM_LIMIT_MS + 1) * MS);
        assertEquals(1, samples.size());
        assertEquals(35L, samples.get(0).longValue());
        assertFalse(probe.isListening());
    }

    @Test public void aLiftWithNoFrameAtAllGivesNoSampleEvenPastTheLimit() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.armed(100 * MS);
        probe.release((100 + PaceProbe.ARM_LIMIT_MS + 1) * MS);
        assertEquals(0, samples.size());
    }

    @Test public void anExpiredArmIsReplacedByTheNextApplyWithNoFrameInBetween() {
        probe.armed(100 * MS);
        probe.armed((100 + PaceProbe.ARM_LIMIT_MS + 5) * MS);
        long at = 100 + PaceProbe.ARM_LIMIT_MS + 5;
        frame(at, at + 10, 30);
        frame(at + 16, at + 30, 20);
        assertEquals(1, samples.size());
        assertEquals(30L, samples.get(0).longValue());
    }

    @Test public void detachingForgetsAnApplyStillBeingRead() {
        probe.armed(100 * MS);
        frame(116, 130, 20);
        probe.detach();
        frame(132, 150, 20);
        assertEquals(0, samples.size());
    }

    @Test public void detachingAWindowThatNeverKeptTheListenerDoesNotThrow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.detach();
        probe.detach();
        assertFalse(probe.isListening());
    }

    @Test public void liftingWithNothingBeingReadStopsListeningAtOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        assertTrue(probe.isListening());
        probe.release(100 * MS);
        assertFalse(probe.isListening());
    }

    @Test public void theLiftsOwnApplyIsReadAndTheListenerIsGoneAfterwards() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.armed(100 * MS);
        probe.release(101 * MS);
        assertTrue("still listening for the lift's apply", probe.isListening());
        frame(116, 130, 20);
        assertTrue(probe.isListening());
        frame(132, 150, 35);
        assertEquals("the lift's apply was read", 1, samples.size());
        assertEquals(35L, samples.get(0).longValue());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse("and the listener is gone", probe.isListening());
    }

    @Test public void aLiftedApplyThatNeverDrawsReleasesTheListenerAtTheLimit() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.armed(System.nanoTime());
        probe.release(System.nanoTime());
        assertTrue(probe.isListening());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PaceProbe.ARM_LIMIT_MS + 50));
        assertFalse(probe.isListening());
        assertEquals(0, samples.size());
    }

    @Test public void aNewDragAttachingAfterALiftDropsTheOldRead() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        probe.attach(activity.getWindow());
        probe.armed(100 * MS);
        probe.release(101 * MS);
        probe.attach(activity.getWindow());
        frame(116, 130, 20);
        frame(132, 150, 20);
        assertEquals("the new drag starts clean", 0, samples.size());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PaceProbe.ARM_LIMIT_MS + 50));
        assertTrue("the old release does not cut the new drag short", probe.isListening());
    }
}
