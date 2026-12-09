package com.termux.app.controlbar;

import android.graphics.RectF;

/**
 * A group's plate as placed: the rectangle of its cells, and how many lines it covers, so that it
 * is drawn as tall as its buttons' caps on its first and last line, not as its whole cells.
 */
final class DockPlate extends RectF {
    final int lines;
    final float gapPx;

    DockPlate(float left, float top, float right, float bottom, int lines, float gapPx) {
        super(left, top, right, bottom);
        this.lines = Math.max(1, lines);
        this.gapPx = gapPx;
    }
}
