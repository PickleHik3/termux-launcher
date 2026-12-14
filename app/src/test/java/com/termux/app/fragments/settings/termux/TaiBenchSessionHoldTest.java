package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Leaving the benchmark before its runner exists (while it downloads, or before the worker has
 * built the runner) still holds the run: the hold waits on the session and reaches the runner
 * when it appears.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TaiBenchSessionHoldTest {
    private final Context context = RuntimeEnvironment.getApplication();

    private static final class FakeRun implements TaiBenchSession.LocalRun {
        final List<Boolean> holds = new ArrayList<>();

        @Override
        public void requestStop(@NonNull String reason) {
        }

        @Override
        public void skipCooldown() {
        }

        @Override
        public void setHeld(boolean held) {
            holds.add(held);
        }
    }

    private static void setRunning(TaiBenchSession session, boolean running) throws Exception {
        java.lang.reflect.Field field = TaiBenchSession.class.getDeclaredField("running");
        field.setAccessible(true);
        ((java.util.concurrent.atomic.AtomicBoolean) field.get(session)).set(running);
    }

    @After
    public void tearDown() throws Exception {
        setRunning(TaiBenchSession.get(), false);
        TaiBenchSession.get().hold(context, false);
        java.lang.reflect.Field instance = TaiBenchSession.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, null);
    }

    @Test
    public void aHoldTakenBeforeTheRunnerExistsReachesIt() {
        TaiBenchSession session = TaiBenchSession.get();
        session.hold(context, true);
        FakeRun run = new FakeRun();
        session.attach(run);
        assertEquals(1, run.holds.size());
        assertEquals(Boolean.TRUE, run.holds.get(0));
    }

    @Test
    public void aRunnerThatAppearsAfterContinueRunsFree() {
        TaiBenchSession session = TaiBenchSession.get();
        session.hold(context, true);
        session.hold(context, false);
        FakeRun run = new FakeRun();
        session.attach(run);
        assertEquals(0, run.holds.size());
    }

    @Test
    public void continueAfterTheRunnerAppearsLeavesItRunning() throws Exception {
        TaiBenchSession session = TaiBenchSession.get();
        setRunning(session, true);
        session.hold(context, true);
        FakeRun run = new FakeRun();
        session.attach(run);
        session.hold(context, false);
        // Whatever the order, the last word the runner hears is the user's last choice.
        assertEquals(Boolean.FALSE, run.holds.get(run.holds.size() - 1));
    }

    @Test
    public void aHoldDuringTheDownloadsEndsAtTheBenchsOwnLimit() {
        TaiBenchSession session = TaiBenchSession.get();
        session.hold(context, true);
        assertFalse(session.waitWhileHeld(5L, 40L));
    }

    @Test
    public void continueEndsTheWaitBeforeTheLimit() throws Exception {
        TaiBenchSession session = TaiBenchSession.get();
        session.hold(context, true);
        Thread later = new Thread(() -> {
            try {
                Thread.sleep(30L);
            } catch (InterruptedException ignored) {
            }
            session.hold(context, false);
        });
        later.start();
        assertTrue(session.waitWhileHeld(5L, 10_000L));
        later.join();
    }
}
