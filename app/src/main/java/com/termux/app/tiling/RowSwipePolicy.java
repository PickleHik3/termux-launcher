package com.termux.app.tiling;

import androidx.annotation.NonNull;

import com.termux.app.terminal.TerminalBodySwipe;

/**
 * The row swipe (spec terl-tiling-rework decision 5): a sideways swipe on a terminal pane's
 * text moves the Workspace's row one window and focuses the pane that lands ({@link Windows#windowStep}).
 * Terminals only; a Linux app's window keeps its own swipes.
 *
 * <p>Two questions, both pure. {@link #start} is asked on every move until it decides: whether the
 * finger has set off sideways enough to be the row's rather than the terminal's. {@link #release}
 * is asked as the claimed finger lifts: which way the row steps, or not at all. The terminal keeps
 * everything else: a tap, a vertical scroll (the angle), the long press and the selection it
 * starts (a still finger past its hold time), a pinch (a second finger), a held finger's mouse
 * drag, and every drag while the program asks for touch reports or its pane sends it the swipes (the
 * caller asks {@link TerminalBodySwipe#yieldsSideways} as the finger lands and again at the claim).
 * A drag on a gap resizes and never reaches here, and Android's back gesture takes its own edge
 * before the pane sees it.
 */
public final class RowSwipePolicy {

    private RowSwipePolicy() {}

    /**
     * How far a claimed swipe travels across, in dp, to step the row when lifted slowly. About a
     * finger's width past the touch slop, so a short nudge does nothing.
     */
    public static final float COMMIT_DP = 64f;

    /**
     * How fast a claimed swipe moves across at the lift, in dp per second, to step the row however
     * short it was (ViewPager's least fling). A flick back against the travel steps nothing.
     */
    public static final float FLING_DP_PER_S = 400f;

    /** What a moving finger decides ({@link #start}). */
    public enum Start {
        /** Still within the touch slop and before the hold: watch on. */
        WAIT,
        /** It set off sideways: the row takes the gesture and the terminal is sent a cancel. */
        CLAIM,
        /** The terminal's: it set off up or down, a second finger came, or the finger held. */
        YIELD
    }

    /**
     * A finger down on a terminal that gives a sideways swipe away has moved ({@code dx},
     * {@code dy}) px from where it landed, {@code heldMs} after it landed, with {@code pointers}
     * fingers down. Past the touch slop {@code slopPx} it claims when at least
     * {@link TerminalBodySwipe#SIDEWAYS_RATIO} times as far across as up or down (about 34 degrees
     * off the horizontal at most); else it yields. A finger that had not left the slop by the
     * terminal's hold ({@code holdMs}) yields: the hold is the terminal's, also when the finger
     * leaves with no move before it and the terminal's own timer, on a busy thread, is late.
     */
    @NonNull
    public static Start start(float dx, float dy, long heldMs, int pointers, float slopPx, long holdMs) {
        if (pointers > 1 || heldMs >= holdMs) return Start.YIELD;
        if (dx * dx + dy * dy <= slopPx * slopPx) return Start.WAIT;
        return TerminalBodySwipe.isSideways(dx, dy) ? Start.CLAIM : Start.YIELD;
    }

    /**
     * The window step a claimed swipe makes as it lifts, having travelled {@code dx} px across and
     * moving {@code vx} px/s across at the lift: 1 (the window to the right, the finger having gone
     * left), -1 (the window to the left) or 0. A fast lift ({@code flingPx} px/s or more) steps the
     * way the travel went only when it still moves that way; a slow one steps once the travel
     * reaches {@code commitPx}.
     */
    public static int release(float dx, float vx, float commitPx, float flingPx) {
        if (dx == 0f) return 0;
        int step = dx < 0f ? 1 : -1;
        if (Math.abs(vx) >= flingPx) return (vx < 0f) == (dx < 0f) ? step : 0;
        return Math.abs(dx) >= commitPx ? step : 0;
    }

    /** Past the first or last window the row follows this share of the finger's travel. */
    public static final float EDGE_RESISTANCE = 1f / 3f;

    /**
     * The row's scroll offset while a claimed finger has travelled {@code dx} px across, the row
     * having stood at {@code startScroll} when it was claimed and scrolling over {@code 0..maxScroll}.
     * The row follows the finger 1:1 (a finger going left scrolls further right); beyond either end
     * it gives only {@link #EDGE_RESISTANCE} of the travel.
     */
    public static float follow(float startScroll, float dx, float maxScroll) {
        return follow(startScroll, dx, 0f, maxScroll);
    }

    /**
     * {@link #follow(float, float, float)} bounded to {@code lowScroll..highScroll}, the windows that
     * hold views (the neighbour each side of the one in front): past either end the row gives
     * {@link #EDGE_RESISTANCE} of the travel. A bound the row already stands beyond moves out to it.
     */
    public static float follow(float startScroll, float dx, float lowScroll, float highScroll) {
        return follow(startScroll, dx, lowScroll, highScroll, Float.MAX_VALUE);
    }

    /** The most, in dp, the row shows beyond the neighbouring window's stop, whatever the finger does. */
    public static final float OVERSCROLL_DP = 32f;

    /**
     * {@link #follow(float, float, float, float)} with a hard cap: the offset never goes more than
     * {@code overscrollPx} beyond {@code lowScroll} or {@code highScroll} (nor beyond where the row
     * already stood past them).
     */
    public static float follow(float startScroll, float dx, float lowScroll, float highScroll,
                               float overscrollPx) {
        float low = Math.min(lowScroll, startScroll);
        float high = Math.max(Math.max(highScroll, low), startScroll);
        float s = startScroll - dx;
        if (s < low) return Math.max(low - (low - s) * EDGE_RESISTANCE, low - overscrollPx);
        if (s > high) return Math.min(high + (s - high) * EDGE_RESISTANCE, high + overscrollPx);
        return s;
    }

    /**
     * How long the row's remaining {@code remainingPx} takes to settle, on the focus scroll's
     * {@code fullMs} over {@code fullPx} (one window's travel): the same speed, never under a frame
     * (16 ms) nor over the full time.
     */
    public static long settleMs(float remainingPx, float fullPx, long fullMs) {
        if (fullPx <= 0f) return fullMs;
        float share = Math.min(1f, Math.abs(remainingPx) / fullPx);
        return Math.max(16L, Math.min(fullMs, Math.round(fullMs * share)));
    }

    /** How far a folded row (keyboard up, tabs) follows the finger: the visible terminal only gives. */
    public static final float FOLDED_RESISTANCE = 0.2f;

    /** The most, in dp, a folded row leaves its place: it stays mostly on screen. */
    public static final float FOLDED_MAX_DP = 48f;

    /**
     * The row's offset while a folded row (the other windows hidden behind the one in front) follows
     * a finger that has travelled {@code dx} px: {@link #FOLDED_RESISTANCE} of it, at most
     * {@code maxShiftPx} either way from {@code restScroll}. Never into hidden content.
     */
    public static float followFolded(float restScroll, float dx, float maxShiftPx) {
        return followFolded(restScroll, dx, maxShiftPx, 0f);
    }

    /**
     * {@link #followFolded(float, float, float)} for a claim that found the row {@code startShiftPx}
     * from its rest (a settle still running): it goes on from there, the cap kept.
     */
    public static float followFolded(float restScroll, float dx, float maxShiftPx, float startShiftPx) {
        float shift = Math.max(-maxShiftPx, Math.min(maxShiftPx, startShiftPx - dx * FOLDED_RESISTANCE));
        return restScroll + shift;
    }

    /**
     * The least scroll the drag shows: the scroll of the nearest window left of {@code restScroll}
     * ({@code windowLefts}, the windows' left edges in strip coordinates, ascending, from the window boxes
     * settling uses, never a tile's own edge), clamped to {@code 0..maxScroll}; the rest itself when none.
     */
    public static float lowBound(float restScroll, @NonNull float[] windowLefts, float maxScroll) {
        float best = restScroll;
        boolean found = false;
        for (float left : windowLefts) {
            if (left < restScroll - 1f && (!found || left > best)) {
                best = left;
                found = true;
            }
        }
        return found ? Math.max(0f, Math.min(Math.max(0f, maxScroll), best)) : restScroll;
    }

    /** The most scroll the drag shows: the nearest window right of {@code restScroll}, as {@link #lowBound}. */
    public static float highBound(float restScroll, @NonNull float[] windowLefts, float maxScroll) {
        float best = restScroll;
        boolean found = false;
        for (float left : windowLefts) {
            if (left > restScroll + 1f && (!found || left < best)) {
                best = left;
                found = true;
            }
        }
        return found ? Math.max(0f, Math.min(Math.max(0f, maxScroll), best)) : restScroll;
    }
}
