package com.termux.app.controlbar.dock.editor;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * Where Arrange's resize bracket stands on the selected item's ring, and the box a press must land
 * in to pull it. The overlay draws the bracket from {@link #vertex} and the Dock's things test a
 * press with {@link #hits}, so what is seen is what is pressed.
 */
final class ArrangeBracket {
    private ArrangeBracket() { }

    /**
     * The bracket's corner point at {@code ring}'s bottom corner (left when {@code rtl}), set into
     * {@code out[0..1]}: in from the edges by the ring's corner and a little more, never more than
     * a third of the ring's size. A ring too narrow to hold the bracket and its {@code armPx} arm in
     * its outer third (a one-cell item, whose glyph fills it) has the bracket just outside its
     * corner instead, {@code insetPx} out, its arms hugging the corner rather than covering the glyph.
     */
    static void vertex(@NonNull RectF ring, float radius, float cornerShare, float insetPx, float armPx,
                       boolean rtl, @NonNull float[] out) {
        if (outside(ring, radius, cornerShare, insetPx, armPx)) {
            out[0] = rtl ? ring.left - insetPx : ring.right + insetPx;
            out[1] = ring.bottom + insetPx;
            return;
        }
        float inset = Math.min(cornerShare * radius + insetPx, ring.width() / 3f);
        out[0] = rtl ? ring.left + inset : ring.right - inset;
        out[1] = ring.bottom - Math.min(inset, ring.height() / 3f);
    }

    /** Whether the bracket stands outside {@code ring}: inside it would reach past the ring's outer third. */
    static boolean outside(@NonNull RectF ring, float radius, float cornerShare, float insetPx, float armPx) {
        return cornerShare * radius + insetPx + armPx > ring.width() / 3f;
    }

    /**
     * Whether ({@code x}, {@code y}) is in the touch box: {@code hitPx} square around the vertex
     * ({@code vx}, {@code vy}), all in one space (the view's own px), reaching inward over the ring only a
     * third of its size so a small item keeps its body. {@code ring} is the ring in that space.
     */
    static boolean hits(@NonNull RectF ring, float vx, float vy, float hitPx, boolean rtl, float x, float y) {
        float half = hitPx / 2f;
        float left = rtl ? vx - half : Math.max(vx - half, ring.right - ring.width() / 3f);
        float right = rtl ? Math.min(vx + half, ring.left + ring.width() / 3f) : vx + half;
        float top = Math.max(vy - half, ring.bottom - ring.height() / 3f);
        float bottom = vy + half;
        return x >= left && x <= right && y >= top && y <= bottom;
    }
}
