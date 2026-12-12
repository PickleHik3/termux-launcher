package com.termux.app.chrome;

/**
 * The one rule for a capsule standing in a card's corner: it keeps the same gap to both edges
 * that meet there, and its corner is the card's less that gap, so the two arcs share a centre.
 */
public final class ConcentricCorner {
    /** The least a capsule's corner is, in dp. */
    public static final float MIN_RADIUS_DP = 4f;

    private ConcentricCorner() {}

    /**
     * A capsule's corner, px: {@code outerCornerPx} less {@code gapPx}, at least {@link
     * #MIN_RADIUS_DP}, at most half {@code capsuleHeightPx}.
     */
    public static float radiusPx(float outerCornerPx, float gapPx, float capsuleHeightPx, float density) {
        float r = Math.max(outerCornerPx - gapPx, MIN_RADIUS_DP * density);
        return Math.min(r, Math.max(0f, capsuleHeightPx / 2f));
    }

    /**
     * The corner of a piece standing inside a card of {@code widthPx} by {@code heightPx}, px:
     * concentric with the card's nearer corner (its top one or its bottom one) at the piece's
     * least gap from the two edges that meet there.
     */
    public static float insidePx(float left, float top, float right, float bottom, float widthPx, float heightPx,
                                 float topCornerPx, float bottomCornerPx, float density) {
        boolean upper = top <= heightPx - bottom;
        float gap = Math.max(0f, Math.min(Math.min(left, widthPx - right), upper ? top : heightPx - bottom));
        return radiusPx(upper ? topCornerPx : bottomCornerPx, gap, Math.min(right - left, bottom - top), density);
    }
}
