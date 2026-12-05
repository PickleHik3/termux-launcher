package com.termux.app.tiling.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * Where a pan in navigation mode comes to rest (#433; spec "Moving around": letting go settles on
 * the nearest window). The view lists every window it can show, and every place with no window
 * (Home, an empty Workspace) as a whole, each where it stands on screen at the lift; the nearest
 * to the view's centre wins, across places: the one holding the centre, else the one with the
 * nearest edge, and between two that hold it the one whose middle is nearer.
 *
 * <p>Pure: no Android views.
 */
public final class NavigationSettle {

    private NavigationSettle() {}

    /** A candidate that is a place, not a window. */
    public static final long NO_WINDOW = -1L;

    /** A window, or a place with none, where it stands on screen, in px. */
    public static final class Candidate {
        /** Its place's level: Home 0, Workspace n n. */
        public final int level;
        /** The window, or {@link #NO_WINDOW} for the place itself. */
        public final long windowId;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Candidate(int level, long windowId, float left, float top, float right, float bottom) {
            this.level = level;
            this.windowId = windowId;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        /**
         * This candidate cut to the sideways span {@code viewLeft}..{@code viewRight} its place
         * shows through (a Workspace's viewport), or null when none of it shows. Beside, a
         * neighbour Workspace scrolled on its own leaves bays standing outside its viewport, which
         * must not count as on screen.
         */
        @androidx.annotation.Nullable
        public Candidate clippedTo(float viewLeft, float viewRight) {
            float l = Math.max(left, viewLeft);
            float r = Math.min(right, viewRight);
            return r > l ? new Candidate(level, windowId, l, top, r, bottom) : null;
        }
    }

    /** Where the view settles: a place, and the window in it to focus ({@link #NO_WINDOW} for none). */
    public static final class Target {
        public final int level;
        public final long windowId;

        Target(int level, long windowId) {
            this.level = level;
            this.windowId = windowId;
        }
    }

    /**
     * How fast a finger lets go, in dp per second along its main axis, for the pan to count as a
     * flick: below it the place where the view stands decides; at or above it the flick does.
     */
    public static final float FLICK_DP_PER_SEC = 400f;

    /**
     * Where a pan let go at the finger's velocity ({@code vx}, {@code vy}, px per second) comes to
     * rest, the view's centre at ({@code x}, {@code y}), {@code density} px per dp. A slow lift
     * settles on the {@link #nearest} candidate. A flick ({@link #FLICK_DP_PER_SEC} or faster along
     * its main axis) goes one step the way it throws the view, even short of halfway: the nearest
     * candidate whose middle lies past the centre on that side (the stack follows the finger, so a
     * flick up shows what is below). The one the pan began on has its middle behind the centre, so
     * it is passed over; one already past halfway is still the nearest, so a flick never skips two.
     * With nothing on that side, the nearest. Null when there is no candidate.
     */
    @Nullable
    public static Target settle(@NonNull List<Candidate> candidates, float x, float y, float vx, float vy,
                                float density) {
        float flick = FLICK_DP_PER_SEC * Math.max(0f, density);
        boolean horizontal = Math.abs(vx) >= Math.abs(vy);
        float speed = horizontal ? vx : vy;
        if (flick <= 0f || Float.isNaN(speed) || Math.abs(speed) < flick) return nearest(candidates, x, y);
        // The view moves against the finger: a finger thrown toward smaller x shows what lies right.
        float way = speed < 0f ? 1f : -1f;
        Candidate best = null;
        float bestEdge = Float.MAX_VALUE;
        float bestMiddle = Float.MAX_VALUE;
        for (Candidate c : candidates) {
            float middleAlong = horizontal ? (c.left + c.right) / 2f - x : (c.top + c.bottom) / 2f - y;
            if (middleAlong * way <= 0f) continue;
            float edge = edge(c, x, y);
            float middle = middle(c, x, y);
            if (best == null || edge < bestEdge || (edge == bestEdge && middle < bestMiddle)) {
                best = c;
                bestEdge = edge;
                bestMiddle = middle;
            }
        }
        return best == null ? nearest(candidates, x, y) : new Target(best.level, best.windowId);
    }

    private static float edge(@NonNull Candidate c, float x, float y) {
        float dx = Math.max(0f, Math.max(c.left - x, x - c.right));
        float dy = Math.max(0f, Math.max(c.top - y, y - c.bottom));
        return dx * dx + dy * dy;
    }

    private static float middle(@NonNull Candidate c, float x, float y) {
        float mx = (c.left + c.right) / 2f - x;
        float my = (c.top + c.bottom) / 2f - y;
        return mx * mx + my * my;
    }

    /** The candidate nearest ({@code x}, {@code y}), the view's centre; null when there is none. */
    @Nullable
    public static Target nearest(@NonNull List<Candidate> candidates, float x, float y) {
        Candidate best = null;
        float bestEdge = Float.MAX_VALUE;
        float bestMiddle = Float.MAX_VALUE;
        for (Candidate c : candidates) {
            float dx = Math.max(0f, Math.max(c.left - x, x - c.right));
            float dy = Math.max(0f, Math.max(c.top - y, y - c.bottom));
            float edge = dx * dx + dy * dy;
            float mx = (c.left + c.right) / 2f - x;
            float my = (c.top + c.bottom) / 2f - y;
            float middle = mx * mx + my * my;
            if (best == null || edge < bestEdge || (edge == bestEdge && middle < bestMiddle)) {
                best = c;
                bestEdge = edge;
                bestMiddle = middle;
            }
        }
        return best == null ? null : new Target(best.level, best.windowId);
    }
}
