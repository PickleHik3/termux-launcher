package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Where a Layered photo's wallpaper clock sits, how its date line stands under it, the ink it is
 * drawn in by default, and which minute it shows: pure and tested, the one owner every drawer reads
 * (the wallpaper's own view, glass's composed frame and the making screen's preview).
 *
 * <p>The clock is part of the picture: its box is placed inside the home view (ADR 0047), in the
 * coordinates of whatever picture the caller draws, so it stands where it was put on Home page 1
 * and pans with the background everywhere else. The saved size is the box's width as a share of
 * the home view's; the saved height is where the clock and its date line, taken together, stand,
 * as a share of the home view's height from its top; the saved place across is where the box's
 * middle stands, as a share of the home view's width from its left. Both are held so the clock
 * never leaves the home view.</p>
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
        boxesInto(homeLeft, homeTop, homeRight, homeBottom, size, CENTRE, height, date, out);
    }

    /** The place across that centres the clock on the home view. */
    public static final float CENTRE = 0.5f;

    /**
     * {@link #boxesInto} with the clock's place across: {@code across}, 0..1 from the home view's
     * left to its right, is where the box's middle stands, held so the box stays inside.
     */
    public static void boxesInto(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                 float size, float across, float height, boolean date,
                                 @NonNull float[] out) {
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
        float centreX = homeLeft + homeWidth * unit(across);
        float left = Math.max(homeLeft, Math.min(homeRight - clockWidth, centreX - clockWidth / 2f));
        float centreY = homeTop + homeHeight * unit(height);
        float top = Math.max(homeTop, Math.min(homeBottom - group, centreY - group / 2f));
        out[CLOCK_LEFT] = left;
        out[CLOCK_TOP] = top;
        out[CLOCK_RIGHT] = left + clockWidth;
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

    /** {@link #placeBoxInto}'s slots: the saved size, place across and height. */
    public static final int PLACE_SIZE = 0;
    public static final int PLACE_ACROSS = 1;
    public static final int PLACE_HEIGHT = 2;
    public static final int PLACE_SIZE_OUT = 3;
    /**
     * A clock dragged this close to the home view's middle, as a share of its width, lands on it:
     * the middle is where most clocks belong, and the hand cannot find it to the pixel.
     */
    public static final float CENTRE_SNAP = 0.025f;

    /**
     * The saved size, place across and height ({@code out}, {@link #PLACE_SIZE_OUT} long) that put
     * the clock's box with its top left at ({@code left}, {@code top}) and {@code width} wide in the
     * home view given: the inverse of {@link #boxesInto}, for the clock moved or resized by hand.
     * The width is held to {@link #SIZE_MIN}..{@link #SIZE_MAX} of the home view's, the box (and its
     * date line) inside the home view and its top at or under {@code floor}, and a middle within
     * {@link #CENTRE_SNAP} of the home view's lands on it when {@code snap}. All lengths in one
     * picture's coordinates (the screen's, for a hand).
     */
    public static void placeBoxInto(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                    float left, float top, float width, boolean date, float floor,
                                    boolean snap, @NonNull float[] out) {
        float homeWidth = Math.max(1e-3f, homeRight - homeLeft);
        float homeHeight = Math.max(1e-3f, homeBottom - homeTop);
        float held = heldWidth(finite(width, homeWidth), homeWidth);
        float group = Math.min(homeHeight, groupHeight(held, date));
        float x = Math.max(homeLeft, Math.min(homeRight - held, finite(left, homeLeft)));
        float lowestTop = Math.max(homeTop, Float.isNaN(floor) ? homeTop : floor);
        float y = Math.max(Math.min(lowestTop, homeBottom - group), Math.min(homeBottom - group, finite(top, homeTop)));
        float across = (x + held / 2f - homeLeft) / homeWidth;
        if (snap && Math.abs(across - CENTRE) < CENTRE_SNAP) across = CENTRE;
        out[PLACE_SIZE] = unit((held / homeWidth - SIZE_MIN) / (SIZE_MAX - SIZE_MIN));
        out[PLACE_ACROSS] = unit(across);
        out[PLACE_HEIGHT] = unit((y + group / 2f - homeTop) / homeHeight);
    }

    /**
     * The width a pull of the clock's resize corner by ({@code dx}, {@code dy}) gives a box
     * {@code startWidth} wide whose clock and date line stand {@code startGroup} tall: the pull
     * taken along the box's diagonal, so the corner follows the finger while the box keeps its
     * shape. The corner is the bottom right, or the bottom left when {@code rtl}, where a pull left
     * grows it.
     */
    public static float pulledWidth(float startWidth, float startGroup, float dx, float dy, boolean rtl) {
        float w = Math.max(0f, startWidth);
        float h = Math.max(0f, startGroup);
        float diagonal = w * w + h * h;
        if (diagonal <= 0f) return w;
        float t = ((rtl ? -dx : dx) * w + dy * h) / diagonal;
        return Math.max(0f, w * (1f + t));
    }

    /** How tall the clock and its date line stand together for a box {@code width} wide. */
    public static float groupHeight(float width, boolean date) {
        float box = Math.max(0f, width) * BOX_ASPECT;
        return date ? box * (1f + DATE_GAP_SHARE + DATE_SHARE) : box;
    }

    /** {@code width} held to the clock's narrowest and widest in a home view {@code homeWidth} wide. */
    public static float heldWidth(float width, float homeWidth) {
        float w = Float.isNaN(width) ? homeWidth * widthShare(0.5f) : width;
        return Math.max(SIZE_MIN * homeWidth, Math.min(SIZE_MAX * homeWidth, w));
    }

    private static float finite(float value, float otherwise) {
        return Float.isNaN(value) || Float.isInfinite(value) ? otherwise : value;
    }

    /**
     * The lowest saved height a drag may give the clock so its top stays at or under
     * {@code floor}, the bottom of the bars over the top of the screen. All lengths are on screen,
     * at the drag's start: {@code startTop} the clock's top, {@code groupPx} the clock and its date
     * line together, {@code homePx} the home view's height. With no bars over the home view the
     * answer puts the clock at the home view's top, as the lowest height does.
     */
    public static float lowestHeight(float startHeight, float startTop, float groupPx, float homePx,
                                     float floor) {
        if (homePx <= 0f) return 0f;
        float group = Math.min(1f, Math.max(0f, groupPx / homePx));
        // Where the home view's top is on screen, undoing the hold that keeps the group inside it.
        float startOffset = Math.max(0f, Math.min(1f - group, unit(startHeight) - group / 2f)) * homePx;
        float homeTop = startTop - startOffset;
        return unit((floor - homeTop) / homePx + group / 2f);
    }

    /** Whether the subject stands in front of the frame's point (x, y). */
    public interface Cover {
        boolean covered(float x, float y);
    }

    /**
     * The heights a new make's clock is tried at: clear of the bars at the top and the Dock at
     * the bottom, in steps the eye tells apart.
     */
    public static final float PLACE_HIGHEST = 0.15f;
    public static final float PLACE_LOWEST = 0.85f;
    public static final float PLACE_STEP = 0.05f;

    /**
     * Where a new make's clock goes: the height, of those tried, at which the subject covers the
     * fewest of the clock's measuring points, the one nearest {@code preferred} among equals. The
     * home view is the rectangle given, in the frame's pixels {@code cover} answers in.
     */
    public static float leastHiddenHeight(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                          float size, boolean date, float preferred, @NonNull Cover cover) {
        float[] boxes = new float[OUT_SIZE];
        float[] points = new float[SAMPLE_COUNT * 2];
        float best = unit(preferred);
        int bestCovered = Integer.MAX_VALUE;
        int steps = Math.round((PLACE_LOWEST - PLACE_HIGHEST) / PLACE_STEP);
        for (int i = 0; i <= steps; i++) {
            float height = PLACE_HIGHEST + PLACE_STEP * i;
            boxesInto(homeLeft, homeTop, homeRight, homeBottom, size, height, date, boxes);
            samplePointsInto(boxes[CLOCK_LEFT], boxes[CLOCK_TOP], boxes[CLOCK_RIGHT], boxes[CLOCK_BOTTOM],
                points);
            int covered = 0;
            for (int p = 0; p < points.length; p += 2) {
                if (cover.covered(points[p], points[p + 1])) covered++;
            }
            if (covered < bestCovered
                || (covered == bestCovered && Math.abs(height - preferred) < Math.abs(best - preferred))) {
                bestCovered = covered;
                best = height;
            }
        }
        return best;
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
        return average == 0 ? FALLBACK_INK : inkOver(average, pixels, count);
    }

    /**
     * The default ink over the {@code count} pixels measured under the clock, whose average colour
     * is {@code average}: as {@link #inkOver(int)}, but the side and the contrast are judged against
     * the middle of what lies behind the clock (the median brightness), not the average. A clock
     * over mostly dark rock with a bright patch of sky averages to a grey a dark ink reads on, and
     * the dark ink is lost over the rock; the median is the rock.
     */
    public static int inkOver(int average, @NonNull int[] pixels, int count) {
        int n = Math.min(count, pixels.length);
        if (n <= 0) return inkOver(average);
        double[] lum = new double[n];
        for (int i = 0; i < n; i++) lum[i] = luminance(pixels[i] | 0xFF000000);
        java.util.Arrays.sort(lum);
        double median = n % 2 == 1 ? lum[n / 2] : (lum[n / 2 - 1] + lum[n / 2]) / 2d;
        return inkOverGround(average, median);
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
        return inkOverGround(average, luminance(average));
    }

    /** The ink toned from {@code average}, on the side that reads over {@code ground} (a luminance). */
    private static int inkOverGround(int average, double ground) {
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
