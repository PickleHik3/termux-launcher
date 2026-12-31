package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.PushedEdge;

/**
 * How a pane stands at one moment of a {@link LandingSlide}, pure: its box on the strip, what cuts it there, and
 * all that goes along with it. A slide takes each pane from one stand to another, whoever moves it, and one that is
 * turned back starts from the stand it has. What else is to go along gets its field here and its line in
 * {@link #between}; {@link LandingSlide} says where it ends (aimText) and puts it on the frame (step).
 */
final class PaneStand {

    /** Its box, px on the strip. */
    float left, top, width, height;
    /** How far what it holds is off the place it is laid out at, px. */
    float textX, textY;
    /** How much shows above its shell's grid of the lines that scrolled away, px. */
    float linesAbove;
    /** How near its title bar is to a title line, 0..1. */
    float nearLine;
    /** How much of its title bar shows, 0..1. */
    float barShown;
    /** How far in from their places its title bar's name and pill stand, px. */
    float barInLeft, barInRight;
    /** How far outside it the glass's edge stands, 0..1. */
    float edgeOut;
    /** The room its terminal has short of its top and bottom, px. */
    float roomTop, roomBottom;
    /** The size under which it is see-through, px: 0 for a pane that neither opens nor closes. */
    float solidFrom;
    /** How much of itself is out of sight, 0..1. */
    float hidden;
    /**
     * The box its window leaves it, {@link #CUT} numbers: left, top, right, bottom, px on the strip, then the air
     * past each. Null for a pane that is whole, or while that is not known.
     */
    @Nullable float[] cut;

    /** How many numbers {@link #cut} holds. */
    static final int CUT = 8;

    void box(float left, float top, float width, float height) {
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
    }

    void boxOf(@NonNull PaneStand other) {
        box(other.left, other.top, other.width, other.height);
    }

    /** The box in {@code edges}: left, top, right, bottom. */
    void edges(@NonNull float[] edges) {
        box(edges[0], edges[1], edges[2] - edges[0], edges[3] - edges[1]);
    }

    /** Left, top, right, bottom. */
    @NonNull
    float[] edges() {
        return new float[] {left, top, left + width, top + height};
    }

    void moveBy(float x, float y) {
        left += x;
        top += y;
        if (cut == null) return;
        cut[0] += x;
        cut[1] += y;
        cut[2] += x;
        cut[3] += y;
    }

    /** The stand {@code t} (0 to 1) of the way {@code from} one {@code to} another, but for what cuts it ({@link #cutBetween}). */
    void between(@NonNull PaneStand from, @NonNull PaneStand to, float t) {
        left = mix(from.left, to.left, t);
        top = mix(from.top, to.top, t);
        width = mix(from.width, to.width, t);
        height = mix(from.height, to.height, t);
        textX = mix(from.textX, to.textX, t);
        textY = mix(from.textY, to.textY, t);
        linesAbove = mix(from.linesAbove, to.linesAbove, t);
        nearLine = mix(from.nearLine, to.nearLine, t);
        barShown = mix(from.barShown, to.barShown, t);
        barInLeft = mix(from.barInLeft, to.barInLeft, t);
        barInRight = mix(from.barInRight, to.barInRight, t);
        edgeOut = mix(from.edgeOut, to.edgeOut, t);
        roomTop = mix(from.roomTop, to.roomTop, t);
        roomBottom = mix(from.roomBottom, to.roomBottom, t);
        solidFrom = mix(from.solidFrom, to.solidFrom, t);
        hidden = mix(from.hidden, to.hidden, t);
    }

    /** The stand {@code other} is, but for what cuts it. */
    void of(@NonNull PaneStand other) {
        between(other, other, 0f);
    }

    static float mix(float from, float to, float t) {
        return from + (to - from) * t;
    }

    /**
     * The box that cuts a pane {@code t} of the way {@code from} one stand {@code to} another, where it shows at
     * {@code left} to {@code bottom}, into {@code out}; false when nothing cuts it at either end. So a pane a push
     * cuts stays cut and dissolved all the way, and one that is whole at both ends is never cut.
     */
    static boolean cutBetween(@NonNull PaneStand from, @NonNull PaneStand to, float t,
                              float left, float top, float right, float bottom, @NonNull float[] out) {
        float[] first = from.cut, last = to.cut;
        if (first == null && last == null) return false;
        for (int side = 0; side < 4; side++) {
            float starts = from.edge(side);
            float ends = to.edge(side);
            float a = first == null ? starts : first[side];
            float b = last == null ? ends : last[side];
            float airA = first == null ? last[4 + side] : first[4 + side];
            float airB = last == null ? first[4 + side] : last[4 + side];
            out[side] = mix(a, b, t);
            out[4 + side] = mix(airA, airB, t);
            // The pane stands on whole px, its box between two: rounding alone cuts nothing.
            boolean cut = first != null && past(side, starts, a, airA) || last != null && past(side, ends, b, airB);
            float now = side == 0 ? left : side == 1 ? top : side == 2 ? right : bottom;
            if (!cut) out[side] = side < 2 ? Math.min(out[side], now) : Math.max(out[side], now);
        }
        return true;
    }

    /** Whether a pane whose {@code side} is at {@code pane} is cut there by a box at {@code box}, {@code air} past it. */
    private static boolean past(int side, float pane, float box, float air) {
        return (side < 2 ? box - air - pane : pane - box - air) > PushedEdge.EPS;
    }

    private float edge(int side) {
        return side == 0 ? left : side == 1 ? top : side == 2 ? left + width : top + height;
    }
}
