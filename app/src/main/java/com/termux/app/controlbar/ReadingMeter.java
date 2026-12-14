package com.termux.app.controlbar;

/**
 * A reading's meter in the status items' wide sizes (the meter line, the ring, the bars): its
 * track's ink and how far a percent fills it. Pure arithmetic in px; the drawer applies the answers.
 */
public final class ReadingMeter {

    private ReadingMeter() {}

    /** A meter's bar thickness, dp. */
    public static final float THICK_DP = 3f;
    /** The empty share of a meter's bar, of 255 of the ink. */
    public static final int TRACK_ALPHA = 64;

    /** How much of a meter's bar a percent fills, px; 0 for an unknown reading. */
    public static float fillPx(float meterPx, int percent) {
        if (percent < 0) return 0f;
        return meterPx * Math.min(100, percent) / 100f;
    }
}
