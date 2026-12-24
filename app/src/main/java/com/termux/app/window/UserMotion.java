package com.termux.app.window;

import androidx.annotation.NonNull;

/**
 * Whether a gesture, or the settle that follows it, is under way: what work nobody waits for asks
 * before it takes the main thread. A capture of the page for the glass, a hidden terminal's rows,
 * a list built ahead: each is a few milliseconds that cost nothing on a still screen and a dropped
 * frame under a finger.
 *
 * <p>Fed every touch and key the window gets. Motion is under way until {@link #SETTLE_MS} after
 * the last of them, so a finger that rests on the glass counts as still, and so does a stream
 * whose lift never came. Work is held {@link #HOLD_LIMIT_MS} at the longest, then runs whatever the
 * finger does. Pure: callers pass the clock, and the shared one is what the app feeds. Main thread
 * only.
 */
public final class UserMotion {

    /** The longest settle after a lift: a Home page's spring lands about 460 ms after it. */
    public static final long SETTLE_MS = 600L;
    /** The longest a piece of work waits for one gesture after another to end. */
    public static final long HOLD_LIMIT_MS = 2500L;

    private static final UserMotion SHARED = new UserMotion();

    /** The one the app's window feeds. */
    @NonNull
    public static UserMotion shared() {
        return SHARED;
    }

    private boolean mSeen;
    private long mLastMs;

    /** A touch or a key reached the window at {@code nowMs}. */
    public void onInput(long nowMs) {
        mSeen = true;
        mLastMs = nowMs;
    }

    /** Whether a gesture or its settle is under way at {@code nowMs}. */
    public boolean underWay(long nowMs) {
        return mSeen && nowMs - mLastMs < SETTLE_MS;
    }

    /** How long work first wanted at {@code wantedMs} waits from {@code nowMs}; 0 when it may run. */
    public long waitMs(long wantedMs, long nowMs) {
        if (!underWay(nowMs)) return 0L;
        long still = mLastMs + SETTLE_MS - nowMs;
        long limit = wantedMs + HOLD_LIMIT_MS - nowMs;
        return Math.max(0L, Math.min(still, limit));
    }
}
