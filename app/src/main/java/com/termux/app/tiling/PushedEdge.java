package com.termux.app.tiling;

/**
 * Whether a pane that a push slid partly past its window's left or right edge is cut there, pure.
 * The frame draws a feather and a chevron over each cut side ({@code PaneFrame.drawPushedEdge});
 * a pane that merely ends at the edge, or lies inside its window, is not cut and gets nothing.
 */
public final class PushedEdge {

    /** Slack in px: a pane a pixel past the edge from rounding is not cut. */
    public static final float EPS = 1f;
    /** The feather's reach into the visible part, in dp. */
    public static final float FEATHER_DP = 14f;

    /** Which sides are cut: bit 0 the left, bit 1 the right. */
    public static final int NONE = 0;
    public static final int LEFT = 1;
    public static final int RIGHT = 2;

    private PushedEdge() {}

    /**
     * The sides of the pane {@code left} to {@code right} cut by its window {@code windowLeft} to
     * {@code windowRight} (any one coordinate space, px): {@link #LEFT} when part of it lies left of
     * the window, {@link #RIGHT} when part lies right of it, both for a pane wider than its window.
     */
    public static int sides(float left, float right, float windowLeft, float windowRight) {
        int out = NONE;
        if (windowLeft - left > EPS) out |= LEFT;
        if (right - windowRight > EPS) out |= RIGHT;
        return out;
    }

    /** Whether the visible {@code visibleWidth} px is wide enough to wear a feather at each cut side. */
    public static boolean fits(float visibleWidth, int sides, float featherPx) {
        int n = ((sides & LEFT) != 0 ? 1 : 0) + ((sides & RIGHT) != 0 ? 1 : 0);
        return n > 0 && visibleWidth >= n * featherPx * 2f;
    }

    /**
     * Whether the frame draws its mark again: when the cut sides change, or a side stays cut and
     * the visible edge moved under it ({@code edgeMoved}), as it does through a gap drag or the
     * keyboard rising, which move the frame without drawing it.
     */
    public static boolean redraws(int was, int now, boolean edgeMoved) {
        return was != now || (now != NONE && edgeMoved);
    }
}
