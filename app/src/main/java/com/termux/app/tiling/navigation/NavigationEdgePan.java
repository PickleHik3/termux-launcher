package com.termux.app.tiling.navigation;

import androidx.annotation.NonNull;

/**
 * A carried window held against the screen's edge moves the view one place that way, but only
 * after a deliberate dwell (#433; spec "Moving around"). The finger stays within {@code bandPx} of
 * one edge for {@code dwellMs} while the dwell fills ({@link #fill}); then {@link #step} answers
 * that edge once and the dwell starts again, so the view stays where it went until the finger
 * dwells again. Leaving the edge, or moving to another one, cancels the dwell. An edge the caller
 * does not allow (the top one when the only place above is Home, an end of the strip) never fills.
 *
 * <p>Pure: the view calls {@link #step} on a short tick while a window is carried.
 */
public final class NavigationEdgePan {

    /** An edge of the screen, or none. */
    public enum Edge { NONE, LEFT, RIGHT, TOP, BOTTOM }

    /** {@code allowed} bit for {@link Edge#LEFT}. */
    public static final int ALLOW_LEFT = 1;
    /** {@code allowed} bit for {@link Edge#RIGHT}. */
    public static final int ALLOW_RIGHT = 2;
    /** {@code allowed} bit for {@link Edge#TOP}. */
    public static final int ALLOW_TOP = 4;
    /** {@code allowed} bit for {@link Edge#BOTTOM}. */
    public static final int ALLOW_BOTTOM = 8;

    private final float mBandPx;
    private final long mDwellMs;
    private Edge mEdge = Edge.NONE;
    private long mEnteredMs;

    public NavigationEdgePan(float bandPx, long dwellMs) {
        mBandPx = bandPx;
        mDwellMs = Math.max(1L, dwellMs);
    }

    /**
     * The allowed edge the finger at ({@code x}, {@code y}) is in on a screen from ({@code left},
     * {@code top}) to ({@code right}, {@code bottom}); in a corner the deeper one.
     */
    @NonNull
    public Edge edgeAt(float x, float y, float left, float top, float right, float bottom, int allowed) {
        if (mBandPx <= 0f) return Edge.NONE;
        float l = left + mBandPx - x;
        float r = x - (right - mBandPx);
        float t = top + mBandPx - y;
        float b = y - (bottom - mBandPx);
        Edge best = Edge.NONE;
        float depth = 0f;
        if ((allowed & ALLOW_LEFT) != 0 && l > depth) { best = Edge.LEFT; depth = l; }
        if ((allowed & ALLOW_RIGHT) != 0 && r > depth) { best = Edge.RIGHT; depth = r; }
        if ((allowed & ALLOW_TOP) != 0 && t > depth) { best = Edge.TOP; depth = t; }
        if ((allowed & ALLOW_BOTTOM) != 0 && b > depth) { best = Edge.BOTTOM; }
        return best;
    }

    /**
     * One tick: the edge to move the view toward when its dwell just filled, else
     * {@link Edge#NONE}. Filling goes on from zero after a move.
     */
    @NonNull
    public Edge step(float x, float y, float left, float top, float right, float bottom, int allowed,
                     long nowMs) {
        Edge edge = edgeAt(x, y, left, top, right, bottom, allowed);
        if (edge != mEdge) {
            mEdge = edge;
            mEnteredMs = nowMs;
            return Edge.NONE;
        }
        if (edge == Edge.NONE || nowMs - mEnteredMs < mDwellMs) return Edge.NONE;
        mEnteredMs = nowMs;
        return edge;
    }

    /** The edge the dwell is filling at, or {@link Edge#NONE}. */
    @NonNull
    public Edge edge() {
        return mEdge;
    }

    /** How full the dwell is at {@code nowMs}, 0 to 1; 0 away from every edge. */
    public float fill(long nowMs) {
        if (mEdge == Edge.NONE) return 0f;
        return Math.max(0f, Math.min(1f, (nowMs - mEnteredMs) / (float) mDwellMs));
    }

    /** The carry ended: the next time at an edge waits its dwell again. */
    public void reset() {
        mEdge = Edge.NONE;
    }
}
