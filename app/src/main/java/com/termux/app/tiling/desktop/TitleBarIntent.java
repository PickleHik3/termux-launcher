package com.termux.app.tiling.desktop;

/**
 * What a finger that moves on a title bar means, pure (docs/architecture/wall-and-workspaces.md): one that
 * sets off at once swipes the screen, one that rests on the bar first picks up what it rests on, the
 * pane or its tab. A mouse points, so its drag picks up at once.
 */
final class TitleBarIntent {

    private TitleBarIntent() {}

    /**
     * How long a finger rests before a drag picks up, ms: longer than a swipe ever stands still at its
     * start, well short of the long press that renames.
     */
    static final long LIFT_MS = 180L;

    /** The share of the touch slop a resting finger may wander. */
    private static final float REST_SHARE = 0.5f;

    /** Whether a finger ({@code dx}, {@code dy}) from its press still rests there. */
    static boolean rests(float dx, float dy, float slopPx) {
        return Math.hypot(dx, dy) <= slopPx * REST_SHARE;
    }

    /** Whether a drag that rested {@code restedMs} first picks up. */
    static boolean lifts(long restedMs, boolean mouse) {
        return mouse || restedMs >= LIFT_MS;
    }
}
