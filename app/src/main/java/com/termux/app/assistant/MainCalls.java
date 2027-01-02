package com.termux.app.assistant;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Work on the main thread for one that waits for its answer, and that thread's clock and pauses. */
final class MainCalls {

    private static final long MOST_MS = 5_000L;

    private final Handler main;

    MainCalls(@NonNull Handler main) {
        this.main = main;
    }

    /** {@code work}'s answer from the main thread; null when it failed or the thread was too busy. */
    @Nullable
    <T> T call(@NonNull Callable<T> work) {
        return call(MOST_MS, work);
    }

    /** As {@link #call(Callable)}, after {@code most} at the latest. */
    @Nullable
    <T> T call(long most, @NonNull Callable<T> work) {
        FutureTask<T> task = new FutureTask<>(work);
        if (Looper.myLooper() == main.getLooper()) task.run();
        else main.post(task);
        try {
            return task.get(most, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException e) {
            android.util.Log.w("AssistantShells", "Terminal call failed: " + e);
            return null;
        }
    }

    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** False when the thread was told to stop. */
    static boolean sleep(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
