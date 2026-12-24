package com.termux.app.controlbar;

/**
 * The status popover's line (#494), pure: where each sample stands in a box, and the range a set of
 * samples is drawn over. The view joins the points; nothing here allocates.
 */
public final class Sparkline {

    private Sparkline() {}

    /**
     * Writes {@code count} samples as x, y pairs into {@code out} (at least {@code 2 * count} long),
     * spaced evenly from the box's left to its right, {@code lo} at the bottom and {@code hi} at the
     * top; values outside are held at the edge. One sample is a flat line across the box (two points).
     * The number of points written.
     */
    public static int points(float[] values, int count, float lo, float hi, float width, float height,
                             float[] out) {
        if (count <= 0) return 0;
        float span = hi - lo;
        if (count == 1) {
            float y = yOf(values[0], lo, span, height);
            out[0] = 0f;
            out[1] = y;
            out[2] = width;
            out[3] = y;
            return 2;
        }
        float step = width / (count - 1);
        for (int i = 0; i < count; i++) {
            out[2 * i] = i * step;
            out[2 * i + 1] = yOf(values[i], lo, span, height);
        }
        return count;
    }

    private static float yOf(float value, float lo, float span, float height) {
        if (span <= 0f) return height / 2f;
        float t = Math.max(0f, Math.min(1f, (value - lo) / span));
        return height - t * height;
    }
}
