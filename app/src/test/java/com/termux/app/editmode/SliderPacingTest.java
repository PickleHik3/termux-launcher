package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.Window;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import com.termux.app.chrome.LiveBlurSwitch;

/** The glue: the seed from the RAM tier, the probe's samples reaching the verdicts, the probe's life. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SliderPacingTest {

    private static final long GIB = 1024L * 1024L * 1024L;
    private static final long MS = 1_000_000L;
    private final Object row = new Object();

    @After public void reset() {
        SliderPacing.resetForTest();
        LiveBlurSwitch.setRamForTest(-1L, false);
    }

    private SliderPace pace = new SliderPace(false);

    /** A pacing over this test's own verdicts and {@code window}. */
    private SliderPacing pacing(java.util.function.Supplier<Window> window) {
        return new SliderPacing(() -> pace, window, owner -> 7);
    }

    /** The real thing: verdicts seeded from the RAM tier, no window. */
    private static SliderPacing seeded() {
        Context context = RuntimeEnvironment.getApplication();
        return SliderPacing.forContext(() -> context, owner -> 7);
    }

    @Test public void seedsSettledAtFourGibAndLiveAboveIt() {
        LiveBlurSwitch.setRamForTest(4 * GIB, false);
        SliderPacing weak = seeded();
        weak.begin(row);
        assertTrue("4 GiB is weak: settled", weak.settled());
        SliderPacing.resetForTest();
        LiveBlurSwitch.setRamForTest(8 * GIB, false);
        SliderPacing strong = seeded();
        strong.begin(row);
        assertFalse("8 GiB starts live", strong.settled());
        SliderPacing.resetForTest();
        LiveBlurSwitch.setRamForTest(12 * GIB, true);
        SliderPacing lowRam = seeded();
        lowRam.begin(row);
        assertTrue("a low-RAM device is weak whatever it holds", lowRam.settled());
    }

    @Test public void settledIsTrueWithNoDragInProgress() {
        SliderPacing pacing = pacing(() -> null);
        assertTrue(pacing.settled());
        pacing.begin(row);
        assertFalse(pacing.settled());
        pacing.end();
        assertTrue(pacing.settled());
    }

    @Test public void aStallFedThroughTheProbeTurnsTheDragSettled() {
        SliderPacing pacing = pacing(() -> null);
        pacing.begin(row);
        pacing.applied();
        long now = System.nanoTime();
        pacing.mProbe.frame(now, now + 5 * MS, SliderPace.STALL_MS * MS);
        pacing.mProbe.frame(now + 16 * MS, now + 20 * MS, 10 * MS);
        assertTrue(pacing.settled());
    }

    @Test public void theLiftsOwnApplyIsReadAndALateFrameAfterwardsChangesNothing() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        SliderPacing pacing = pacing(activity::getWindow);
        pacing.begin(row);
        assertTrue(pacing.mProbe.isListening());
        pacing.applied();
        long now = System.nanoTime();
        pacing.end();
        assertTrue("kept for the lift's apply", pacing.mProbe.isListening());
        pacing.mProbe.frame(now, now + 5 * MS, SliderPace.STALL_MS * MS);
        pacing.mProbe.frame(now + 16 * MS, now + 25 * MS, 10 * MS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse("gone once it was read", pacing.mProbe.isListening());
        pacing.begin(row);
        assertTrue("the stall at the lift was heard: the next drag starts settled", pacing.settled());
        pacing.end();
        pacing.mProbe.frame(now + 40 * MS, now + 50 * MS, 10 * MS);
        assertTrue(pacing.settled());
    }

    @Test public void endDetachesAndALateFrameChangesNothing() {
        SliderPacing pacing = pacing(() -> null);
        pacing.begin(row);
        pacing.end();
        pacing.mProbe.frame(0, 1, 1_000 * MS);
        pacing.begin(row);
        assertFalse(pacing.settled());
    }

    @Test public void droppingTheDragStopsTheListenerAtOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        SliderPacing pacing = pacing(activity::getWindow);
        pacing.begin(row);
        pacing.applied();
        pacing.drop();
        assertFalse(pacing.mProbe.isListening());
    }

    @Test public void aNewDragAfterALiftTakesOverTheProbe() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        SliderPacing pacing = pacing(activity::getWindow);
        pacing.begin(row);
        pacing.applied();
        pacing.end();
        pacing.begin(row);
        assertEquals(true, pacing.mProbe.isListening());
        pacing.drop();
        assertFalse(pacing.mProbe.isListening());
    }
}
