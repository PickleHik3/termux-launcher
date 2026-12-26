package com.termux.testing;

import org.robolectric.pluginapi.TestEnvironmentLifecyclePlugin;

import java.lang.reflect.Field;

/**
 * Before each Robolectric test, lets go of what earlier tests in this worker left reachable, so a
 * worker's memory stays flat however many tests it runs.
 *
 * <p>Most tests never destroy the activities they build, so their RecyclerViews never detach, and
 * RecyclerView's {@code GapWorker} keeps every one it saw attached in a thread-local list on the
 * sandbox's main thread, which outlives the test. Through them each test's activity, its windows and
 * its theme tables stayed alive until the worker ended: CI ran out of its 2 GB on 2026-12-20.
 * Robolectric 4.13 offers no hook after a test, so this runs before the next one, before its
 * application exists; nothing of the new test is touched.
 */
public final class ReleaseLeftoversPlugin implements TestEnvironmentLifecyclePlugin {

    @Override
    public void onSetupApplicationState() {
        forgetGapWorker();
    }

    /** Drops this thread's GapWorker, and with it the RecyclerViews earlier tests left attached. */
    private static void forgetGapWorker() {
        try {
            ClassLoader sandbox = Thread.currentThread().getContextClassLoader();
            Class<?> gapWorker = Class.forName("androidx.recyclerview.widget.GapWorker", false, sandbox);
            Field field = gapWorker.getDeclaredField("sGapWorker");
            field.setAccessible(true);
            Object local = field.get(null);
            if (local instanceof ThreadLocal) ((ThreadLocal<?>) local).remove();
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // No RecyclerView in this sandbox, or a version that keeps no such list: nothing to drop.
        }
    }
}
