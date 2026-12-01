package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.CubicCurve;
import com.termux.app.controlbar.PlaceMorph;

/**
 * The launcher keyboard opening and closing as one move (#490, board "Motion", Keyboard opens and
 * closes), pure: the keyboard rises, the dock rides on its top edge the whole way and the windows
 * above give way in the same beat. Opening takes {@link #OPEN_MS}, closing {@link #CLOSE_MS}, both
 * on the dock's own height curve ({@link PlaceMorph#CURVE}, emphasized), so the two read as one
 * family.
 *
 * <p>The one owner of the two-phase number "where the keyboard's top stands during the move": the
 * reveal (0 down, 1 up) at any time comes from {@link Run}, and every reader takes its own figure
 * from that reveal here: the stack's translation, which the dock rides
 * ({@link #keyboardOffsetPx}, the same arithmetic as {@link StackScene#keyboardTranslationPx}),
 * and the room's bottom the windows read ({@link #roomBottomPx}). At reveal 1 the room is the
 * keyboard-up rest's, at 0 the keyboard-down rest's, so the move lands where the rest stands.</p>
 *
 * <p>A drag on the keyboard pill sets the reveal under the finger ({@link #dragReveal}); its
 * release settles from where the finger left it on the same curve, over the share of the move
 * that is left ({@link Run#start}).</p>
 */
public final class KeyboardMove {

    /** How long opening takes, ms. */
    public static final long OPEN_MS = 300L;
    /** How long closing takes, ms: quicker than opening. */
    public static final long CLOSE_MS = 250L;
    /** The move's curve: the dock's height curve. */
    @NonNull public static final CubicCurve CURVE = PlaceMorph.CURVE;

    private KeyboardMove() {}

    /** The whole move's time, opening or closing, ms. */
    public static long durationMs(boolean opening) {
        return opening ? OPEN_MS : CLOSE_MS;
    }

    /**
     * The time a move from {@code fromReveal} to the end it is going to takes, ms: the whole move's
     * time for the share of the way that is left, so a settle from the middle keeps the move's pace.
     * At least 1 ms while there is any way left; 0 when it stands there already.
     */
    public static long durationMs(float fromReveal, boolean opening) {
        float left = opening ? 1f - clamp01(fromReveal) : clamp01(fromReveal);
        if (left <= 0f) return 0L;
        return Math.max(1L, Math.round(durationMs(opening) * left));
    }

    /**
     * The stack's translation at {@code reveal} for a keyboard {@code keyboardPx} tall laid out: how
     * far below its up rest the keyboard's top stands. The dock rides on that top, so the dock is
     * moved by exactly this and never left behind.
     */
    public static float keyboardOffsetPx(float reveal, int keyboardPx) {
        return Math.max(0, keyboardPx) * (1f - clamp01(reveal));
    }

    /**
     * The bottom of the room the windows have at {@code reveal}: {@code downBottomPx} with the
     * keyboard down, {@code upBottomPx} with it up, and between them as the keyboard's top goes.
     */
    public static float roomBottomPx(float reveal, float downBottomPx, float upBottomPx) {
        return downBottomPx + (upBottomPx - downBottomPx) * clamp01(reveal);
    }

    /**
     * How far the room's bottom has still to rise at {@code reveal}, px: what the keyboard's top
     * has still to travel, so a row standing on the room's bottom at the up rest stands on the
     * keyboard's top all the way.
     */
    public static float riseLeftPx(float reveal, float downBottomPx, float upBottomPx) {
        return roomBottomPx(reveal, downBottomPx, upBottomPx) - upBottomPx;
    }

    /**
     * The reveal a drag on the pill makes: from {@code startReveal}, the finger {@code dyPx} down
     * (negative up) over a keyboard {@code travelPx} tall, held inside 0..1: the wall's keyboard
     * swipe's own arithmetic ({@link com.termux.app.wall.KeyboardReveal#reveal}).
     */
    public static float dragReveal(float startReveal, float dyPx, int travelPx) {
        return com.termux.app.wall.KeyboardReveal.reveal(startReveal, dyPx, travelPx);
    }

    /**
     * Where a drag on the pill that began up ({@code fromOpen}) or down settles once the finger
     * lets go at {@code reveal}, moving {@code vyPxPerSec} (positive down), over a keyboard
     * {@code travelPx} tall: the wall's keyboard swipe's rule
     * ({@link com.termux.app.wall.KeyboardReveal#settlesOpen}). True for up.
     */
    public static boolean dragSettlesOpen(boolean fromOpen, float reveal, float vyPxPerSec, int travelPx,
                                          float density) {
        if (travelPx <= 0) return fromOpen;
        return com.termux.app.wall.KeyboardReveal.settlesOpen(fromOpen, reveal,
            com.termux.app.wall.KeyboardReveal.revealVelocity(vyPxPerSec, travelPx),
            com.termux.app.wall.KeyboardReveal.FLING_DP_PER_SEC * density / travelPx);
    }

    /**
     * One move of the reveal, and where it stands at any time. Starting again from the middle starts
     * from the reveal drawn now, so a move turned round never jumps. Allocates nothing.
     */
    public static final class Run {
        private float mFrom;
        private float mTo;
        private long mStartMs;
        private long mDurationMs;

        /** A run standing at {@code reveal}. */
        public Run(float reveal) {
            mFrom = clamp01(reveal);
            mTo = mFrom;
        }

        /** Stands at {@code reveal} at once (a drag sets it under the finger). */
        public void set(float reveal) {
            mFrom = clamp01(reveal);
            mTo = mFrom;
            mDurationMs = 0L;
        }

        /**
         * Moves to up ({@code open}) or down from where it stands at {@code nowMs}, over the share
         * of the move left ({@link KeyboardMove#durationMs(float, boolean)}). With {@code jump}
         * (reduced motion, animators off) it lands at once.
         */
        public void start(boolean open, long nowMs, boolean jump) {
            float from = revealAt(nowMs);
            mFrom = from;
            mTo = open ? 1f : 0f;
            mStartMs = nowMs;
            mDurationMs = jump ? 0L : KeyboardMove.durationMs(from, open);
        }

        /** The reveal at {@code nowMs}, 0 down to 1 up, on {@link KeyboardMove#CURVE}. */
        public float revealAt(long nowMs) {
            if (mDurationMs <= 0L) return mTo;
            long elapsed = nowMs - mStartMs;
            if (elapsed >= mDurationMs) return mTo;
            if (elapsed <= 0L) return mFrom;
            return mFrom + (mTo - mFrom) * CURVE.at(elapsed / (float) mDurationMs);
        }

        /** Whether the move has reached its end by {@code nowMs}. */
        public boolean doneAt(long nowMs) {
            return mDurationMs <= 0L || nowMs - mStartMs >= mDurationMs;
        }

        /** Whether it is going up. */
        public boolean opening() {
            return mTo >= 1f;
        }

        /** How long this move runs, ms (0 when it landed at once). */
        public long durationMs() {
            return mDurationMs;
        }
    }

    private static float clamp01(float value) {
        if (!(value > 0f)) return 0f;
        return Math.min(1f, value);
    }
}
