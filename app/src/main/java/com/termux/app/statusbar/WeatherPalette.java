package com.termux.app.statusbar;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.color.utilities.Hct;
import com.termux.app.theme.SchemeTone;

import java.util.Arrays;

/**
 * The one owner of what colour each part of a weather picture is drawn in: the sun, moon, rain,
 * snow, ice and bolt each have a colour by what they are, and cloud, fog and wind stay neutral.
 * Pure and context free; callers pass the colours of the scheme they already draw in (the
 * launcher's primary and the ink their text is in), never a system palette resource.
 *
 * <p>{@link Mode#FULL} is for a large picture: the seeds are harmonized toward the primary, then
 * set to a fixed tone for the surface's side (light ink means a dark surface) with at least
 * {@link #MIN_CHROMA} of chroma, so they read as themselves on any scheme. {@link Mode#QUIET} is
 * for small sizes: only the sun, moon and bolt are coloured, in the accent, and everything else is
 * the ink. Built on a colour change, never per draw.
 */
public final class WeatherPalette {
    public enum Mode { FULL, QUIET }

    /** What a coloured part is at least as saturated as, in HCT chroma. */
    static final double MIN_CHROMA = 48d;

    private static final int SEED_SUN = 0xFFF5A524;
    private static final int SEED_BOLT = 0xFFF7B500;
    private static final int SEED_RAIN = 0xFF2D7FE0;
    private static final int SEED_SNOW = 0xFF5AA9F0;
    private static final int SEED_ICE = 0xFF3FA3D6;

    /** The tone of each coloured role on a dark surface (light ink) and on a light one. */
    static final double SUN_TONE_DARK = 80d, SUN_TONE_LIGHT = 62d;
    static final double BOLT_TONE_DARK = 82d, BOLT_TONE_LIGHT = 66d;
    static final double RAIN_TONE_DARK = 72d, RAIN_TONE_LIGHT = 45d;
    static final double SNOW_TONE_DARK = 86d, SNOW_TONE_LIGHT = 58d;
    static final double ICE_TONE_DARK = 80d, ICE_TONE_LIGHT = 52d;

    private static final int TEMPERATURE_COLD = 0xFF3D8BEA;
    private static final int TEMPERATURE_WARM = 0xFFF08A24;
    static final double TEMPERATURE_TONE_DARK = 74d, TEMPERATURE_TONE_LIGHT = 52d;

    @NonNull private final int[] mColors = new int[WeatherIcons.ROLE_COUNT];

    private WeatherPalette() { }

    /**
     * The palette for {@code mode}.
     *
     * @param primary the launcher's primary, which FULL harmonizes toward and draws the moon in
     * @param ink the ink the caller draws its text in; the neutral parts, and which side of the
     *     tone scale the surface is on
     * @param accent QUIET's colour for the sun, moon and bolt, put on the ink's side by
     *     {@link WeatherIconDrawable#legibleAccent}
     */
    @NonNull
    public static WeatherPalette of(@NonNull Mode mode, @ColorInt int primary, @ColorInt int ink,
                                    @ColorInt int accent) {
        WeatherPalette palette = new WeatherPalette();
        int[] c = palette.mColors;
        c[WeatherIcons.NEUTRAL] = ink;
        if (mode == Mode.QUIET) {
            int legible = WeatherIconDrawable.legibleAccent(accent, ink);
            c[WeatherIcons.SUN] = legible;
            c[WeatherIcons.MOON] = legible;
            c[WeatherIcons.BOLT] = legible;
            c[WeatherIcons.RAIN] = ink;
            c[WeatherIcons.SNOW] = ink;
            c[WeatherIcons.ICE] = ink;
        } else {
            boolean dark = onDarkSurface(ink);
            c[WeatherIcons.MOON] = primary;
            c[WeatherIcons.SUN] = seed(SEED_SUN, primary, dark ? SUN_TONE_DARK : SUN_TONE_LIGHT);
            c[WeatherIcons.BOLT] = seed(SEED_BOLT, primary, dark ? BOLT_TONE_DARK : BOLT_TONE_LIGHT);
            c[WeatherIcons.RAIN] = seed(SEED_RAIN, primary, dark ? RAIN_TONE_DARK : RAIN_TONE_LIGHT);
            c[WeatherIcons.SNOW] = seed(SEED_SNOW, primary, dark ? SNOW_TONE_DARK : SNOW_TONE_LIGHT);
            c[WeatherIcons.ICE] = seed(SEED_ICE, primary, dark ? ICE_TONE_DARK : ICE_TONE_LIGHT);
        }
        return palette;
    }

    /** A palette that draws every role in {@code color}, for a single-layer icon. */
    @NonNull
    public static WeatherPalette solid(@ColorInt int color) {
        WeatherPalette palette = new WeatherPalette();
        Arrays.fill(palette.mColors, color);
        return palette;
    }

    /** The colour of {@code role} ({@link WeatherIcons#NEUTRAL} and the like). */
    @ColorInt public int color(int role) { return mColors[role]; }

    /**
     * The colour of a temperature on the week's scale: the cold seed at {@code low} to the warm
     * seed at {@code high}, each harmonized toward {@code primary} and set to one tone for the
     * surface's side. Hue goes the short way round, chroma is linear. A week of one temperature
     * (or an unordered pair) is the cold end.
     */
    @ColorInt
    public static int temperature(double t, double weekLow, double weekHigh,
                                  @ColorInt int primary, @ColorInt int ink) {
        double tone = onDarkSurface(ink) ? TEMPERATURE_TONE_DARK : TEMPERATURE_TONE_LIGHT;
        double span = weekHigh - weekLow;
        double at = span > 0d ? Math.max(0d, Math.min(1d, (t - weekLow) / span)) : 0d;
        Hct cold = Hct.fromInt(MaterialColors.harmonize(TEMPERATURE_COLD, primary));
        Hct warm = Hct.fromInt(MaterialColors.harmonize(TEMPERATURE_WARM, primary));
        double turn = ((warm.getHue() - cold.getHue() + 540d) % 360d) - 180d;
        double hue = (cold.getHue() + turn * at + 360d) % 360d;
        double chroma = cold.getChroma() + (warm.getChroma() - cold.getChroma()) * at;
        return Hct.from(hue, chroma, tone).toInt();
    }

    /**
     * The relative luminance of HCT tone {@link WeatherIconDrawable#INK_SIDE_TONE}: tone is L*, so
     * the side of an ink can be told from its luminance without building an HCT colour.
     */
    static final double INK_SIDE_LUMINANCE = Math.pow((WeatherIconDrawable.INK_SIDE_TONE + 16d) / 116d, 3d);

    /**
     * Whether {@code ink} is a light ink, the one rule for which side of the tone scale a
     * palette is built for: tone {@link WeatherIconDrawable#INK_SIDE_TONE} or more. Allocates
     * nothing, so a draw may ask; a caller that keeps a palette rebuilds it when this changes.
     */
    public static boolean lightInk(@ColorInt int ink) {
        return androidx.core.graphics.ColorUtils.calculateLuminance(ink | 0xFF000000)
            >= INK_SIDE_LUMINANCE;
    }

    /** Light ink means a dark surface; the same side {@code WeatherIconDrawable} puts accents on. */
    private static boolean onDarkSurface(@ColorInt int ink) {
        return lightInk(ink);
    }

    @ColorInt
    private static int seed(@ColorInt int seed, @ColorInt int primary, double tone) {
        Hct harmonized = Hct.fromInt(MaterialColors.harmonize(seed, primary));
        return Hct.from(harmonized.getHue(), Math.max(harmonized.getChroma(), MIN_CHROMA), tone)
            .toInt();
    }

    @Override public boolean equals(Object other) {
        return other instanceof WeatherPalette && Arrays.equals(mColors, ((WeatherPalette) other).mColors);
    }

    @Override public int hashCode() { return Arrays.hashCode(mColors); }
}
