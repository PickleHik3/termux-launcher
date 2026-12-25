package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** When the first launch's last page may lift. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LandingWatchTest {

    private boolean mMoving = true;
    private int mLanded;

    /** A frame comes with the clock, and does not run it on. */
    @Before
    public void framesFollowTheClock() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    }

    @Test
    public void itWaitsForTheMoveAndAnswersOnce() {
        LandingWatch.await(root(), () -> mMoving, () -> mLanded++);
        frames(LandingWatch.LIMIT_MS / 2);
        assertEquals("still moving", 0, mLanded);
        mMoving = false;
        frames(200);
        assertEquals(1, mLanded);
        frames(LandingWatch.LIMIT_MS);
        assertEquals(1, mLanded);
    }

    @Test
    public void itNeverWaitsPastItsLimit() {
        LandingWatch.await(root(), () -> mMoving, () -> mLanded++);
        frames(LandingWatch.LIMIT_MS + 200);
        assertEquals(1, mLanded);
    }

    private static void frames(long ms) {
        for (long at = 0; at < ms; at += 16) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
    }

    private static View root() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        return activity.findViewById(android.R.id.content);
    }
}
