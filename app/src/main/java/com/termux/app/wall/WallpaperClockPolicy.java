package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Where a Layered photo's wallpaper clock sits, how its date line stands under it, the ink it is
 * drawn in by default, and which minute it shows: pure and tested, the one owner every drawer reads
 * (the wallpaper's own view, glass's composed frame and the making screen's preview).
 *
 * <p>The clock is part of the picture: its box is placed inside the home view (ADR 0047), in the
 * coordinates of whatever picture the caller draws, so it is centred on screen on Home page 1 and
 * pans with the background everywhere else. The saved size is the box's width as a share of the
 * home view's; the saved height is where the clock and its date line, taken together, stand, as a
 * share of the home view's height from its top, held so that they never leave it.</p>
 */
public final class WallpaperClockPolicy {

    private WallpaperClockPolicy() {}

    /** The narrowest and widest the clock's box gets, as shares of the home view's width. */
    public static final float SIZE_MIN = 0.35f;
    public static final float SIZE_MAX = 0.95f;
    /** The box's height as a share of its width: room for the time band of every face. */
    public static final float BOX_ASPECT = 0.42f;
    /** The date line's height as a share of the box's height, and the gap above it. */
    public static final float DATE_SHARE = 0.17f;
    public static final float DATE_GAP_SHARE = 0.05f;

    /** {@link #boxesInto}'s slots: the clock's box (left, top, right, bottom)... */
    public static final int CLOCK_LEFT = 0;
    public static final int CLOCK_TOP = 1;
    public static final int CLOCK_RIGHT = 2;
    public static final int CLOCK_BOTTOM = 3;
    /** ...and the date line's, empty (all zero) without one. */
    public static final int DATE_LEFT = 4;
    public static final int DATE_TOP = 5;
    public static final int DATE_RIGHT = 6;
    public static final int DATE_BOTTOM = 7;
    public static final int OUT_SIZE = 8;

    /**
     * The clock's box and its date line's in a picture whose home view is the rectangle given,
     * written into {@code out} ({@link #OUT_SIZE} long). Allocates nothing.
     *
     * @param size   the saved size, 0..1 across {@link #SIZE_MIN}..{@link #SIZE_MAX}
     * @param height the saved height, 0..1 from the home view's top to its bottom
     * @param date   whether a date line stands under the time
     */
    public static void boxesInto(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                 float size, float height, boolean date, @NonNull float[] out) {
        float homeWidth = Math.max(0f, homeRight - homeLeft);
        float homeHeight = Math.max(0f, homeBottom - homeTop);
        float width = homeWidth * widthShare(size);
        float boxHeight = width * BOX_ASPECT;
        float dateHeight = date ? boxHeight * DATE_SHARE : 0f;
        float gap = date ? boxHeight * DATE_GAP_SHARE : 0f;
        float group = Math.min(homeHeight, boxHeight + gap + dateHeight);
        float scale = boxHeight + gap + dateHeight > 0f ? group / (boxHeight + gap + dateHeight) : 0f;
        // A home view too short for the whole group (a landscape screen) shrinks it, aspect kept.
        boxHeight *= scale;
        gap *= scale;
        dateHeight *= scale;
        float clockWidth = width * scale;
        float centreX = homeLeft + homeWidth / 2f;
        float centreY = homeTop + homeHeight * unit(height);
        float top = Math.max(homeTop, Math.min(homeBottom - group, centreY - group / 2f));
        out[CLOCK_LEFT] = centreX - clockWidth / 2f;
        out[CLOCK_TOP] = top;
        out[CLOCK_RIGHT] = centreX + clockWidth / 2f;
        out[CLOCK_BOTTOM] = top + boxHeight;
        if (date && dateHeight > 0f) {
            out[DATE_LEFT] = out[CLOCK_LEFT];
            out[DATE_TOP] = out[CLOCK_BOTTOM] + gap;
            out[DATE_RIGHT] = out[CLOCK_RIGHT];
            out[DATE_BOTTOM] = out[DATE_TOP] + dateHeight;
        } else {
            out[DATE_LEFT] = out[DATE_TOP] = out[DATE_RIGHT] = out[DATE_BOTTOM] = 0f;
        }
    }

    /** The box's width as a share of the home view's for a saved size. */
    public static float widthShare(float size) {
        return SIZE_MIN + (SIZE_MAX - SIZE_MIN) * unit(size);
    }

    // ---- The ink from the photo ----------------------------------------------------------------

    /** How many points across and down {@link #samplePointsInto} measures the photo at. */
    public static final int SAMPLE_COLUMNS = 12;
    public static final int SAMPLE_ROWS = 6;
    public static final int SAMPLE_COUNT = SAMPLE_COLUMNS * SAMPLE_ROWS;

    /**
     * Where the photo is measured under the clock: {@link #SAMPLE_COUNT} points spread evenly over
     * the clock's box, x then y, into {@code out} (twice that long), in the box's coordinates.
     */
    public static void samplePointsInto(float left, float top, float right, float bottom,
                                        @NonNull float[] out) {
        float stepX = (right - left) / SAMPLE_COLUMNS;
        float stepY = (bottom - top) / SAMPLE_ROWS;
        int i = 0;
        for (int row = 0; row < SAMPLE_ROWS; row++) {
            for (int column = 0; column < SAMPLE_COLUMNS; column++) {
                out[i++] = left + stepX * (column + 0.5f);
                out[i++] = top + stepY * (row + 0.5f);
            }
        }
    }

    /** The ink a clock with nothing measured is drawn in: near white. */
    public static final int FALLBACK_INK = 0xFFF4F4F4;
    /** How far the ink moves from the photo's own colour toward white or black. */
    static final float INK_LIFT = 0.88f;
    /** The contrast the default ink keeps against the photo under it (WCAG large text is 3). */
    public static final double MIN_CONTRAST = 4.5d;

    /**
     * The default ink for a clock over {@code count} pixels of the photo (opaque ARGB): the photo's
     * own average colour carried toward white over a dark photo or toward black over a bright one,
     * whichever side reads better, and further until it keeps {@link #MIN_CONTRAST} against that
     * average where it can. {@link #FALLBACK_INK} with nothing to measure.
     */
    public static int inkFrom(@NonNull int[] pixels, int count) {
        int average = averageOf(pixels, count);
        return average == 0 ? FALLBACK_INK : inkOver(average);
    }

    /** The average opaque colour of {@code count} pixels, or 0 with none to measure. */
    public static int averageOf(@NonNull int[] pixels, int count) {
        int n = Math.min(count, pixels.length);
        if (n <= 0) return 0;
        double r = 0, g = 0, b = 0;
        for (int i = 0; i < n; i++) {
            int c = pixels[i];
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
        }
        return 0xFF000000 | ((int) Math.round(r / n) << 16) | ((int) Math.round(g / n) << 8)
            | (int) Math.round(b / n);
    }

    /** How far a face's ground moves from the photo's colour toward the side opposite its ink. */
    static final float GROUND_VEIL = 0.35f;

    /**
     * What a clock face stands on over the photo (the Flip's tiles' fill, the faces' band ground):
     * the photo's average colour under the clock carried {@link #GROUND_VEIL} toward black under a
     * light ink or toward white under a dark one, so the tile reads as the photo seen through a
     * veil. With nothing measured, a near black or near white on the side opposite the ink.
     */
    public static int groundFor(int average, int ink) {
        boolean lightInk = isLightInk(ink | 0xFF000000);
        if (average == 0) return lightInk ? 0xFF1C1C1C : 0xFFE8E8E8;
        return mix(average | 0xFF000000, lightInk ? 0xFF000000 : 0xFFFFFFFF, GROUND_VEIL);
    }

    /** The default ink over a photo whose average colour is {@code average} (opaque). */
    public static int inkOver(int average) {
        double ground = luminance(average);
        boolean light = contrast(1d, ground) >= contrast(0d, ground);
        int target = light ? 0xFFFFFFFF : 0xFF000000;
        float lift = INK_LIFT;
        int ink = mix(average, target, lift);
        while (contrast(luminance(ink), ground) < MIN_CONTRAST && lift < 1f) {
            lift = Math.min(1f, lift + 0.02f);
            ink = mix(average, target, lift);
        }
        return ink;
    }

    /** The relative luminance of an opaque colour, 0..1 (sRGB). */
    public static double luminance(int color) {
        return 0.2126d * linear((color >> 16) & 0xFF) + 0.7152d * linear((color >> 8) & 0xFF)
            + 0.0722d * linear(color & 0xFF);
    }

    /** The contrast ratio of two luminances, 1..21. */
    public static double contrast(double a, double b) {
        double hi = Math.max(a, b);
        double lo = Math.min(a, b);
        return (hi + 0.05d) / (lo + 0.05d);
    }

    /** True when {@code ink} is the light side: what stands behind it reads as dark. */
    public static boolean isLightInk(int ink) {
        return luminance(ink) > 0.18d;
    }

    private static double linear(int channel) {
        double c = channel / 255d;
        return c <= 0.04045d ? c / 12.92d : Math.pow((c + 0.055d) / 1.055d, 2.4d);
    }

    private static int mix(int from, int to, float t) {
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // ---- The minute ----------------------------------------------------------------------------

    private static final long MINUTE_MS = 60_000L;
    /** How long after the minute turns the tick lands, so it never lands a hair before it. */
    public static final long TICK_SLACK_MS = 50L;

    /** How long from {@code wallMs} until the next minute turns, plus {@link #TICK_SLACK_MS}. */
    public static long msToNextMinute(long wallMs) {
        long into = Math.floorMod(wallMs, MINUTE_MS);
        return MINUTE_MS - into + TICK_SLACK_MS;
    }

    /**
     * The clock's part of glass's composed-frame key ({@link LayeredGlassFrame}): 0 with no clock,
     * else a flag and the minute {@code wallMs} falls in (zone offsets are whole minutes, so the
     * UTC minute turns when the shown one does), counted in 15 bits: it repeats after 22 days,
     * long after any frame cut for it has been cut again.
     */
    public static int stamp(boolean clockOn, long wallMs) {
        if (!clockOn) return 0;
        return 0x8000 | (int) (Math.floorDiv(wallMs, MINUTE_MS) & 0x7FFF);
    }

    private static float unit(float value) {
        if (Float.isNaN(value)) return 0.5f;
        return Math.max(0f, Math.min(1f, value));
    }
}
