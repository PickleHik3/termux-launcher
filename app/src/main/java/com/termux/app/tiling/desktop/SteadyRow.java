package com.termux.app.tiling.desktop;

/**
 * The colour a titlebar wears from the content row facing it ({@link TitleBarJoin}), held steady:
 * pure, told the time. Content that draws over that row many times a second (matrix rain, a video, a
 * Linux window's popup) makes it one solid colour in one frame and not in the next, and a bar that
 * followed every answer blinked between that colour and its glass.
 *
 * <p>One colour giving way to another is followed at once, as the row itself shows it. Having a
 * colour or none is what the bar's whole look turns on, so that changes only once the row has stood
 * by its answer: for a moment, or for longer when it had only just changed its mind.
 */
final class SteadyRow {

    /** How long a row that was at rest has a colour, or none, before the bar follows. */
    static final long HOLD_MS = 120L;
    /** The same for a row whose last such change is more recent than this: the content is moving over it. */
    static final long RESTLESS_HOLD_MS = 1000L;

    private boolean mStarted;
    private int mWorn;
    private int mSeen;
    /** When the row last went between a colour and none, and how long it has to stand by it. */
    private long mSeenSince;
    private long mHold = HOLD_MS;

    /** Another row than before (another pane, the bar's other side): what it first reads is worn as it is. */
    void forget() {
        mStarted = false;
    }

    /** The row reads {@code colour} (0 for none) at {@code nowMs}: returns the colour to wear. */
    int see(int colour, long nowMs) {
        if (!mStarted) {
            mStarted = true;
            mWorn = colour;
            mSeen = colour;
            mSeenSince = nowMs - RESTLESS_HOLD_MS;
        }
        if ((colour == 0) != (mSeen == 0)) {
            mHold = nowMs - mSeenSince < RESTLESS_HOLD_MS ? RESTLESS_HOLD_MS : HOLD_MS;
            mSeenSince = nowMs;
        }
        mSeen = colour;
        if (settled() || nowMs - mSeenSince >= mHold) mWorn = mSeen;
        return mWorn;
    }

    /** How long after {@code nowMs} to ask {@link #see} again if the row says nothing new; -1 for never. */
    long askAgainInMs(long nowMs) {
        return settled() ? -1L : Math.max(1L, mSeenSince + mHold - nowMs);
    }

    /** Whether the bar and the row agree on there being a colour. */
    private boolean settled() {
        return (mSeen == 0) == (mWorn == 0);
    }
}
