package com.termux.view;

/**
 * How a character sits in the cells the terminal grid gives it when its font drew it at another
 * width.
 *
 * <p>It is never distorted: both axes change together or neither does. A character too wide for its
 * cells is shrunk into them, a narrower one keeps its size and is centred, and East Asian text,
 * which most Latin fonts leave narrower than two cells, grows until it fills them or the line.
 *
 * <p>Arithmetic only, so the rule is the same for plain cells and for text sizing blocks and is
 * checked without a Paint.
 */
final class GlyphFit {

    /** The part of a cell a width may miss by and still count as exact. */
    private static final float TOLERANCE = 0.01f;

    /**
     * How far above the baseline the middle of a full-width character is, in ems: the centre of the
     * ideographic em box, which reaches from 0.12 em under the baseline to 0.88 em over it.
     */
    private static final float EM_BOX_CENTRE = 0.38f;

    private GlyphFit() {
    }

    /** Whether text of this advance fills its box exactly, so it can be drawn as it is. */
    static boolean fits(float advance, float box, float cellWidth) {
        return Math.abs(advance - box) <= TOLERANCE * cellWidth;
    }

    /**
     * The size to draw one character at, as a multiple of the text size, applied to both axes.
     *
     * @param lineHeight the height of the line it stands in, which growth never passes
     */
    static float scale(int codePoint, float advance, float box, float textSize, float lineHeight) {
        if (!(advance > 0f) || !(box > 0f)) return 1f;
        final float wanted = box / advance;
        if (wanted <= 1f || !isEastAsianWide(codePoint)) return Math.min(wanted, 1f);
        return Math.min(wanted, Math.max(1f, lineHeight / textSize));
    }

    /**
     * How far down the baseline moves for a character drawn at {@code scale}, so that it changes
     * size around its own middle. A letter stays on the line's baseline, beside its neighbours.
     */
    static float baselineShift(int codePoint, float scale, float textSize) {
        return isEastAsianWide(codePoint) || isSymbol(codePoint)
            ? (scale - 1f) * EM_BOX_CENTRE * textSize : 0f;
    }

    /**
     * Whether neighbours of this kind may share one draw when they need the same correction. Only
     * scripts whose characters stand alone: joining and reordering scripts are left out.
     */
    static boolean sharesRun(int codePoint) {
        return codePoint < 0x0590 || isEastAsianWide(codePoint);
    }

    /**
     * Whether the code point is a picture or sign rather than text, which may use the blank cell
     * after it: symbols, arrows, dingbats and emoji. Box drawing belongs to the grid, so it is none.
     */
    static boolean isSymbol(int codePoint) {
        if (codePoint < 0x2000 || (codePoint >= 0x2500 && codePoint <= 0x259F)) return false;
        if (codePoint >= 0x2700 && codePoint <= 0x27BF) return true;
        final int type = Character.getType(codePoint);
        return type == Character.OTHER_SYMBOL || type == Character.MATH_SYMBOL;
    }

    /** Han, kana, Hangul and the full-width forms that go with them. */
    static boolean isEastAsianWide(int codePoint) {
        return codePoint >= 0x1100 && (codePoint <= 0x115F
            || (codePoint >= 0x2E80 && codePoint <= 0xA4CF)
            || (codePoint >= 0xA960 && codePoint <= 0xA97F)
            || (codePoint >= 0xAC00 && codePoint <= 0xD7A3)
            || (codePoint >= 0xF900 && codePoint <= 0xFAFF)
            || (codePoint >= 0xFE30 && codePoint <= 0xFE6F)
            || (codePoint >= 0xFF01 && codePoint <= 0xFF60)
            || (codePoint >= 0xFFE0 && codePoint <= 0xFFE6)
            || (codePoint >= 0x1B000 && codePoint <= 0x1B2FF)
            || (codePoint >= 0x20000 && codePoint <= 0x3FFFD));
    }
}
