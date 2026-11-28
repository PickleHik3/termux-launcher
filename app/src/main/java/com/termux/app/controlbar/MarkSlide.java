package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * A finger on the control bar's marks (#424), pure: a tap goes to the mark it landed on; once it
 * has moved past the slop it slides, and every mark it reaches on the way is gone to once. Holding
 * a mark (#425) and sliding up (#429) are other tickets' and not read here.
 */
public final class MarkSlide {

    private final float mSlop;
    private MarkStrip mStrip;
    private boolean mDown;
    private boolean mSliding;
    private float mDownX;
    private int mDownIndex = MarkStrip.NONE;
    private int mLast = MarkStrip.NONE;
    /** The slide has reached a mark other than the one it started on. */
    private boolean mReached;

    public MarkSlide(float slopPx) {
        mSlop = Math.max(0f, slopPx);
    }

    /** A finger landed at {@code x} along {@code strip}; true when it is on a mark, and is taken. */
    public boolean down(@NonNull MarkStrip strip, float x) {
        int index = strip.indexAt(x);
        mDown = index != MarkStrip.NONE;
        mStrip = mDown ? strip : null;
        mSliding = false;
        mDownX = x;
        mDownIndex = index;
        mLast = index;
        mReached = false;
        return mDown;
    }

    /** The finger moved to {@code x}: the mark to go to now, or {@link MarkStrip#NONE}. */
    public int move(float x) {
        if (!mDown) return MarkStrip.NONE;
        if (!mSliding && Math.abs(x - mDownX) <= mSlop) return MarkStrip.NONE;
        mSliding = true;
        int index = mStrip.nearestIndex(x);
        if (index == mLast) return MarkStrip.NONE;
        mLast = index;
        if (index != mDownIndex) mReached = true;
        return index;
    }

    /**
     * Read as the finger lifts at {@code x}, before {@link #up}: a slide that reached no mark but
     * the one it started on is a swipe, 1 rightward or -1 leftward; 0 otherwise.
     */
    public int swipe(float x) {
        if (!mDown || !mSliding || mReached) return 0;
        float dx = x - mDownX;
        if (Math.abs(dx) <= mSlop) return 0;
        return dx > 0 ? 1 : -1;
    }

    /** The finger lifted: the mark a tap goes to, or {@link MarkStrip#NONE} after a slide. */
    public int up() {
        int tap = mDown && !mSliding ? mDownIndex : MarkStrip.NONE;
        cancel();
        return tap;
    }

    public void cancel() {
        mDown = false;
        mSliding = false;
        mStrip = null;
        mDownIndex = MarkStrip.NONE;
        mLast = MarkStrip.NONE;
        mReached = false;
    }

    /** Whether the finger is sliding along the marks. */
    public boolean sliding() {
        return mSliding;
    }

    /**
     * A sideways swipe on the marks' row (developer decision, pong round 4): the mark one along
     * from the lit one, {@code direction} 1 to the right (the next window) or -1 to the left,
     * passing over minimised windows' marks as a slide does; {@link MarkStrip#NONE} at the row's
     * end or with none lit.
     */
    public static int step(@NonNull List<ControlBarRows.Mark> marks, int direction) {
        if (direction == 0) return MarkStrip.NONE;
        int lit = MarkStrip.NONE;
        for (int i = 0; i < marks.size(); i++) if (marks.get(i).lit) lit = i;
        if (lit == MarkStrip.NONE) return MarkStrip.NONE;
        for (int i = lit + Integer.signum(direction); i >= 0 && i < marks.size(); i += Integer.signum(direction)) {
            if (!marks.get(i).dim) return i;
        }
        return MarkStrip.NONE;
    }
}
