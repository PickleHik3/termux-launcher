package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * The CRT's barrel bend over one rect, and its inverse. The shader reads the picture at
 * {@link #source}; whatever is drawn over the pane (the cursor trail, the selection handles) goes
 * where the picture shows, {@link #shown}; a touch goes back through {@link #source}, so a tap lands
 * on the cell under the finger.
 *
 * <p>The bend is pinned at the middle of each edge, where the picture touches its rect, and pulls the
 * corners in, so no cell ever leaves the pane. It is measured on the rect's shorter side and spread
 * over each axis by its own length: a tall pane's rows bow by as many px as its columns do.
 *
 * <p>Pure arithmetic in px.
 */
public final class ScreenBend {

    private ScreenBend() {}

    /** Steps of the inverse's fixed point: under a tenth of a px at the deepest curve. */
    private static final int STEPS = 14;

    /** The bend along an axis {@code length} px long of a rect whose shorter side is {@code shorter}. */
    public static float along(float bend, float shorter, float length) {
        return length > 0f ? Math.max(0f, bend) * Math.min(shorter, length) / length : 0f;
    }

    /** Where the picture shown at ({@code x}, {@code y}) comes from: the shader's own map. */
    public static void source(float bend, @NonNull float[] rect, float x, float y,
                              @NonNull float[] out) {
        float w = rect[2] - rect[0];
        float h = rect[3] - rect[1];
        out[0] = x;
        out[1] = y;
        if (!(bend > 0f) || !(w > 0f) || !(h > 0f)) return;
        float bx = along(bend, Math.min(w, h), w);
        float by = along(bend, Math.min(w, h), h);
        float cx = (x - rect[0]) / w * 2f - 1f;
        float cy = (y - rect[1]) / h * 2f - 1f;
        float r2 = cx * cx + cy * cy;
        out[0] = rect[0] + (cx * (1f + bx * r2) / (1f + bx) + 1f) * 0.5f * w;
        out[1] = rect[1] + (cy * (1f + by * r2) / (1f + by) + 1f) * 0.5f * h;
    }

    /** Where the picture's point ({@code x}, {@code y}) shows: {@link #source}'s inverse. */
    public static void shown(float bend, @NonNull float[] rect, float x, float y,
                             @NonNull float[] out) {
        float w = rect[2] - rect[0];
        float h = rect[3] - rect[1];
        out[0] = x;
        out[1] = y;
        if (!(bend > 0f) || !(w > 0f) || !(h > 0f)) return;
        float bx = along(bend, Math.min(w, h), w);
        float by = along(bend, Math.min(w, h), h);
        float sx = (x - rect[0]) / w * 2f - 1f;
        float sy = (y - rect[1]) / h * 2f - 1f;
        float cx = sx;
        float cy = sy;
        for (int i = 0; i < STEPS; i++) {
            float r2 = cx * cx + cy * cy;
            cx = sx * (1f + bx) / (1f + bx * r2);
            cy = sy * (1f + by) / (1f + by * r2);
        }
        out[0] = rect[0] + (cx + 1f) * 0.5f * w;
        out[1] = rect[1] + (cy + 1f) * 0.5f * h;
    }
}
