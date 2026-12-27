package com.termux.app.chrome;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.PaneRetroStyle;

/**
 * The equipment a screen effect's picture is shown on, as colours: the plastic the Dock, the top
 * row, the keyboard and the panes' cabinets are made of while a CRT is on, its keys and the lamps on
 * them. Pure: one effect on one theme always gives the same case.
 * {@link RetroCaseSkin} draws with it.
 */
public final class RetroCase {

    /** The plastic, its lit top edge and its shaded foot; opaque. */
    @ColorInt public final int bed;
    @ColorInt public final int bedEdge;
    @ColorInt public final int bedFoot;
    /** The recess a row of keys stands in. */
    @ColorInt public final int well;
    /** A key, its lit top edge and its foot. */
    @ColorInt public final int key;
    @ColorInt public final int keyEdge;
    @ColorInt public final int keyFoot;
    /** What is printed on the plastic and on its keys. */
    @ColorInt public final int ink;
    /** A lamp: a tool that is on, the workspace in front, Enter; what is printed on it, and its foot. */
    @ColorInt public final int lit;
    @ColorInt public final int litInk;
    @ColorInt public final int litEdge;
    @ColorInt public final int litFoot;
    /** The dark rim a lamp is set in on light plastic, where its glow alone is nearly the plastic's own; 0 on dark. */
    @ColorInt public final int litRim;
    /** A lamp that is off. */
    @ColorInt public final int unlit;
    /** The dark line where a screen meets its cabinet. */
    @ColorInt public final int seam;
    /** The glass of a small display (the readings), and what glows on it. */
    @ColorInt public final int display;
    @ColorInt public final int displayInk;
    /** Whether the plastic is a light one. */
    public final boolean light;

    /** What is printed on light plastic, and on dark. */
    private static final int PRINT_DARK = 0xFF1B1C1E;
    private static final int PRINT_LIGHT = 0xFFE9EAEC;

    /** The lamps' glass: pale and glowing on dark plastic, deeper on light, where pale is washed out. */
    private static final int AMBER = 0xFFFFB020;
    private static final int AMBER_ON_LIGHT = 0xFFFF9500;
    private static final int GREEN = 0xFF6EF08E;
    private static final int GREEN_ON_LIGHT = 0xFF35D466;

    private RetroCase(@ColorInt int panel, @ColorInt int displayInk, @ColorInt int litOnDark, @ColorInt int litOnLight) {
        bed = panel | 0xFF000000;
        // Whichever print reads better on the plastic.
        light = ColorUtils.calculateContrast(PRINT_DARK, bed) >= ColorUtils.calculateContrast(PRINT_LIGHT, bed);
        bedEdge = towardWhite(bed, light ? 0.70f : 0.14f);
        bedFoot = towardBlack(bed, light ? 0.30f : 0.55f);
        well = towardBlack(bed, light ? 0.13f : 0.42f);
        key = towardWhite(bed, light ? 0.45f : 0.10f);
        keyEdge = towardWhite(key, light ? 0.80f : 0.14f);
        keyFoot = towardBlack(key, light ? 0.34f : 0.55f);
        ink = light ? PRINT_DARK : PRINT_LIGHT;
        lit = (light ? litOnLight : litOnDark) | 0xFF000000;
        litInk = ColorUtils.calculateContrast(0xFF1A1200, lit) >= ColorUtils.calculateContrast(0xFFFFFFFF, lit)
            ? 0xFF1A1200 : 0xFFFFFFFF;
        litEdge = towardWhite(lit, 0.35f);
        litFoot = towardBlack(lit, 0.45f);
        litRim = light ? towardBlack(bed, 0.65f) : 0;
        unlit = light ? towardBlack(bed, 0.3f) : keyEdge;
        seam = towardBlack(bed, light ? 0.55f : 0.75f);
        display = 0xFF070B0A;
        this.displayInk = displayInk | 0xFF000000;
    }

    /**
     * The case for {@code style} in a theme whose raised panels are {@code panel}, or null for an
     * effect that is no television (the TFT, Starfield). The Material CRT lights in
     * {@code materialPrimary}.
     */
    @Nullable
    public static RetroCase of(@NonNull PaneRetroStyle style, @ColorInt int panel,
                               @ColorInt int materialPrimary) {
        switch (style) {
            case CRT:
                return new RetroCase(panel, 0xFF7CF5D8, AMBER, AMBER_ON_LIGHT);
            case CRT_GREEN:
                return new RetroCase(panel, 0xFF8CF0A4, GREEN, GREEN_ON_LIGHT);
            case CRT_AMBER:
                return new RetroCase(panel, 0xFFFFBE5C, AMBER, AMBER_ON_LIGHT);
            case CRT_MATERIAL: {
                float[] phosphor = PaneRetroStyle.materialPhosphor(materialPrimary);
                return new RetroCase(panel, android.graphics.Color.rgb(Math.round(255f * phosphor[0]),
                    Math.round(255f * phosphor[1]), Math.round(255f * phosphor[2])), materialPrimary, materialPrimary);
            }
            default:
                return null;
        }
    }

    /** The least of its plastic the keyboard keeps, at its Opacity's lowest: its bed, and its keys, which carry the letters. */
    private static final float THINNEST_BED = 0.4f;
    private static final float THINNEST_KEY = 0.7f;

    /** How solid the keyboard's bed is at {@code opacityPercent} of its own; whole at 100. */
    public static float keyboardBed(int opacityPercent) {
        return THINNEST_BED + (1f - THINNEST_BED) * Math.max(0, Math.min(100, opacityPercent)) / 100f;
    }

    /** {@link #keyboardBed} for its keys. */
    public static float keyboardKey(int opacityPercent) {
        return THINNEST_KEY + (1f - THINNEST_KEY) * Math.max(0, Math.min(100, opacityPercent)) / 100f;
    }

    @ColorInt
    private static int towardWhite(@ColorInt int colour, float share) {
        return ColorUtils.blendARGB(colour, 0xFFFFFFFF, share);
    }

    @ColorInt
    private static int towardBlack(@ColorInt int colour, float share) {
        return ColorUtils.blendARGB(colour, 0xFF000000, share);
    }

    /** Everything else follows from these three. */
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof RetroCase)) return false;
        RetroCase that = (RetroCase) o;
        return bed == that.bed && lit == that.lit && displayInk == that.displayInk;
    }

    @Override
    public int hashCode() {
        return (bed * 31 + lit) * 31 + displayInk;
    }
}
