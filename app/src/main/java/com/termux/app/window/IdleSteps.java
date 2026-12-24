package com.termux.app.window;

import android.os.Handler;
import android.os.Looper;
import android.os.MessageQueue;

import androidx.annotation.NonNull;

import java.util.ArrayDeque;

/**
 * Work done ahead of a gesture that may never come, one small piece at a time: each step runs when
 * the main thread has nothing queued, and the thread goes back to touches and frames between two
 * steps. Whoever needs the work before the last step ran simply does the rest itself, so a step
 * must leave its result where that caller looks. Main thread only.
 */
public final class IdleSteps {

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> mSteps = new ArrayDeque<>();
    private final Runnable mArm = this::arm;
    private final MessageQueue.IdleHandler mOnIdle = () -> {
        mArmed = false;
        Runnable step = mSteps.poll();
        if (step != null) step.run();
        // From a message of its own: the queue asks its idle handlers once per turn.
        if (!mSteps.isEmpty()) mHandler.post(mArm);
        return false;
    };
    private boolean mArmed;

    /** Runs {@code steps} in order, in place of any still waiting from an earlier call. */
    public void start(@NonNull Runnable... steps) {
        cancel();
        for (Runnable step : steps) mSteps.add(step);
        arm();
    }

    /** Drops the steps that have not run. */
    public void cancel() {
        mSteps.clear();
        mHandler.removeCallbacks(mArm);
        if (!mArmed) return;
        mArmed = false;
        Looper.myQueue().removeIdleHandler(mOnIdle);
    }

    private void arm() {
        if (mArmed || mSteps.isEmpty()) return;
        mArmed = true;
        Looper.myQueue().addIdleHandler(mOnIdle);
    }
}
