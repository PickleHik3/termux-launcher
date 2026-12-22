package com.termux.app.tiling.navigation;

import androidx.annotation.NonNull;

/**
 * A carried pane held against an edge of the screen moves the view one place that way, but only
 * after a deliberate dwell (#433; spec "Moving around"). The finger stays in one edge's band for
 * {@code dwellMs} while the dwell fills ({@link #fill}); then {@link #step} answers that edge once
 * and the dwell starts again, so the view stays where it went until the finger dwells again.
 * Leaving the edge, or moving to another one, cancels the dwell. An edge the caller does not allow
 * (the top one when the only place above is Home, an end of the strip) never fills.
 *
 * <p>The bands lie along the edges of what the person sees (the bars left out) and reach on under the
 * bars, however far the finger goes ({@link #setBars}). An edge whose band the finger was already in
 * when it took the pane ({@link #pickedUpAt}) sleeps until the finger pushes on toward it, or leaves the
 * band and comes back: lifting a pane that stands at an edge is not asking to leave by it.
 *
 * <p>Pure: the view calls {@link #step} on a short tick while a pane is carried.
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

    /** The share of a band that stays inside what the person sees, however deep the bar beyond the edge. */
    static final float LEAST_INSIDE = 0.5f;
    /** The share of a band a finger must push on by to wake an edge it picked up at. */
    static final float WAKE = 0.3f;
    /** The share of a band past its line that still holds the edge the dwell fills at, so a shaky finger does not restart it. */
    static final float HOLD = 0.15f;

    private static final Edge[] EDGES = {Edge.LEFT, Edge.RIGHT, Edge.TOP, Edge.BOTTOM};

    private final float mBandPx;
    private final long mDwellMs;
    private Edge mEdge = Edge.NONE;
    private long mEnteredMs;
    private float mTopBand;
    private float mBottomBand;
    private float mAbove;
    private float mBelow;
    /** By {@link #EDGES}: how deep in the band the finger must be for the edge to wake; 0 for one awake. */
    @NonNull private final float[] mWakeAt = new float[EDGES.length];

    public NavigationEdgePan(float bandPx, long dwellMs) {
        mBandPx = Math.max(0f, bandPx);
        mDwellMs = Math.max(1L, dwellMs);
        mTopBand = mBandPx;
        mBottomBand = mBandPx;
    }

    /**
     * How deep the bars are over the top and under the bottom of what the person sees, px. The finger
     * can go on over them, so that much less of the band stands inside, though never under half of it.
     */
    public void setBars(float abovePx, float belowPx) {
        mAbove = Math.max(0f, abovePx);
        mBelow = Math.max(0f, belowPx);
        mTopBand = Math.max(mBandPx * LEAST_INSIDE, mBandPx - mAbove);
        mBottomBand = Math.max(mBandPx * LEAST_INSIDE, mBandPx - mBelow);
    }

    /** The finger took the pane at ({@code x}, {@code y}): the edges it is at sleep until it asks for them. */
    public void pickedUpAt(float x, float y, float left, float top, float right, float bottom) {
        for (int i = 0; i < EDGES.length; i++) {
            float depth = depth(EDGES[i], x, y, left, top, right, bottom);
            // Never deeper than the finger can go, less a finger's error at the screen's very edge.
            float deepest = reach(EDGES[i]) - mBandPx * WAKE / 4f;
            mWakeAt[i] = depth <= 0f ? 0f
                : Math.max(depth + mBandPx * WAKE / 8f, Math.min(depth + mBandPx * WAKE, deepest));
        }
    }

    /**
     * The allowed edge the finger at ({@code x}, {@code y}) is in on a screen from ({@code left},
     * {@code top}) to ({@code right}, {@code bottom}); in a corner the deeper one. A sleeping edge
     * is none.
     */
    @NonNull
    public Edge edgeAt(float x, float y, float left, float top, float right, float bottom, int allowed) {
        Edge best = Edge.NONE;
        float most = 0f;
        for (int i = 0; i < EDGES.length; i++) {
            Edge edge = EDGES[i];
            if ((allowed & bit(edge)) == 0) continue;
            float depth = depth(edge, x, y, left, top, right, bottom);
            if (mWakeAt[i] > 0f && depth < mWakeAt[i]) continue;
            if (edge == mEdge) depth += mBandPx * HOLD;
            if (depth > most) {
                best = edge;
                most = depth;
            }
        }
        return best;
    }

    /** How far past its band's line the finger is toward {@code edge}, px; 0 or less outside the band. */
    private float depth(@NonNull Edge edge, float x, float y, float left, float top, float right, float bottom) {
        if (mBandPx <= 0f) return 0f;
        switch (edge) {
            case LEFT: return left + mBandPx - x;
            case RIGHT: return x - (right - mBandPx);
            case TOP: return top + mTopBand - y;
            case BOTTOM: return y - (bottom - mBottomBand);
            default: return 0f;
        }
    }

    /** How deep in {@code edge}'s band a finger at the screen's own edge is, px. */
    private float reach(@NonNull Edge edge) {
        return edge == Edge.TOP ? mTopBand + mAbove : edge == Edge.BOTTOM ? mBottomBand + mBelow : mBandPx;
    }

    private static int bit(@NonNull Edge edge) {
        switch (edge) {
            case LEFT: return ALLOW_LEFT;
            case RIGHT: return ALLOW_RIGHT;
            case TOP: return ALLOW_TOP;
            case BOTTOM: return ALLOW_BOTTOM;
            default: return 0;
        }
    }

    /**
     * The finger moved to ({@code x}, {@code y}): a sleeping edge it left, or pushed on toward, is awake
     * from here on. Every move says so, so an edge left between two frames is not missed.
     */
    public void moved(float x, float y, float left, float top, float right, float bottom) {
        for (int i = 0; i < EDGES.length; i++) {
            if (mWakeAt[i] <= 0f) continue;
            float depth = depth(EDGES[i], x, y, left, top, right, bottom);
            if (depth <= 0f || depth >= mWakeAt[i]) mWakeAt[i] = 0f;
        }
    }

    /**
     * One tick: the edge to move the view toward when its dwell just filled, else
     * {@link Edge#NONE}. Filling goes on from zero after a move.
     */
    @NonNull
    public Edge step(float x, float y, float left, float top, float right, float bottom, int allowed,
                     long nowMs) {
        moved(x, y, left, top, right, bottom);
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

    /** The view stands at a new place: the dwell starts again there, whatever it had. */
    public void restart() {
        mEdge = Edge.NONE;
    }

    /** The carry ended: the next time at an edge waits its dwell again, and no edge sleeps. */
    public void reset() {
        mEdge = Edge.NONE;
        java.util.Arrays.fill(mWakeAt, 0f);
    }
}
