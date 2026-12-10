package com.termux.app.controlbar;

/**
 * The Minimal look's meter: a thin {@link #METER_DP} bar under a small caption, the processor's,
 * memory's or graphics' share filled. Pure arithmetic in px; the drawer applies the answers.
 */
public final class CalmStatusLayout {

    private CalmStatusLayout() {}

    /** A meter's bar: its length and thickness, dp. */
    public static final float METER_DP = 22f;
    public static final float METER_THICK_DP = 3f;
    /** The air between the caption's baseline box and the bar, dp. */
    public static final float CAPTION_GAP_DP = 2f;
    /** The caption's size, sp. */
    public static final float CAPTION_SP = 9f;
    /** The empty share of a meter's bar, of 255 of the ink. */
    public static final int TRACK_ALPHA = 64;

    /** How much of a meter's bar a percent fills, px; 0 for an unknown reading. */
    public static float fillPx(float meterPx, int percent) {
        if (percent < 0) return 0f;
        return meterPx * Math.min(100, percent) / 100f;
    }
}
