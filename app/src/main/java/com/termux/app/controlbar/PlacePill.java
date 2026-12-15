package com.termux.app.controlbar;

import androidx.annotation.ColorInt;
import androidx.core.graphics.ColorUtils;

/**
 * The place badge's backing (pong round 4, review ruling): a veil under the badge's accent tint,
 * of the reading pill's colour ({@link ReadingPill#backingColor}: the glass halos', blended by the
 * ink's lightness on one continuous curve, so through a crossing it follows the bar's blended ink
 * and never switches), as opaque as it must be for the bar's ink to hold {@code target} over any
 * ground: whatever the wallpaper under the pill is, white or black, and whatever the legibility
 * sampling measured (ADR 0014's shared whole-wallpaper mean says nothing of the bar's ends). On
 * Home 2 the pill stood on pale beige while the bar's ink was solved on a darker mean: 1.45:1.
 *
 * <p>Pure; a few dozen colour sums per ink, so it is worked out when the ink changes, not per draw.
 */
public final class PlacePill {

    private PlacePill() {}

    /** The accent's tint over the backing, of 255. */
    public static final int TINT_ALPHA = 51;

    /**
     * The backing under a badge in {@code ink} with {@code accent}'s tint over it: the reading
     * pill's colour at the least opacity, never less than the reading pill's, at which the ink
     * holds {@code target} on the badge over a white and over a black ground. Opaque when nothing
     * less does.
     */
    @ColorInt
    public static int backingColor(@ColorInt int ink, @ColorInt int accent, double target) {
        int colour = ReadingPill.backingColor(ink) | 0xFF000000;
        int low = ReadingPill.BACKING_ALPHA;
        if (holds(ink, accent, ColorUtils.setAlphaComponent(colour, low), target)) {
            return ColorUtils.setAlphaComponent(colour, low);
        }
        int high = 255;
        // The badge's contrast over the worse ground grows with the backing's opacity: halve.
        while (high - low > 1) {
            int mid = (low + high) >>> 1;
            if (holds(ink, accent, ColorUtils.setAlphaComponent(colour, mid), target)) high = mid;
            else low = mid;
        }
        return ColorUtils.setAlphaComponent(colour, high);
    }

    /** What the badge's words stand on over {@code ground}: the backing, then the accent's tint. */
    @ColorInt
    public static int bodyOver(@ColorInt int ground, @ColorInt int backing, @ColorInt int accent) {
        int under = ColorUtils.compositeColors(backing, ground | 0xFF000000);
        return ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, TINT_ALPHA), under);
    }

    private static boolean holds(int ink, int accent, int backing, double target) {
        int opaque = ink | 0xFF000000;
        return ColorUtils.calculateContrast(opaque, bodyOver(0xFFFFFFFF, backing, accent)) >= target
            && ColorUtils.calculateContrast(opaque, bodyOver(0xFF000000, backing, accent)) >= target;
    }
}
