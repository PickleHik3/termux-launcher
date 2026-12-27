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

    /** The plate of Now playing's own, with its scrolling title in no group, and that it is not drawn while nothing plays. */
    boolean player;
    boolean away;

    /** Whether a Dock tool stands on it: an action's icon beside one goes without a cap, as the tool does. */
    boolean holdsTool;

    /**
     * Whether it is a display down a rail on a CRT's case: it fills its column but for half a gap at
     * each side, so displays stand as far apart sideways as they do down the rail.
     */
    boolean fillsColumn;

    /**
     * The pinned apps' capsule this one-line plate stands beside, which it is drawn as tall and as
     * round as ({@link #matchApps}), as the room it keeps from the plate's own edges, so that it
     * goes where the plate goes; NaN while it stands beside none.
     */
    private float appsInTop = Float.NaN;
    private float appsInBottom = Float.NaN;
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
        appsInTop = top - this.top;
        appsInBottom = this.bottom - bottom;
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

    /**
     * What an item keeps from its own edge to stand {@code padPx} in from the plate's end, when its
     * edge stands {@code pastPx} past that end (negative: short of it). The group at the row's end
     * has a plate that stops short of its last cell by the row's air, so an edge past the end counts.
     */
    static float padAtEnd(float pastPx, float padPx) {
        return pastPx > -END_SLOP_PX ? padPx + Math.max(0f, pastPx) : 0f;
    }

    /** How near a plate's end an item's edge is at it. */
    private static final float END_SLOP_PX = 0.5f;

    /** How much of a plate's corner an item at its end keeps clear ({@link #endPadPx}). */
    static final float END_PAD_OF_CORNER = 0.5f;

    /** The top of the capsule it is drawn as beside the apps, wherever it is now. */
    float appsTop() {
        return top + appsInTop;
    }

    /** The bottom of the capsule it is drawn as beside the apps, wherever it is now. */
    float appsBottom() {
        return bottom - appsInBottom;
    }

    /** Whether the plate wears the pinned apps' capsule's height and corner. */
    boolean matchesApps() {
        return lines == 1 && !down && !Float.isNaN(appsInTop);
    }
}
