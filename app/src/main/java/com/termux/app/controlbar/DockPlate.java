package com.termux.app.controlbar;

import android.graphics.RectF;

/**
 * A group's plate as placed: the rectangle of its cells, and how many lines it covers, so that it
 * is drawn as tall as its buttons' caps on its first and last line, not as its whole cells.
 */
final class DockPlate extends RectF {
    final int lines;
    final float gapPx;
    /**
     * Whether the plate stands down a rail: its lines side by side across its width and its length
     * from top to bottom, so its breadth is its width, not its height.
     */
    final boolean down;

    /**
     * The pinned apps' capsule this one-line plate stands beside, which it is drawn as tall and as
     * round as ({@link #matchApps}); NaN while it stands beside none.
     */
    float appsTop = Float.NaN;
    float appsBottom = Float.NaN;
    float appsCorner = Float.NaN;
    /**
     * The corner every piece in the bar wears (ControlBarPlacement#pieceCornerPx), set by the view
     * when the bar is placed or its corner set; NaN before, when the plate is a capsule.
     */
    float cornerPx = Float.NaN;

    DockPlate(float left, float top, float right, float bottom, int lines, float gapPx) {
        this(left, top, right, bottom, lines, gapPx, false);
    }

    DockPlate(float left, float top, float right, float bottom, int lines, float gapPx, boolean down) {
        super(left, top, right, bottom);
        this.lines = Math.max(1, lines);
        this.gapPx = gapPx;
        this.down = down;
    }

    /**
     * This plate stands on the line of the pinned apps, whose capsule runs from {@code top} to
     * {@code bottom} with {@code corner}: two capsules side by side wear one height and one corner.
     */
    void matchApps(float top, float bottom, float corner) {
        appsTop = top;
        appsBottom = bottom;
        appsCorner = corner;
    }

    /**
     * The room an item's drawing keeps from a plate's round end, px, for a plate of
     * {@code cornerPx} corner: half the corner, so a glyph or a number at the group's start or end
     * clears the curve by about what it keeps from the plate's top and bottom.
     */
    static float endPadPx(float cornerPx) {
        return Math.max(0f, cornerPx) * END_PAD_OF_CORNER;
    }

    /** How much of a plate's corner an item at its end keeps clear ({@link #endPadPx}). */
    static final float END_PAD_OF_CORNER = 0.5f;

    /** Whether the plate wears the pinned apps' capsule's height and corner. */
    boolean matchesApps() {
        return lines == 1 && !down && !Float.isNaN(appsTop);
    }
}
