package com.termux.app.tiling;

import com.termux.app.touch.ScreenDrag;
import com.termux.app.wall.PagePolicy;

/**
 * How far a {@link ScreenDrag} goes and where it lands, pure. A page turn's own rule decides
 * ({@link PagePolicy#turn}): a flick by its way, a slow lift by its distance, a finger turning back
 * past a third of it returns. Only the distance is this class's: a finger that starts near the edge
 * it heads for runs out of screen, so there half the room it has is enough.
 */
public final class ScreenDragPolicy {

    private ScreenDragPolicy() {}

    /** How far a slow drag to the place above or below goes before letting go lands it, dp. */
    public static final float PLACE_COMMIT_DP = 120f;

    /** How far a slow drag to the window beside goes, dp: the row swipe's own ({@link RowSwipePolicy}). */
    public static final float WINDOW_COMMIT_DP = RowSwipePolicy.COMMIT_DP;

    /** The least a drag goes before letting go lands it, dp, however little room it has. */
    public static final float LEAST_COMMIT_DP = 20f;

    /** The share of the room a finger has before the screen's edge that lands a step. */
    static final float ROOM_SHARE = 0.5f;

    /**
     * How far the finger goes before letting go lands a step: {@code fullPx}, or half of {@code roomPx},
     * what is left between where it landed and the screen's edge it heads for, when that is less.
     */
    public static float commitPx(float fullPx, float roomPx, float density) {
        return Math.max(LEAST_COMMIT_DP * density, Math.min(fullPx, Math.max(0f, roomPx) * ROOM_SHARE));
    }

    /** How much further one way than the other a finger goes before its way is clear at the touch slop. */
    static final float CLEAR_RATIO = 1.5f;
    /** At this many slops the longer way is the way, clear or not. */
    static final float SETTLED_SLOPS = 2f;

    /**
     * Whether a finger ({@code dx}, {@code dy}) from its press has a clear way, along the longer of the
     * two: past the touch slop, and not so nearly diagonal that it could still be either.
     */
    public static boolean wayClear(float dx, float dy, float slopPx) {
        double travel = Math.hypot(dx, dy);
        if (travel <= slopPx) return false;
        float more = Math.max(Math.abs(dx), Math.abs(dy));
        float less = Math.min(Math.abs(dx), Math.abs(dy));
        return more >= CLEAR_RATIO * less || travel >= SETTLED_SLOPS * slopPx;
    }

    /** The step a finger let go at {@code travelPx} moving at {@code velocityPx} px/s lands: 1, -1 or 0 to go back. */
    public static int release(float travelPx, float velocityPx, float commitPx, float density) {
        return -PagePolicy.turn(travelPx, velocityPx, commitPx / PagePolicy.COMMIT_FRACTION, density);
    }

    /** The step a finger at {@code travelPx} heads for: 1 when it has gone up or left, -1 down or right, 0 nowhere. */
    public static int heading(float travelPx) {
        return travelPx < 0f ? 1 : travelPx > 0f ? -1 : 0;
    }

    /** How much of the way to landing {@code travelPx} has gone, 0 to 1. */
    public static float share(float travelPx, float commitPx) {
        return commitPx <= 0f ? 1f : Math.min(1f, Math.abs(travelPx) / commitPx);
    }

    /** Whether letting go at {@code travelPx}, still, lands a step. */
    public static boolean lands(float travelPx, float commitPx) {
        return share(travelPx, commitPx) >= 1f;
    }

    /**
     * Where the stack stands off its place, px toward the later ones, with the finger at
     * {@code travelPx} and the stack {@code startPx} off when it was caught: one to one up to the
     * place each side ({@code beforePx}, {@code afterPx}; 0 where none stands), then the row swipe's
     * resistance, {@code overscrollPx} at most.
     */
    public static float placeOffPx(float startPx, float travelPx, float beforePx, float afterPx,
                                   float overscrollPx) {
        return RowSwipePolicy.follow(startPx, travelPx, -Math.max(0f, beforePx), Math.max(0f, afterPx), overscrollPx);
    }
}
