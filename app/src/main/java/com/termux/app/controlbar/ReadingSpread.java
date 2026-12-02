package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * How far apart the status readings stand along a row, pure. On Home the first row has room to
 * spare, so the readings spread out (t = 0); on a Workspace the row is crowded with marks and
 * they stand in today's compact cluster (t = 1). Each state's pill stands at its own rest {@code t}
 * and crossfades with its row over the morph ({@link ControlBarCrossfade}). Nothing here
 * allocates; the drawer reads the answer into one reused array.
 */
public final class ReadingSpread {

    private ReadingSpread() {}

    /** The air between two glyphs, and on each side of the divider, on Home, dp. */
    public static final float HOME_GAP_DP = 20f;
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

    /** The gap between two glyphs at {@code t}, dp. */
    public static float gapDp(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return HOME_GAP_DP + (ReadingGlyphLayout.GAP_DP - HOME_GAP_DP) * c;
    }

    /** The line's length at {@code t}: three cells, two gaps, and the weather behind its divider. */
    public static float lineWidthPx(float density, float weatherPx, float t) {
        return lineWidthPx(density, weatherPx, t, 0f);
    }

    /** {@link #lineWidthPx(float, float, float)} with each glyph's cell {@code valuePx} longer for its value ({@link ReadingDetail}). */
    public static float lineWidthPx(float density, float weatherPx, float t, float valuePx) {
        return lineWidthPx(density, weatherPx, t, valuePx, true, true, true);
    }

    /**
     * {@link #lineWidthPx(float, float, float, float)} with only the glyphs switched on
     * ({@code cpu}, {@code ram}, {@code battery}): a glyph that is off takes no room, and the
     * divider stands only between glyphs and the weather.
     */
    public static float lineWidthPx(float density, float weatherPx, float t, float valuePx, boolean cpu,
                                    boolean ram, boolean battery) {
        float gap = gapDp(t) * density;
        int count = 0;
        float cells = 0f;
        if (cpu) {
            cells += ReadingGlyphLayout.CPU_CELL_DP * density + valuePx;
            count++;
        }
        if (ram) {
            cells += ReadingGlyphLayout.RAM_CELL_DP * density + valuePx;
            count++;
        }
        if (battery) {
            cells += ReadingGlyphLayout.BATTERY_CELL_DP * density + valuePx;
            count++;
        }
        if (count > 1) cells += (count - 1) * gap;
        if (weatherPx <= 0f) return cells;
        if (count == 0) return weatherPx;
        return cells + 2f * gap + ReadingGlyphLayout.DIVIDER_DP * density + weatherPx;
    }

    /**
     * The pill's length at {@code t}: its design length, or the line with {@code padPx} at each
     * end when that is longer. The line always fits inside it.
     */
    public static float pillWidthPx(float designPx, float density, float weatherPx, float t, float padPx) {
        return pillWidthPx(designPx, density, weatherPx, t, padPx, 0f);
    }

    /** {@link #pillWidthPx(float, float, float, float, float)} with the values' {@code valuePx} per glyph. */
    public static float pillWidthPx(float designPx, float density, float weatherPx, float t, float padPx,
                                    float valuePx) {
        return pillWidthPx(designPx, density, weatherPx, t, padPx, valuePx, true, true, true);
    }

    /** {@link #pillWidthPx(float, float, float, float, float, float)} with the glyphs {@code glyphs} has on (all without it). */
    public static float pillWidthPx(float designPx, float density, float weatherPx, float t, float padPx,
                                    float valuePx, @androidx.annotation.Nullable ReadingGlyphs glyphs) {
        return glyphs == null ? pillWidthPx(designPx, density, weatherPx, t, padPx, valuePx)
            : pillWidthPx(designPx, density, weatherPx, t, padPx, valuePx, glyphs.cpuOn(), glyphs.ramOn(),
                glyphs.batteryOn());
    }

    /** {@link #pillWidthPx(float, float, float, float, float, float)} with only the glyphs switched on. */
    public static float pillWidthPx(float designPx, float density, float weatherPx, float t, float padPx,
                                    float valuePx, boolean cpu, boolean ram, boolean battery) {
        return Math.max(designPx, lineWidthPx(density, weatherPx, t, valuePx, cpu, ram, battery)
            + 2f * padPx);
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
        layout(out, density, weatherPx, t, 0f);
    }

    /**
     * {@link #layout(float[], float, float, float)} with each glyph's cell {@code valuePx} longer:
     * the glyph keeps the cell's start and its value stands after it.
     */
    public static void layout(@NonNull float[] out, float density, float weatherPx, float t, float valuePx) {
        layout(out, density, weatherPx, t, valuePx, true, true, true);
    }

    /**
     * {@link #layout(float[], float, float, float, float)} with only the glyphs switched on
     * ({@code cpu}, {@code ram}, {@code battery}): an off glyph's centre is NaN and takes no room;
     * with no glyph on, the divider is NaN and the weather starts the line.
     */
    public static void layout(@NonNull float[] out, float density, float weatherPx, float t, float valuePx,
                              boolean cpu, boolean ram, boolean battery) {
        float gap = gapDp(t) * density;
        float x = 0f;
        boolean any = false;
        out[CPU_CENTRE] = Float.NaN;
        out[RAM_CENTRE] = Float.NaN;
        out[BATTERY_CENTRE] = Float.NaN;
        if (cpu) {
            float cell = ReadingGlyphLayout.CPU_CELL_DP * density;
            out[CPU_CENTRE] = x + cell / 2f;
            x += cell + valuePx;
            any = true;
        }
        if (ram) {
            if (any) x += gap;
            float cell = ReadingGlyphLayout.RAM_CELL_DP * density;
            out[RAM_CENTRE] = x + cell / 2f;
            x += cell + valuePx;
            any = true;
        }
        if (battery) {
            if (any) x += gap;
            float cell = ReadingGlyphLayout.BATTERY_CELL_DP * density;
            out[BATTERY_CENTRE] = x + cell / 2f;
            x += cell + valuePx;
            any = true;
        }
        if (any) {
            out[DIVIDER_LEFT] = x + gap;
            out[WEATHER_LEFT] = out[DIVIDER_LEFT] + ReadingGlyphLayout.DIVIDER_DP * density + gap;
        } else {
            out[DIVIDER_LEFT] = Float.NaN;
            out[WEATHER_LEFT] = 0f;
        }
        out[LINE_WIDTH] = lineWidthPx(density, weatherPx, t, valuePx, cpu, ram, battery);
    }
}
