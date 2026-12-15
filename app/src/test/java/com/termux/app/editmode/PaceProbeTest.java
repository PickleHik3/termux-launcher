package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** What a sample is: the worst of the next two frames to finish at or after the apply. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PaceProbeTest {

    private final List<Long> samples = new ArrayList<>();
    private final PaceProbe probe = new PaceProbe(samples::add);
    private static final long MS = 1_000_000L;

    @Test public void aSampleIsTheWorstOfTheNextTwoFramesThatEndAfterTheApply() {
        probe.frame(90 * MS, 200 * MS); // nothing armed: ignored
        probe.armed(100 * MS);
        probe.frame(99 * MS, 300 * MS); // ended before the apply: not its frame
        probe.frame(130 * MS, 30 * MS);
        assertEquals(0, samples.size());
        probe.frame(160 * MS, 60 * MS);
        assertEquals(1, samples.size());
        assertEquals(60L, samples.get(0).longValue());
    }

    @Test public void anApplyWhileOneIsBeingReadIsNotCountedTwice() {
        probe.armed(100 * MS);
        probe.armed(110 * MS);
        probe.frame(130 * MS, 20 * MS);
        probe.frame(150 * MS, 20 * MS);
        probe.frame(170 * MS, 20 * MS); // nothing armed any more
        assertEquals(1, samples.size());
    }

    @Test public void detachingForgetsAnApplyStillBeingRead() {
        probe.armed(100 * MS);
        probe.frame(130 * MS, 20 * MS);
        probe.detach();
        probe.frame(150 * MS, 20 * MS);
        assertEquals(0, samples.size());
    }
}
