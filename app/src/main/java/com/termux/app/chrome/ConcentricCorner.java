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

    /**
     * A plate's four corners inside a card of {@code widthPx} by {@code heightPx}, px, into {@code
     * out} as {@link android.graphics.Path#addRoundRect(android.graphics.RectF, float[],
     * android.graphics.Path.Direction)} takes them (top-left, top-right, bottom-right, bottom-left,
     * x then y). A corner within the card's own corner (both its gaps to the two edges meeting there
     * under the card's corner) runs with the card's arc: the card's corner less the larger gap, so
     * the plate's arc keeps at least the smaller gap from the card's edge all along it, held to
     * {@link #MIN_RADIUS_DP} and may pass half the plate's narrower side. Every other corner is
     * {@code ownPx}, half the narrower side at most, and less where a corner beside it took more of
     * the side. Returns whether any corner is not that own corner.
     */
    public static boolean facingPx(float left, float top, float right, float bottom, float widthPx, float heightPx,
                                   float topCornerPx, float bottomCornerPx, float ownPx, float density,
                                   float[] out) {
        return facingPx(left, top, right, bottom, widthPx, heightPx, topCornerPx, topCornerPx,
            bottomCornerPx, bottomCornerPx, ownPx, density, out);
    }

    /**
     * {@link #facingPx(float, float, float, float, float, float, float, float, float, float, float[])}
     * in a card whose four corners may differ (top-left, top-right, bottom-right, bottom-left): a
     * card flush to one side is square on that side.
     */
    public static boolean facingPx(float left, float top, float right, float bottom, float widthPx, float heightPx,
                                   float topLeftPx, float topRightPx, float bottomRightPx, float bottomLeftPx,
                                   float ownPx, float density, float[] out) {
        float side = Math.min(right - left, bottom - top);
        float floor = MIN_RADIUS_DP * density;
        float own = Math.max(0f, Math.min(ownPx, side / 2f));
        float gapRight = widthPx - right;
        float gapBottom = heightPx - bottom;
        out[0] = facing(left, top, topLeftPx, side, floor);
        out[2] = facing(gapRight, top, topRightPx, side, floor);
        out[4] = facing(gapRight, gapBottom, bottomRightPx, side, floor);
        out[6] = facing(left, gapBottom, bottomLeftPx, side, floor);
        float most = 0f;
        for (int i = 0; i < 8; i += 2) most = Math.max(most, out[i]);
        float rest = Math.max(0f, Math.min(own, side - most));
        boolean any = false;
        for (int i = 0; i < 8; i += 2) {
            if (out[i] < 0f) out[i] = rest;
            out[i + 1] = out[i];
            any |= out[i] != own;
        }
        return any;
    }

    /**
     * One corner of {@link #facingPx}: concentric with the card's {@code cardPx} corner at the
     * larger of {@code gapX} and {@code gapY}, or -1 when the corner stands outside the card's.
     */
    private static float facing(float gapX, float gapY, float cardPx, float side, float floor) {
        if (cardPx <= 0f || gapX < 0f || gapY < 0f || gapX >= cardPx || gapY >= cardPx) return -1f;
        return Math.min(Math.max(0f, side - floor), Math.max(cardPx - Math.max(gapX, gapY), floor));
    }
}
