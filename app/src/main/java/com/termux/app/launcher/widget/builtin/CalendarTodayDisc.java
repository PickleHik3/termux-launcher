package com.termux.app.launcher.widget.builtin;

import androidx.annotation.NonNull;

/**
 * The circle behind today's number: centred on the number's drawn ink and sized to contain it,
 * then held clear of the numbers beside it, above and below. Pure, in whatever unit the caller
 * measures in.
 */
final class CalendarTodayDisc {
    /** Breathing room around the ink, as a share of the ink's height. */
    static final float PAD_OF_INK_HEIGHT = 0.3f;

    private CalendarTodayDisc() {}

    /**
     * Writes {@code out = {centreX, centreY, radius}}. The ink is {@code inkW} by {@code inkH}
     * centred on ({@code inkCx}, {@code inkCy}); the numbers around it are as large and stand
     * {@code pitchX} and {@code pitchY} away. The disc is the circle round the ink plus padding,
     * ending at least {@code gap} short of any of them.
     */
    static void fit(float inkCx, float inkCy, float inkW, float inkH, float pitchX, float pitchY,
                    float gap, @NonNull float[] out) {
        float wanted = (float) Math.hypot(inkW, inkH) / 2f + PAD_OF_INK_HEIGHT * inkH;
        float clear = Math.min(pitchX - inkW / 2f, pitchY - inkH / 2f) - gap;
        out[0] = inkCx;
        out[1] = inkCy;
        out[2] = Math.max(0f, Math.min(wanted, clear));
    }

    /**
     * How far down the middle of today's mark goes, wanted at {@code y}: wholly on today's shape,
     * {@code gap} from its foot, or wholly under it where the number leaves no room; never across
     * its edge.
     */
    static float markY(float y, float radius, float inkBottom, float shapeBottom, float gap) {
        if (y - radius >= shapeBottom) return y;
        float on = Math.min(y, shapeBottom - gap - radius);
        return on - radius >= inkBottom ? on : shapeBottom + gap + radius;
    }
}
