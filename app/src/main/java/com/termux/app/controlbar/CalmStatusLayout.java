package com.termux.app.controlbar;

/**
 * Where the Calm status pill's parts stand along a row: the processor and memory meters (a thin
 * {@link #METER_DP} bar under a small caption), a hairline divider, the battery's glyph and
 * percent, then the weather's glyph and temperature (or what is playing in its place). A reading
 * that is off takes no room, and the divider stands only between meters and what follows them.
 * Pure arithmetic in px; the drawer applies the answers.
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
    /** The air between two parts, dp; the divider has it on both sides. */
    public static final float GAP_DP = 8f;
    /** The hairline divider, dp. */
    public static final float DIVIDER_DP = 1f;
    /** A glyph (battery, weather, now playing) and the air before its text, dp. */
    public static final float GLYPH_DP = 16f;
    public static final float GLYPH_GAP_DP = 3f;
    /** The empty share of a meter's bar, of 255 of the ink. */
    public static final int TRACK_ALPHA = 64;

    /** Indices into the layout array; each part's left edge, NaN when the part is off. */
    public static final int CPU_LEFT = 0;
    public static final int RAM_LEFT = 1;
    public static final int DIVIDER_LEFT = 2;
    public static final int BATTERY_LEFT = 3;
    public static final int TAIL_LEFT = 4;
    /** The whole line's width. */
    public static final int WIDTH = 5;
    public static final int SIZE = 6;

    /** What a meter reads over its bar: its percent when the Indicators show values, else its caption. */
    public static String caption(boolean values, String caption, String valueText) {
        return values && valueText != null && !valueText.isEmpty() ? valueText : caption;
    }

    /** A glyph with its text after it, px; 0 when there is neither. */
    public static float glyphCellPx(float density, float textPx, boolean glyph) {
        if (!glyph) return 0f;
        return GLYPH_DP * density + (textPx > 0f ? GLYPH_GAP_DP * density + textPx : 0f);
    }

    /**
     * Lays the line out into {@code out} ({@link #SIZE} long): {@code cpu} and {@code ram} say
     * whether each meter is on, {@code batteryPx} and {@code tailPx} are those cells' widths
     * ({@link #glyphCellPx}; 0 when off or empty).
     */
    public static void layout(float[] out, float density, boolean cpu, boolean ram, float batteryPx,
                              float tailPx) {
        float meter = METER_DP * density;
        float gap = GAP_DP * density;
        float x = 0f;
        boolean any = false;
        out[CPU_LEFT] = Float.NaN;
        out[RAM_LEFT] = Float.NaN;
        out[DIVIDER_LEFT] = Float.NaN;
        out[BATTERY_LEFT] = Float.NaN;
        out[TAIL_LEFT] = Float.NaN;
        if (cpu) {
            out[CPU_LEFT] = x;
            x += meter;
            any = true;
        }
        if (ram) {
            if (any) x += gap;
            out[RAM_LEFT] = x;
            x += meter;
            any = true;
        }
        boolean after = batteryPx > 0f || tailPx > 0f;
        if (any && after) {
            x += gap;
            out[DIVIDER_LEFT] = x;
            x += DIVIDER_DP * density + gap;
        }
        if (batteryPx > 0f) {
            out[BATTERY_LEFT] = x;
            x += batteryPx;
            if (tailPx > 0f) x += gap;
        }
        if (tailPx > 0f) {
            out[TAIL_LEFT] = x;
            x += tailPx;
        }
        out[WIDTH] = x;
    }

    /** How much of a meter's bar a percent fills, px; 0 for an unknown reading. */
    public static float fillPx(float meterPx, int percent) {
        if (percent < 0) return 0f;
        return meterPx * Math.min(100, percent) / 100f;
    }
}
