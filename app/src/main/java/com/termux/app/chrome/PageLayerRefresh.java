package com.termux.app.chrome;

import androidx.annotation.NonNull;

import com.termux.app.window.UserMotion;

/**
 * When a surface's frozen pages layer is taken again at rest (ADR 0029 section 3): only once something asked for it (the wall's content changed, or the layer no
 * longer matches the pages), at most one capture per {@link #REFRESH_INTERVAL_MS}, and a request
 * that arrived inside the interval is taken as soon as it ends, so the last change is always
 * seen. A layer that is held waits for the gesture under way to end as well ({@link UserMotion}):
 * a Home page sliding or a divider dragged redraws the page on every frame, and a capture every
 * interval of that cost the slide a frame each. Pure: the caller passes the clock. One per surface.
 */
final class PageLayerRefresh {

    /** The shortest time between two captures of one surface's pages layer. */
    static final long REFRESH_INTERVAL_MS = 250L;

    /**
     * Whether an invalidation under the wall's pages means the pages' content changed. Not when
     * the glass itself caused it: the scene published a frame to the glass, or the recorder woke
     * its own surface to collect a capture. Otherwise every capture would ask for the next one.
     */
    static boolean isContentChange(boolean glassOwnInvalidation) {
        return !glassOwnInvalidation;
    }

    private boolean mRequested;
    private boolean mTaken;
    private long mLastTakenMs;
    /** When the capture wanted was first asked for. */
    private long mWantedMs;

    /** Something beneath changed, or the layer stopped matching: a capture is wanted. */
    void request(long nowMs) {
        if (!mRequested) mWantedMs = nowMs;
        mRequested = true;
    }

    /** Whether a capture is wanted, due or not. */
    boolean requested() {
        return mRequested;
    }

    /** A capture started at {@code nowMs}: nothing is wanted until the next request. */
    void taken(long nowMs) {
        mRequested = false;
        mTaken = true;
        mLastTakenMs = nowMs;
    }

    /** {@link #waitMs(long)} for a layer that is held, which can wait for {@code motion} to end. */
    long waitMs(long nowMs, @NonNull UserMotion motion) {
        long wait = waitMs(nowMs);
        return wait < 0L ? wait : Math.max(wait, motion.waitMs(mWantedMs, nowMs));
    }

    /**
     * How long until the wanted capture is due, 0 when it is due now, -1 when none is wanted: the
     * delay to wake a trailing capture after.
     */
    long waitMs(long nowMs) {
        if (!mRequested) return -1L;
        if (!mTaken) return 0L;
        return Math.max(0L, mLastTakenMs + REFRESH_INTERVAL_MS - nowMs);
    }

    /** Forgets everything: the layer was let go and starts over. */
    void reset() {
        mRequested = false;
        mTaken = false;
        mLastTakenMs = 0L;
        mWantedMs = 0L;
    }
}
