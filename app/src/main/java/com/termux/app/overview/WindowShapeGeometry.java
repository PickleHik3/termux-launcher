package com.termux.app.overview;

import androidx.annotation.NonNull;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.TilingStack;

/**
 * Where a window's panes stand in Overview's picture of it, and which pane a finger is on: the
 * window's own split ({@link Windows.Shape}), fitted inside a box at its own aspect and centred. The
 * picture and the touch read this one answer, so the pane drawn is the pane held. A window of more
 * than {@link #MAX_PANES} panes is not drawn pane by pane: it shows its count, and no pane of it
 * is held from Overview.
 */
public final class WindowShapeGeometry {

    /** The most panes Overview draws a window with. */
    public static final int MAX_PANES = 3;

    private WindowShapeGeometry() { }

    /** Whether {@code shape} is drawn pane by pane (and its panes can be held). */
    public static boolean drawn(@NonNull Windows.Shape shape) {
        return shape.ids.length >= 1 && shape.ids.length <= MAX_PANES;
    }

    /**
     * Fills {@code out} (four per pane, left top right bottom, in {@code shape.ids} order) with the
     * panes of {@code shape} fitted in a {@code width} by {@code height} box, each inset by half of
     * {@code gap} so neighbours stand {@code gap} apart. {@code out} holds at least four per pane.
     */
    public static void fit(@NonNull Windows.Shape shape, float width, float height, float gap, @NonNull float[] out) {
        float aspect = shape.aspect > 0f ? shape.aspect : 1f;
        float w = width;
        float h = w / aspect;
        if (h > height) {
            h = height;
            w = h * aspect;
        }
        float left = (width - w) / 2f;
        float top = (height - h) / 2f;
        float half = gap / 2f;
        for (int i = 0; i < shape.ids.length && i * 4 + 3 < shape.panes.length; i++) {
            out[i * 4] = left + shape.panes[i * 4] * w + half;
            out[i * 4 + 1] = top + shape.panes[i * 4 + 1] * h + half;
            out[i * 4 + 2] = left + shape.panes[i * 4 + 2] * w - half;
            out[i * 4 + 3] = top + shape.panes[i * 4 + 3] * h - half;
        }
    }

    /**
     * The pane of {@code shape} at ({@code x}, {@code y}) in a {@code width} by {@code height} box,
     * the gaps counting for the nearest pane; {@link TilingStack#NO_PANE} outside the window, or
     * for a window not drawn pane by pane.
     */
    public static long paneAt(@NonNull Windows.Shape shape, float width, float height, float x, float y) {
        if (!drawn(shape)) return TilingStack.NO_PANE;
        float[] rects = new float[shape.ids.length * 4];
        fit(shape, width, height, 0f, rects);
        for (int i = 0; i < shape.ids.length; i++) {
            if (x >= rects[i * 4] && x <= rects[i * 4 + 2] && y >= rects[i * 4 + 1] && y <= rects[i * 4 + 3]) {
                return shape.ids[i];
            }
        }
        return TilingStack.NO_PANE;
    }
}
