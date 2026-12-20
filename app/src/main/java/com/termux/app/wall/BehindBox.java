package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Where the widget behind a Layered photo's subject stands (ADR 0064): its box in a home view, from
 * its saved place and size, and back. The place is the box's middle as shares of the home view
 * ({@code across} from its left, {@code height} from its top); the size is the box's width as a
 * share of the home view's and its shape, height over width. Pure: the wallpaper, glass's composer
 * and edit mode's hands all place the box from here.
 */
public final class BehindBox {
    /** The narrowest a box stands, as a share of the home view's width. */
    public static final float WIDTH_MIN = 0.15f;
    /** The widest: the whole home view. */
    public static final float WIDTH_MAX = 1f;
    /** The flattest and the tallest a box is shaped, height over width. */
    public static final float SHAPE_MIN = 0.1f;
    public static final float SHAPE_MAX = 4f;
    /**
     * A box dragged this close to the home view's middle, as a share of its width, lands on it: the
     * middle is where most widgets belong, and the hand cannot find it to the pixel.
     */
    public static final float CENTRE_SNAP = 0.025f;
    public static final float CENTRE = 0.5f;

    /** {@link #boxInto}'s slots: left, top, right, bottom. */
    public static final int LEFT = 0;
    public static final int TOP = 1;
    public static final int RIGHT = 2;
    public static final int BOTTOM = 3;
    public static final int BOX_SIZE = 4;

    /** {@link #placeInto}'s slots: the saved place across, height, width and shape. */
    public static final int ACROSS = 0;
    public static final int HEIGHT = 1;
    public static final int WIDTH = 2;
    public static final int SHAPE = 3;
    public static final int PLACE_SIZE = 4;

    private BehindBox() {}

    /**
     * The box (left, top, right, bottom) a saved place and size give in the home view given. A box
     * taller than the home view shrinks, shape kept; it always stands inside.
     */
    public static void boxInto(float homeLeft, float homeTop, float homeRight, float homeBottom,
                               float across, float height, float width, float shape,
                               @NonNull float[] out) {
        float homeWidth = Math.max(0f, homeRight - homeLeft);
        float homeHeight = Math.max(0f, homeBottom - homeTop);
        float w = homeWidth * heldWidth(width);
        float h = w * heldShape(shape);
        if (h > homeHeight && h > 0f) {
            float scale = homeHeight / h;
            w *= scale;
            h = homeHeight;
        }
        float left = clamp(homeLeft + homeWidth * unit(across) - w / 2f, homeLeft, homeRight - w);
        float top = clamp(homeTop + homeHeight * unit(height) - h / 2f, homeTop, homeBottom - h);
        out[LEFT] = left;
        out[TOP] = top;
        out[RIGHT] = left + w;
        out[BOTTOM] = top + h;
    }

    /**
     * The saved place and size ({@code out}, {@link #PLACE_SIZE} long) that stand a box with its
     * top left at ({@code left}, {@code top}), {@code w} wide and {@code h} tall, in the home view
     * given: the inverse of {@link #boxInto}, for a box moved or resized by hand. The size is held
     * to the narrowest and widest and the shape to its range, the box inside the home view with its
     * top at or under {@code floor} (NaN: no floor), and a middle within {@link #CENTRE_SNAP} of the
     * home view's lands on it when {@code snap}.
     */
    public static void placeInto(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                 float left, float top, float w, float h, float floor, boolean snap,
                                 @NonNull float[] out) {
        float homeWidth = Math.max(1e-3f, homeRight - homeLeft);
        float homeHeight = Math.max(1e-3f, homeBottom - homeTop);
        float width = heldWidth(finite(w, homeWidth * 0.5f) / homeWidth);
        float shape = heldShape(finite(h, 0f) / Math.max(1e-3f, finite(w, 1f)));
        float boxW = width * homeWidth;
        float boxH = Math.min(homeHeight, boxW * shape);
        float x = clamp(finite(left, homeLeft), homeLeft, homeRight - boxW);
        float lowestTop = Float.isNaN(floor) ? homeTop : Math.max(homeTop, floor);
        float y = clamp(finite(top, homeTop), Math.min(lowestTop, homeBottom - boxH), homeBottom - boxH);
        float across = (x + boxW / 2f - homeLeft) / homeWidth;
        if (snap && Math.abs(across - CENTRE) < CENTRE_SNAP) across = CENTRE;
        out[ACROSS] = unit(across);
        out[HEIGHT] = unit((y + boxH / 2f - homeTop) / homeHeight);
        out[WIDTH] = width;
        out[SHAPE] = shape;
    }

    /**
     * The width and height ({@code out}) a pull of the box's resize corner by ({@code dx},
     * {@code dy}) gives a box {@code startW} by {@code startH}: the corner follows the finger. The
     * corner is the bottom right, or the bottom left when {@code rtl}, where a pull left grows it.
     */
    public static void pulledInto(float startW, float startH, float dx, float dy, boolean rtl,
                                  @NonNull float[] out) {
        out[0] = Math.max(0f, startW + (rtl ? -dx : dx));
        out[1] = Math.max(0f, startH + dy);
    }

    /** The heights a new widget is tried at: clear of the bars at the top and the Dock at the bottom. */
    public static final float PLACE_HIGHEST = 0.15f;
    public static final float PLACE_LOWEST = 0.85f;
    public static final float PLACE_STEP = 0.05f;

    /** How many points across and down a box is tried at for what hides it. */
    public static final int SAMPLE_COLUMNS = 12;
    public static final int SAMPLE_ROWS = 6;

    /** Whether the subject stands in front of the frame's point (x, y). */
    public interface Cover {
        boolean covered(float x, float y);
    }

    /**
     * Where a new widget stands: the height, of those tried, at which the subject covers the fewest
     * of its box's points, the one nearest {@code preferred} among equals. The home view is the
     * rectangle given, in the frame's pixels {@code cover} answers in.
     */
    public static float leastHiddenHeight(float homeLeft, float homeTop, float homeRight, float homeBottom,
                                          float across, float width, float shape, float preferred,
                                          @NonNull Cover cover) {
        float[] box = new float[BOX_SIZE];
        float best = unit(preferred);
        int bestCovered = Integer.MAX_VALUE;
        int steps = Math.round((PLACE_LOWEST - PLACE_HIGHEST) / PLACE_STEP);
        for (int i = 0; i <= steps; i++) {
            float height = PLACE_HIGHEST + PLACE_STEP * i;
            boxInto(homeLeft, homeTop, homeRight, homeBottom, across, height, width, shape, box);
            float stepX = (box[RIGHT] - box[LEFT]) / SAMPLE_COLUMNS;
            float stepY = (box[BOTTOM] - box[TOP]) / SAMPLE_ROWS;
            int covered = 0;
            for (int row = 0; row < SAMPLE_ROWS; row++) {
                for (int column = 0; column < SAMPLE_COLUMNS; column++) {
                    if (cover.covered(box[LEFT] + stepX * (column + 0.5f), box[TOP] + stepY * (row + 0.5f))) {
                        covered++;
                    }
                }
            }
            if (covered < bestCovered
                || (covered == bestCovered && Math.abs(height - preferred) < Math.abs(best - preferred))) {
                bestCovered = covered;
                best = height;
            }
        }
        return best;
    }

    /** {@code width} held to {@link #WIDTH_MIN}..{@link #WIDTH_MAX}; a NaN is half the home view. */
    public static float heldWidth(float width) {
        if (Float.isNaN(width) || Float.isInfinite(width)) return 0.5f;
        return Math.max(WIDTH_MIN, Math.min(WIDTH_MAX, width));
    }

    /** {@code shape} held to {@link #SHAPE_MIN}..{@link #SHAPE_MAX}; a NaN is a half-height box. */
    public static float heldShape(float shape) {
        if (Float.isNaN(shape) || Float.isInfinite(shape)) return 0.5f;
        return Math.max(SHAPE_MIN, Math.min(SHAPE_MAX, shape));
    }

    private static float clamp(float value, float low, float high) {
        return high < low ? low : Math.max(low, Math.min(high, value));
    }

    private static float finite(float value, float otherwise) {
        return Float.isNaN(value) || Float.isInfinite(value) ? otherwise : value;
    }

    private static float unit(float value) {
        if (Float.isNaN(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }
}
