package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.PushedEdge;

/**
 * What cuts a pane on its way in a {@link LandingSlide}, pure: the box its window leaves it where it
 * starts and the one where it ends, each with the air past it, and every one between as far along as
 * the pane. So a pane a push cuts stays cut and dissolved all the way, and one that is whole at both
 * ends is never cut. A box is eight numbers, px on the strip: left, top, right, bottom, then the air
 * past each. An end without one leaves the pane whole there.
 */
final class SlideCut {

    /** How many numbers a box holds. */
    static final int BOX = 8;

    /** The box where the pane starts; null for one that is whole there. */
    @Nullable float[] from;
    /** The box where the pane ends; null for one that is whole there, or while that is not known. */
    @Nullable float[] to;

    /**
     * The box {@code t} (0 to 1) along the way of a pane that goes as {@code way} says (left, top,
     * width, height from 0 and again from 4) and shows at {@code left} to {@code bottom} now, into
     * {@code out}; false when nothing cuts it at either end.
     */
    boolean at(@NonNull float[] way, float t, float left, float top, float right, float bottom, @NonNull float[] out) {
        if (from == null && to == null) return false;
        for (int side = 0; side < 4; side++) {
            float starts = side(way, 0, side);
            float ends = side(way, 4, side);
            float a = from == null ? starts : from[side];
            float b = to == null ? ends : to[side];
            float airA = from == null ? to[4 + side] : from[4 + side];
            float airB = to == null ? from[4 + side] : to[4 + side];
            out[side] = a + (b - a) * t;
            out[4 + side] = airA + (airB - airA) * t;
            // The pane stands on whole px, its box between two: rounding alone cuts nothing.
            boolean cut = from != null && past(side, starts, a, airA) || to != null && past(side, ends, b, airB);
            float now = side == 0 ? left : side == 1 ? top : side == 2 ? right : bottom;
            if (!cut) out[side] = side < 2 ? Math.min(out[side], now) : Math.max(out[side], now);
        }
        return true;
    }

    /** Whether a pane whose {@code side} is at {@code pane} is cut there by a box at {@code box}, {@code air} past it. */
    private static boolean past(int side, float pane, float box, float air) {
        return (side < 2 ? box - air - pane : pane - box - air) > PushedEdge.EPS;
    }

    private static float side(@NonNull float[] way, int at, int side) {
        return side < 2 ? way[at + side] : way[at + side - 2] + way[at + side];
    }
}
