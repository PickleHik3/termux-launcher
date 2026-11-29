package com.termux.app.chrome.wallpaper;

import android.animation.ValueAnimator;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;

import com.termux.app.wall.LayeredEntranceRule;

/**
 * The one animator of a Layered photo's entrance: it feeds a progress from 0 to 1 to its sink and
 * always finishes by handing the sink exactly 1. A backstop ends it even if the animator never
 * ticks (animator scale zero, a window that never draws), so the entrance can never hold the
 * resting state back. Allocates nothing per frame.
 */
final class LayeredEntranceAnimator {
    interface Sink {
        /** The progress now; 1 is the rest. */
        void onProgress(float progress);
    }

    @NonNull private final Sink mSink;
    @NonNull private final ValueAnimator mAnimator = ValueAnimator.ofFloat(0f, 1f);
    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    @NonNull private final Runnable mBackstop = this::finishAtRest;
    private boolean mRunning;

    LayeredEntranceAnimator(@NonNull Sink sink) {
        mSink = sink;
        mAnimator.setInterpolator(null);
        mAnimator.setDuration(LayeredEntranceRule.DURATION_MS);
        mAnimator.addUpdateListener(a -> {
            if (mRunning) mSink.onProgress((Float) a.getAnimatedValue());
        });
        mAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                finishAtRest();
            }
        });
    }

    boolean running() {
        return mRunning;
    }

    /** Begins at progress 0; the rise itself starts after the rule's delay. */
    @MainThread
    void start() {
        if (mRunning) return;
        mRunning = true;
        mSink.onProgress(0f);
        mAnimator.setStartDelay(LayeredEntranceRule.START_DELAY_MS);
        mAnimator.start();
        mHandler.postDelayed(mBackstop, LayeredEntranceRule.START_DELAY_MS
            + LayeredEntranceRule.DURATION_MS + LayeredEntranceRule.BACKSTOP_SLACK_MS);
    }

    /** Jumps to the rest and stops: a page slide began, the launcher went behind. */
    @MainThread
    void cancel() {
        finishAtRest();
    }

    private void finishAtRest() {
        if (!mRunning) return;
        mRunning = false;
        mHandler.removeCallbacks(mBackstop);
        mAnimator.cancel();
        mSink.onProgress(1f);
    }
}
