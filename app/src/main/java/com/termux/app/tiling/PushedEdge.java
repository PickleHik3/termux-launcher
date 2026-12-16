package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * Where a pane that a push slid past its window's edge dissolves, pure. Each side the window cuts
 * fades the pane (glass, text and rim together) to clear, over a reach that grows with the cut, up
 * to {@link #REACH_DP} past the window's edge: the fade stays where the edge is while the pane moves
 * under it ({@link PushedEdgeFade} draws it). Sideways it is clear at the window's edge; at the top
 * and bottom the pane goes on under the room's air and is clear at the top bar's edge and the Dock's
 * (or the keyboard's), the reach growing by that air. A pane that merely ends at the edge, or lies
 * inside its window, is not cut and does not fade; window swipes move the window with the pane, so
 * they never cut it.
 */
public final class PushedEdge {

    /** Slack in px: a pane a pixel past the edge from rounding is not cut. */
    public static final float EPS = 1f;
    /** The longest fade past the window's own edge, in dp: as much of a pushed pane as stays in view ({@link Windows#KEEP_VISIBLE_DP}). */
    public static final float REACH_DP = Windows.KEEP_VISIBLE_DP;

    /** Which sides are cut, as bits. */
    public static final int NONE = 0;
    public static final int LEFT = 1;
    public static final int TOP = 2;
    public static final int RIGHT = 4;
    public static final int BOTTOM = 8;

    /** The sides in the order {@link #cuts} and {@link #reaches} index them. */
    static final int[] SIDES = {LEFT, TOP, RIGHT, BOTTOM};

    /**
     * How much of the pane shows at each stop of the fade, from the edge in ({@link #AT}): clear at
     * the edge, whole at the reach, on a smooth curve (the design's, smoothstep at quarters).
     */
    static final float[] KEEP = {0f, 0.15625f, 0.5f, 0.84375f, 1f};
    /** Where each {@link #KEEP} stop stands, as a share of the reach. */
    static final float[] AT = {0f, 0.25f, 0.5f, 0.75f, 1f};

    private PushedEdge() {}

    /**
     * As {@link #cuts(float, float, float, float, float, float, float, float, float, float, float[])}
     * with no air above or below the window.
     */
    public static int cuts(float left, float top, float right, float bottom,
                           float windowLeft, float windowTop, float windowRight, float windowBottom,
                           @NonNull float[] out) {
        return cuts(left, top, right, bottom, windowLeft, windowTop, windowRight, windowBottom, 0f, 0f, out);
    }

    /**
     * How far the pane {@code left..right} x {@code top..bottom} reaches past each side of its window,
     * the window's top and bottom carried out over the room's air ({@code airTop} above, {@code
     * airBottom} below: up to the top bar's edge and down to the Dock's, or the keyboard's): a pane
     * pushed past the window's top or bottom goes on under the air and dissolves at the bar or the
     * Dock, leaving no band of bare wallpaper between. Sideways a window meets its neighbour, so its
     * edge stays. Same as {@link #cuts(float, float, float, float, float, float, float, float, float[])}
     * otherwise; the clip is the same box.
     */
    public static int cuts(float left, float top, float right, float bottom,
                           float windowLeft, float windowTop, float windowRight, float windowBottom,
                           float airTop, float airBottom, @NonNull float[] out) {
        return cutsPast(left, top, right, bottom, windowLeft, windowTop - Math.max(0f, airTop), windowRight,
            windowBottom + Math.max(0f, airBottom), out);
    }

    /**
     * How far the pane {@code left..right} x {@code top..bottom} reaches past each side of its window
     * {@code windowLeft..windowRight} x {@code windowTop..windowBottom} (any one coordinate space,
     * px), into {@code out} in {@link #SIDES} order; 0 for a side within {@link #EPS}. Answers the
     * cut sides' bits.
     */
    private static int cutsPast(float left, float top, float right, float bottom,
                                float windowLeft, float windowTop, float windowRight, float windowBottom,
                                @NonNull float[] out) {
        out[0] = past(windowLeft - left);
        out[1] = past(windowTop - top);
        out[2] = past(right - windowRight);
        out[3] = past(bottom - windowBottom);
        int sides = NONE;
        for (int i = 0; i < 4; i++) if (out[i] > 0f) sides |= SIDES[i];
        return sides;
    }

    private static float past(float by) {
        return by > EPS ? by : 0f;
    }

    /** As {@link #reaches(float[], float, float, float, float, float, float[])} with no air. */
    public static boolean reaches(@NonNull float[] cuts, float shownWidth, float shownHeight, float maxPx,
                                  @NonNull float[] out) {
        return reaches(cuts, shownWidth, shownHeight, maxPx, 0f, 0f, out);
    }

    /**
     * Each cut side's fade reach, in px, into {@code out} in {@link #SIDES} order: as long as the
     * cut ({@code cuts}), at most {@code maxPx} past the window's own edge (so a top or bottom side
     * also fades over the air {@code airTop} or {@code airBottom} it shows under, as {@link #cuts}
     * carries it), and at most what shows across it ({@code shownWidth} for the left and right,
     * {@code shownHeight} for the top and bottom); half of that when the facing side is cut too, so
     * two facing fades never cross. Answers whether any side fades.
     */
    public static boolean reaches(@NonNull float[] cuts, float shownWidth, float shownHeight, float maxPx,
                                  float airTop, float airBottom, @NonNull float[] out) {
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            float across = i % 2 == 0 ? shownWidth : shownHeight;
            float room = cuts[(i + 2) % 4] > 0f ? across / 2f : across;
            float air = i == 1 ? Math.max(0f, airTop) : i == 3 ? Math.max(0f, airBottom) : 0f;
            float reach = Math.max(0f, Math.min(cuts[i], Math.min(maxPx + air, room)));
            out[i] = reach;
            if (reach > 0f) any = true;
        }
        return any;
    }

    /**
     * The focus halo's room {@code room} (left, top, right, bottom) taken back on each side by its
     * fade reach ({@code reach}, {@link #SIDES} order), so the halo's rings on a cut side's
     * neighbours end where the fade starts and never outline what faded to clear. Answers false,
     * the room left as it is, when facing fades meet and no room is left.
     */
    public static boolean haloRoom(@NonNull float[] room, @NonNull float[] reach) {
        float left = room[0] + reach[0];
        float top = room[1] + reach[1];
        float right = room[2] - reach[2];
        float bottom = room[3] - reach[3];
        if (left >= right || top >= bottom) return false;
        room[0] = left;
        room[1] = top;
        room[2] = right;
        room[3] = bottom;
        return true;
    }

    /**
     * Whether the frame draws its fade again: when the cut sides change, or a side stays cut and
     * the visible edge or the reach moved ({@code moved}), as they do through a push, a gap drag or
     * the keyboard rising, which move the frame without drawing it.
     */
    public static boolean redraws(int was, int now, boolean moved) {
        return was != now || (now != NONE && moved);
    }
}
