package com.termux.app.controlbar;

import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.tiling.desktop.Fade;

/**
 * How brightly the pinned apps' page line is lit: whole while the pages turn, then, once they have
 * stood a moment, dimmed to {@link #REST}. Both ways are a fade at the chosen Animation speed, and
 * nothing runs or draws once it is over. Main thread.
 */
final class PageLineLight {

    /** What is left of the light at rest: the page in front still reads, and no longer calls. */
    static final float REST = 0.5f;
    /** How long it takes to light up and to dim, ms: it answers the finger, and leaves unnoticed. */
    static final long RISE_MS = 140L;
    static final long FALL_MS = 500L;
    /** How long it stays lit after the finger lifts or the page changed, ms: past the page's settle. */
    static final long HOLD_MS = 900L;

    @NonNull private final View mView;
    /** 0 at rest, 1 lit. */
    @NonNull private final Fade mLit;
    @NonNull private final Runnable mDim = this::dim;
    private boolean mAwake;

    /** {@code view} draws the line, and is asked to again as the light moves. */
    PageLineLight(@NonNull View view) {
        mView = view;
        mLit = new Fade(view.getContext(), view::invalidate);
    }

    /** The share of the light to draw now. */
    float level() {
        return REST + (1f - REST) * mLit.now();
    }

    /** A finger turns the pages: lit until {@link #release}. */
    void hold() {
        mView.removeCallbacks(mDim);
        mAwake = true;
        mLit.to(1f, RISE_MS);
    }

    /** No finger turns them any more: it dims after {@link #HOLD_MS}. Nothing when it is at rest. */
    void release() {
        if (!mAwake) return;
        mView.removeCallbacks(mDim);
        mView.postDelayed(mDim, HOLD_MS);
    }

    /** At rest now, with nothing left running: the view leaves its window. */
    void reset() {
        mView.removeCallbacks(mDim);
        mAwake = false;
        mLit.set(0f);
    }

    private void dim() {
        mAwake = false;
        mLit.to(0f, FALL_MS);
    }
}
