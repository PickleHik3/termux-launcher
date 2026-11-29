package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * How far apart the status readings stand along a row, pure. On Home the first row has room to
 * spare, so the readings spread out (t = 0); on a Workspace the row is crowded with marks and
 * they stand in today's compact cluster (t = 1). Going Home to a Workspace the bar's own morph
 * progress drives {@code t} from 0 to 1, so the gaps and the pill close up on the same curve as
 * the outline. Nothing here allocates; the drawer reads the answer into one reused array.
 */
public final class ReadingSpread {

    private ReadingSpread() {}

    /** The air between two glyphs, and on each side of the divider, on Home, dp. */
    public static final float HOME_GAP_DP = 10f;
    /** The most of the row's width the Home pill may take; past it the readings stay compact. */
    public static final float HOME_MAX_SHARE = 0.5f;

    /** Indices of {@link #layout}'s output, px from the line's left edge. */
    public static final int CPU_CENTRE = 0;
    public static final int RAM_CENTRE = 1;
    public static final int BATTERY_CENTRE = 2;
    /** The divider's left edge. */
    public static final int DIVIDER_LEFT = 3;
    public static final int WEATHER_LEFT = 4;
    /** The whole line's length. */
    public static final int LINE_WIDTH = 5;
    public static final int SIZE = 6;

    /** {@code t} {@code fraction} of the way from {@code from} to {@code to}. */
    public static float tAt(float from, float to, float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        return from + (to - from) * f;
    }

    /** The gap between two glyphs at {@code t}, dp. */
    public static float gapDp(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return HOME_GAP_DP + (ReadingGlyphLayout.GAP_DP - HOME_GAP_DP) * c;
    }

    /** The line's length at {@code t}: three cells, two gaps, and the weather behind its divider. */
    public static float lineWidthPx(float density, float weatherPx, float t) {
        float gap = gapDp(t) * density;
        float cells = (ReadingGlyphLayout.CPU_CELL_DP + ReadingGlyphLayout.RAM_CELL_DP
            + ReadingGlyphLayout.BATTERY_CELL_DP) * density + 2f * gap;
        if (weatherPx <= 0f) return cells;
        return cells + 2f * gap + ReadingGlyphLayout.DIVIDER_DP * density + weatherPx;
    }

    /**
     * The pill's length at {@code t}: its design length, or the line with {@code padPx} at each
     * end when that is longer. The line always fits inside it.
     */
    public static float pillWidthPx(float designPx, float density, float weatherPx, float t, float padPx) {
        return Math.max(designPx, lineWidthPx(density, weatherPx, t) + 2f * padPx);
    }

    /**
     * Where the Home layout stands at rest: 0 when the Home pill fits its share of the row, else 1
     * (compact), and always 1 off Home.
     */
    public static float restT(boolean home, float homePillPx, float rowPx) {
        return home && homePillPx <= rowPx * HOME_MAX_SHARE ? 0f : 1f;
    }

    /** Writes the cells' places at {@code t} into {@code out} (length {@link #SIZE}), from the line's left edge. */
    public static void layout(@NonNull float[] out, float density, float weatherPx, float t) {
        float gap = gapDp(t) * density;
        float cpu = ReadingGlyphLayout.CPU_CELL_DP * density;
        float ram = ReadingGlyphLayout.RAM_CELL_DP * density;
        float battery = ReadingGlyphLayout.BATTERY_CELL_DP * density;
        out[CPU_CENTRE] = cpu / 2f;
        out[RAM_CENTRE] = cpu + gap + ram / 2f;
        float batteryLeft = cpu + gap + ram + gap;
        out[BATTERY_CENTRE] = batteryLeft + battery / 2f;
        out[DIVIDER_LEFT] = batteryLeft + battery + gap;
        out[WEATHER_LEFT] = out[DIVIDER_LEFT] + ReadingGlyphLayout.DIVIDER_DP * density + gap;
        out[LINE_WIDTH] = lineWidthPx(density, weatherPx, t);
    }
}
