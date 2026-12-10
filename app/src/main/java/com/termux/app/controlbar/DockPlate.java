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
     * The pinned apps' capsule this one-line plate stands beside, which it is drawn as tall and as
     * round as ({@link #matchApps}); NaN while it stands beside none.
     */
    float appsTop = Float.NaN;
    float appsBottom = Float.NaN;
    float appsCorner = Float.NaN;

    DockPlate(float left, float top, float right, float bottom, int lines, float gapPx) {
        super(left, top, right, bottom);
        this.lines = Math.max(1, lines);
        this.gapPx = gapPx;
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

    /** Whether the plate wears the pinned apps' capsule's height and corner. */
    boolean matchesApps() {
        return lines == 1 && !Float.isNaN(appsTop);
    }
}
