package com.termux.app.controlbar;

/**
 * How a status item's glyph and its number share one line ({@link DockItemForm.Form#GLYPH_LINE}),
 * in the Dock and in the top row alike: at full size where the pair fits its cell, shrunk together
 * to the room where it nearly does, the number without its unit ("100" for "100%") where even the
 * least size does not hold it whole, and the glyph alone where nothing does. One
 * line never turns into two: the glyph over its number is the two-line form
 * ({@link DockItemForm.Form#STACK}), which only an item two lines tall wears. Pure; the drawer
 * draws the answer.
 */
final class GlyphLineFit {

    private GlyphLineFit() {}

    /**
     * The least a pair shrinks to at font scale 1: its number at the size the pane's row draws its
     * readings at, the smallest a reading's number stands anywhere.
     */
    static final float LEAST_SCALE = com.termux.app.statusbar.PaneRowPolicy.READING_SP / BarType.READING_SP;

    /**
     * The least a pair shrinks to at {@code fontScale}: the same least size on screen as at font
     * scale 1, so a larger font never takes a number away that a smaller one shows. Below 1 the
     * least size follows the font.
     */
    static float leastScale(float fontScale) {
        return LEAST_SCALE / Math.max(1f, fontScale);
    }

    /** The unit a reading drops before its number: a cramped cell shows "100" beside the glyph. */
    static final String UNIT = "%";

    /**
     * One line's shared answer: the scale every pair on it is drawn at, and whether each drops its
     * {@link #UNIT}. Neighbours on a line always stand at one size; a pair that holds no room even
     * then stands as its glyph alone, at the same size.
     */
    static final class Line {
        float scale = 1f;
        boolean bare;

        void reset() {
            scale = 1f;
            bare = false;
        }
    }

    /**
     * The answer for the {@code n} pairs standing on one line: pair {@code i} is {@code whole[i]}
     * px wide at full size, {@code bare[i]} without its unit (equal to the whole when it has none),
     * in a cell {@code cell[i]} wide that keeps {@code edgePx} free at each side; no pair shrinks
     * below {@code least} ({@link #leastScale}).
     * <ul>
     * <li>Every whole pair fits at the least size: the line takes the smallest of their scales.</li>
     * <li>Otherwise, when every pair fits bare: the line drops its units and takes the smallest bare scale.</li>
     * <li>Otherwise the line drops its units (when any has one) and the pairs that fit bare share
     * the smallest of their scales; the rest stand as glyphs alone ({@link #alone}).</li>
     * </ul>
     */
    static void line(float[] whole, float[] bare, float[] cell, int n, float edgePx, float least, Line out) {
        out.reset();
        if (n <= 0) return;
        float scale = 1f;
        for (int i = 0; i < n; i++) scale = Math.min(scale, fitScale(whole[i], cell[i] - 2f * edgePx));
        if (scale >= least) {
            out.scale = scale;
            return;
        }
        boolean units = false;
        float bareScale = 1f;
        for (int i = 0; i < n; i++) {
            units |= bare[i] < whole[i];
            bareScale = Math.min(bareScale, fitScale(bare[i], cell[i] - 2f * edgePx));
        }
        out.bare = units;
        if (bareScale >= least) {
            out.scale = bareScale;
            return;
        }
        float rest = 1f;
        boolean any = false;
        for (int i = 0; i < n; i++) {
            float fit = fitScale(units ? bare[i] : whole[i], cell[i] - 2f * edgePx);
            if (fit < least) continue;
            rest = Math.min(rest, fit);
            any = true;
        }
        // No pair stands whole: every one is its glyph, at full size.
        out.scale = any ? rest : 1f;
    }

    /** Where {@code text}'s number ends without its {@link #UNIT}: its length when it has none. */
    static int bareEnd(String text) {
        return text.length() > UNIT.length() && text.endsWith(UNIT) ? text.length() - UNIT.length() : text.length();
    }

    /** Whether a pair {@code pairPx} wide at full size stands as its glyph alone in a cell {@code cellPx} wide under {@code line}. */
    static boolean alone(float pairPx, float cellPx, float edgePx, Line line) {
        return pairPx * line.scale > cellPx - 2f * edgePx + 0.5f;
    }

    /**
     * The scale Minimal's caption {@code captionPx} wide over its meter is drawn at in a cell
     * {@code cellPx} wide: 1 where it fits, less where it must shrink. A caption wider than its
     * cell was cut at the cell's edge and read as one word with its neighbour's ("CPUMEM" on pong
     * at font scale 2.0).
     */
    static float captionScale(float captionPx, float cellPx, float edgePx) {
        return fitScale(captionPx, cellPx - 2f * edgePx);
    }

    /** The scale that brings {@code px} into {@code roomPx}: 1 where it fits, 0 where there is no room. */
    static float fitScale(float px, float roomPx) {
        if (px <= roomPx) return 1f;
        return roomPx <= 0f ? 0f : roomPx / px;
    }
}
