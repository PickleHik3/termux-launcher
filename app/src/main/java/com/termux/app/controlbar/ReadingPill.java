package com.termux.app.controlbar;

import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.GlassInk;

/**
 * The backing under a status reading and the bolt's colour over the battery: pure arithmetic
 * over the ink. The place badge and the capsules wear the same backing.
 */
public final class ReadingPill {

    private ReadingPill() {}

    /** The backing's opacity under the reading, of 255: the capsule glass's tint ({@link CapsuleLook}). */
    public static final int BACKING_ALPHA = CapsuleLook.TINT_ALPHA;

    /**
     * The charging bolt's colour over the battery's {@code fill}: whichever of {@code ink} and the
     * pill's backing (the ink's opposite) stands out more against it. The fill may be translucent;
     * it is measured as it shows, over the opaque backing.
     */
    public static int boltOn(int ink, int fill) {
        int backing = backingColor(ink) | 0xFF000000;
        int shown = ColorUtils.compositeColors(fill, backing);
        return ColorUtils.calculateContrast(backing, shown)
            >= ColorUtils.calculateContrast(ink | 0xFF000000, shown)
            ? backing : ink;
    }

    /**
     * The pill's own backing under a reading in {@code ink} (ARGB): the side away from the ink, a
     * veil that keeps the reading legible where the wallpaper under its end of the bar is unlike
     * the face the bar's ink was chosen on (round 6, emulator 50: the bar's pale ink of the dark
     * theme, chosen on the face of the whole bar, was faint on the bright end the pill stands on,
     * and the pill's own tint, the ink itself, made it fainter still). The glass halos' colours
     * ({@link GlassInk#HALO_DARK} under pale ink, {@link GlassInk#HALO_PALE} under dark), blended
     * by the ink's lightness on one continuous curve: through a page crossing, whose ink blends
     * between the two pages', the backing blends with it and never switches (ADR 0029 section 8).
     */
    public static int backingColor(int ink) {
        float pale = paleShare(ink);
        int out = BACKING_ALPHA << 24;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int under = (GlassInk.HALO_PALE >> shift) & 0xFF;
            int over = (GlassInk.HALO_DARK >> shift) & 0xFF;
            out |= Math.round(under + (over - under) * pale) << shift;
        }
        return out;
    }

    /** The ink's lightness L* (0 to 100) below which it counts wholly dark, and above which wholly pale. */
    private static final double DARK_INK_LSTAR = 30d;
    private static final double PALE_INK_LSTAR = 70d;

    /**
     * How pale {@code ink} is, 0 (dark ink) to 1 (pale ink): its lightness between
     * {@link #DARK_INK_LSTAR} and {@link #PALE_INK_LSTAR}, eased at both ends so the theme's
     * own inks take the halos exactly.
     */
    static float paleShare(int ink) {
        double y = luminance(ink);
        double lstar = y <= 216d / 24389d ? y * 24389d / 27d : 116d * Math.cbrt(y) - 16d;
        double t = Math.max(0d, Math.min(1d, (lstar - DARK_INK_LSTAR) / (PALE_INK_LSTAR - DARK_INK_LSTAR)));
        return (float) (t * t * (3d - 2d * t));
    }

    /** The relative luminance of {@code color}'s RGB (WCAG), 0 to 1. */
    static double luminance(int color) {
        return 0.2126d * linear((color >> 16) & 0xFF) + 0.7152d * linear((color >> 8) & 0xFF)
            + 0.0722d * linear(color & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255d;
        return c <= 0.03928d ? c / 12.92d : Math.pow((c + 0.055d) / 1.055d, 2.4d);
    }
}
