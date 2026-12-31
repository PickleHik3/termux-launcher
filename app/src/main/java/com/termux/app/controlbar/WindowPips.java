package com.termux.app.controlbar;

/**
 * A Workspace's window pips in the control bar (#486), pure geometry: a round pip per window on
 * one capsule track, in the pill style of the Home pages ({@link PageSegments}: the same track
 * height, the same inset for the lit fill). Inside a pip stands its window's miniature of the
 * tiling ({@link TileMiniature}) or its app glyph; a state mark (#488) sits on the pip's top right
 * ({@link #cornerMark}). The cells themselves, and so the hit rects, are {@link MarkStrip}'s.
 * Positions run along the strip and across its band, so the same answer serves a row and the rail.
 */
public final class WindowPips {

    /**
     * Which of a Workspace's window marks show in a Dock item {@code roomPx} long (spec
     * dock-items-by-size-2026-12-09, "Window marks"): as many as fit at their own width; past that
     * the rest fold into a "+n" that takes the last slot, the window in front always among those
     * shown. A wider item shows more before they fold.
     */
    public static final class Fold {
        /** The first window shown. */
        public final int first;
        /** How many show, from {@link #first}. */
        public final int shown;
        /** How many the "+n" stands for; 0 for none. */
        public final int hidden;

        Fold(int first, int shown, int hidden) {
            this.first = first;
            this.shown = shown;
            this.hidden = hidden;
        }
    }

    /** The marks of {@code panes} windows, {@code lit} in front (-1 for none), in {@code roomPx} at {@code cellPx} each, {@code gapPx} apart. */
    public static Fold fold(int panes, int lit, float roomPx, float cellPx, float gapPx) {
        if (panes <= 0) return new Fold(0, 0, 0);
        int fit = cellPx <= 0f ? panes : Math.max(1, (int) Math.floor((roomPx + gapPx) / (cellPx + gapPx)));
        if (panes <= fit) return new Fold(0, panes, 0);
        int shown = Math.max(1, fit - 1);
        int first = lit < shown ? 0 : Math.min(panes - shown, lit - shown + 1);
        return new Fold(first, shown, panes - shown);
    }

    private WindowPips() {}

    /**
     * What stands before the windows takes of an item {@code roomPx} long: {@code ownPx} and the gap to them.
     * Nothing where a window and the "+n" of the others, {@code cellPx} each, would not both fit after it, also
     * while there is one window: so it does not come and go with their number.
     */
    public static float leadPx(float roomPx, float ownPx, float cellPx, float gapPx) {
        float lead = ownPx + gapPx;
        return roomPx - lead >= 2f * cellPx + gapPx ? lead : 0f;
    }

    /** How the Open windows item shows a window, by the room it has (spec dock-item-sizes-and-forms-2026-12-12). */
    public enum Form {
        /** A round pip: the split picture or the app glyph alone. */
        PIP,
        /** One line with room: the picture, then the window's name or number. */
        TAB,
        /** Two lines and taller: the window's miniature with its name or number under it. */
        CARD
    }

    /**
     * The widest share a window takes before its form is chosen, dp (Home's page segments stop
     * there too); a tab shows its words only from {@link #TAB_LEAST_DP}, which holds its glyph,
     * its air ({@link #TAB_LEAD_DP}, {@link #TAB_TRAIL_DP}) and a one-digit number.
     */
    public static final float TAB_MOST_DP = 104f;
    public static final float TAB_LEAST_DP = 48f;
    /** A tab wraps its glyph and name and is never wider than this, dp: a fifth short of {@link #TAB_MOST_DP}; a longer name is cut. */
    public static final float TAB_NAME_MOST_DP = TAB_MOST_DP * 0.8f;
    /** A card is never wider than this, dp, nor narrower than {@link #CARD_LEAST_DP}. */
    public static final float CARD_MOST_DP = 76f;
    public static final float CARD_LEAST_DP = 40f;
    /** A band at least this tall holds cards, dp: two of the Dock's lines. */
    public static final float CARD_BAND_DP = 72f;

    /** The form a window wears in a cell {@code cellPx} along a band {@code bandPx} across. */
    @androidx.annotation.NonNull
    public static Form form(float cellPx, float bandPx, float density) {
        if (bandPx >= CARD_BAND_DP * density && cellPx >= CARD_LEAST_DP * density) return Form.CARD;
        return holdsTab(cellPx, density) ? Form.TAB : Form.PIP;
    }

    /**
     * Whether a cell is a tab's. The narrowest tab is exactly {@link #TAB_LEAST_DP}, and the same
     * cell measured between two placed edges can come out a rounding short of it.
     */
    private static boolean holdsTab(float cellPx, float density) {
        return cellPx >= TAB_LEAST_DP * density - 0.1f;
    }

    /**
     * The accent fill under the window in front, in its cell from {@code start} to {@code end}
     * along a track from {@code top} {@code heightPx} across: the pip's disc, or the whole tab.
     * The one answer the drawer and the move between Home and a Workspace ({@link PlaceMorph}) read.
     */
    public static void lit(float start, float end, float top, float heightPx, float density, float[] out) {
        if (holdsTab(end - start, density)) PageSegments.litFill(start, end, top, heightPx, density, out);
        else disc(start, end, top, heightPx, density, out);
    }

    /**
     * A tab's air inside its lit fill, dp: from the fill's start to the glyph, and from the words'
     * end to the fill's end. Fixed, whatever the fill's corner: a square-cornered fill has no
     * round end to lend the glyph and the words room.
     */
    public static final float TAB_LEAD_DP = 6f;
    public static final float TAB_TRAIL_DP = 8f;
    /** Between a tab's glyph and its words, dp. */
    public static final float TAB_GAP_DP = 5f;

    /**
     * A tab's picture: the pip's disc for the cell from {@code start} to {@code end}, moved along
     * so the glyph ({@link #GLYPH_DP} at {@link #scale}) stands {@link #TAB_LEAD_DP} in from the
     * lit fill's start. The disc is what the glyph or the miniature is centred in, and where the
     * state mark stands. Written into {@code out} as {@link #disc} writes it.
     */
    public static void tabDisc(float start, float end, float top, float heightPx, float density, float[] out) {
        float pipEnd = Math.min(end, start + heightPx);
        disc(start, pipEnd, top, heightPx, density, out);
        float scale = scale(pipEnd - start, heightPx, density);
        float glyphAir = (out[2] - out[0] - GLYPH_DP * density * scale) / 2f;
        PageSegments.litFill(start, end, top, heightPx, density, LIT);
        float shift = Math.max(0f, LIT[0] + TAB_LEAD_DP * density * scale - glyphAir - out[0]);
        out[0] += shift;
        out[2] += shift;
    }

    /** Where a tab's words start in the cell from {@code start} to {@code end}: past its glyph and the gap. */
    public static float tabWordsStart(float start, float end, float top, float heightPx, float density) {
        float pipEnd = Math.min(end, start + heightPx);
        float scale = scale(pipEnd - start, heightPx, density);
        tabDisc(start, end, top, heightPx, density, DISC);
        float glyphEnd = (DISC[0] + DISC[2]) / 2f + GLYPH_DP * density * scale / 2f;
        return glyphEnd + TAB_GAP_DP * density * scale;
    }

    /** Where a tab's words must end in its cell ending at {@code end}: the lit fill's end less its air. */
    public static float tabWordsEnd(float start, float end, float top, float heightPx, float density) {
        PageSegments.litFill(start, end, top, heightPx, density, LIT);
        return LIT[2] - TAB_TRAIL_DP * density;
    }

    /**
     * The cell a tab whose words are {@code wordsPx} wide takes in a band {@code heightPx} high:
     * the lit fill's inset, the glyph's air, the glyph, the gap, the words and the air after them.
     */
    public static float tabWantPx(float wordsPx, float heightPx, float density) {
        // A cell wide enough that nothing it holds is squeezed: only its start matters here.
        float wide = Math.max(1f, heightPx) * 64f;
        float wordsFrom = tabWordsStart(0f, wide, 0f, heightPx, density);
        PageSegments.litFill(0f, wide, 0f, heightPx, density, LIT);
        // The fill's inset at the end is its inset at the start.
        return wordsFrom + wordsPx + TAB_TRAIL_DP * density + LIT[0];
    }

    /** Scratch for the lit fill and a tab's disc, main thread only. */
    private static final float[] LIT = new float[4];
    private static final float[] DISC = new float[4];

    /** The least cell a window takes in a band {@code bandPx} across: a card's in a tall band, else the pip's. */
    public static float leastCellPx(float bandPx, float density) {
        return bandPx >= CARD_BAND_DP * density ? CARD_LEAST_DP * density : cellPx(bandPx, density);
    }

    /**
     * The cell {@code shown} windows share in {@code roomPx}: the windows are the part that takes
     * the item's spare width, each at most a tab (a card in a tall band) wide and never under
     * {@code leastPx}.
     */
    public static float spreadCellPx(int shown, float roomPx, float gapPx, float leastPx, float bandPx,
                                     float density) {
        if (shown <= 0) return leastPx;
        float most = (bandPx >= CARD_BAND_DP * density ? CARD_MOST_DP : TAB_MOST_DP) * density;
        float share = (roomPx - gapPx * (shown - 1)) / shown;
        return Math.max(leastPx, Math.min(most, share));
    }

    /**
     * Each of {@code n} tabs' width into {@code out}: what its glyph and name take ({@code wantsPx}),
     * never under {@link #TAB_LEAST_DP} nor over {@link #TAB_NAME_MOST_DP}. Where they would run past
     * {@code roomPx} ({@code gapPx} between two), the widest give way first, down to one common
     * width, so a short name keeps its tab whole while a long one is cut.
     */
    public static void hugTabsPx(float[] wantsPx, int n, float roomPx, float gapPx, float density, float[] out) {
        float least = TAB_LEAST_DP * density;
        float most = TAB_NAME_MOST_DP * density;
        float sum = 0f;
        for (int i = 0; i < n; i++) {
            out[i] = Math.max(least, Math.min(most, wantsPx[i]));
            sum += out[i];
        }
        float room = roomPx - gapPx * Math.max(0, n - 1);
        if (n <= 0 || sum <= room) return;
        // The common width the widest are cut to: the tabs under it keep theirs, the rest share
        // what is left. Found by walking the widths from the narrowest up.
        float[] sorted = java.util.Arrays.copyOf(out, n);
        java.util.Arrays.sort(sorted);
        float kept = 0f;
        float cap = room / n;
        for (int i = 0; i < n; i++) {
            float share = (room - kept) / (n - i);
            if (sorted[i] >= share) {
                cap = share;
                break;
            }
            kept += sorted[i];
        }
        cap = Math.max(least, cap);
        for (int i = 0; i < n; i++) out[i] = Math.min(out[i], cap);
    }

    /** The miniature's box inside a full-size pip, in dp: a little wider than tall (the board's). */
    public static final float MINIATURE_WIDTH_DP = 13f;
    public static final float MINIATURE_HEIGHT_DP = 11f;
    /** The room between two tiles of a miniature, in dp. */
    public static final float TILE_GAP_DP = 0.8f;
    /** A miniature tile's corner, in dp. */
    public static final float TILE_CORNER_DP = 1.3f;
    /** The other tiles' outline width, in dp. */
    public static final float OUTLINE_DP = 1.1f;
    /** The other tiles' outline, of the pip's ink. */
    public static final float OUTLINE_INK = 0.5f;
    /** Past {@link TileMiniature#MOST_OUTLINED} tiles: the least side of the window's own tile, in dp. */
    public static final float LEAST_TILE_DP = 3f;
    /** The app glyph's size in a full-size pip (a window alone, or one with no tile), in dp. */
    public static final float GLYPH_DP = 15f;
    /** A state mark's diameter (#488), in dp, and how far it stands out past the lit disc's corner. */
    public static final float CORNER_MARK_DP = 8f;
    public static final float CORNER_OUT_DP = 1.5f;

    /** A pip's cell along the strip: square, as tall as the track in a band {@code bandPx} across. */
    public static float cellPx(float bandPx, float density) {
        return PageSegments.heightPx(bandPx, density);
    }

    /** The pips' packed length for {@code count} windows, {@code gapPx} apart. */
    public static float packedPx(int count, float cellPx, float gapPx) {
        return count <= 0 ? 0f : count * cellPx + (count - 1) * gapPx;
    }

    /**
     * How far a pip's content is scaled: 1 at full size, smaller when the strip narrowed its cell
     * ({@code alongPx} along, {@code acrossPx} the track across).
     */
    public static float scale(float alongPx, float acrossPx, float density) {
        float full = PageSegments.HEIGHT_DP * density;
        if (full <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, Math.min(alongPx, acrossPx) / full));
    }

    /**
     * The pip's disc (the lit fill when focused) in its cell from {@code start} to {@code end}
     * along the strip on a track from {@code top} {@code heightPx} across: the Home pages' lit fill
     * ({@link PageSegments#litFill}), squared to a circle on the cell's centre. Written into
     * {@code out} as along start, across start, along end, across end.
     */
    public static void disc(float start, float end, float top, float heightPx, float density,
                            float[] out) {
        PageSegments.litFill(start, end, top, heightPx, density, out);
        float d = Math.min(out[2] - out[0], out[3] - out[1]);
        float ca = (out[0] + out[2]) / 2f;
        float cb = (out[1] + out[3]) / 2f;
        out[0] = ca - d / 2f;
        out[1] = cb - d / 2f;
        out[2] = ca + d / 2f;
        out[3] = cb + d / 2f;
    }

    /**
     * The miniature's box on a pip centred at ({@code cx}, {@code cy}) drawn at {@code scale}: always
     * upright on screen, wider than tall, whether the strip runs along a row or down the rail.
     * Written into {@code out} as left, top, right, bottom.
     */
    public static void miniatureBox(float cx, float cy, float scale, float density, float[] out) {
        float w = MINIATURE_WIDTH_DP * density * scale;
        float h = MINIATURE_HEIGHT_DP * density * scale;
        out[0] = cx - w / 2f;
        out[1] = cy - h / 2f;
        out[2] = cx + w / 2f;
        out[3] = cy + h / 2f;
    }

    /**
     * Where a state mark (#488) stands on a pip whose disc is ({@code left}, {@code top},
     * {@code right}, {@code bottom}) on screen: a circle centred on the disc's top-right, nudged
     * {@link #CORNER_OUT_DP} out, {@link #CORNER_MARK_DP} across at {@code scale}. Written into
     * {@code out} as left, top, right, bottom.
     */
    public static void cornerMark(float left, float top, float right, float bottom, float scale,
                                  float density, float[] out) {
        float r = (right - left) / 2f;
        // The disc's top-right on its circle (45 degrees), then out along the diagonal.
        float lean = (float) (r / Math.sqrt(2.0)) + CORNER_OUT_DP * density * scale;
        float cx = (left + right) / 2f + lean;
        float cy = (top + bottom) / 2f - lean;
        float half = CORNER_MARK_DP * density * scale / 2f;
        out[0] = cx - half;
        out[1] = cy - half;
        out[2] = cx + half;
        out[3] = cy + half;
    }

    /** The ink on an accent-filled pip when the accent is light, and when it is dark. */
    public static final int ON_LIGHT_ACCENT = 0xFF0B1E2C;
    public static final int ON_DARK_ACCENT = 0xFFFFFFFF;

    /**
     * The ink drawn on the focused pip's accent fill: whichever of {@link #ON_LIGHT_ACCENT} and
     * {@link #ON_DARK_ACCENT} stands out more against {@code accent} (WCAG contrast).
     */
    public static int onAccent(int accent) {
        double l = luminance(accent);
        double darkContrast = (l + 0.05) / (luminance(ON_LIGHT_ACCENT) + 0.05);
        double lightContrast = (luminance(ON_DARK_ACCENT) + 0.05) / (l + 0.05);
        return darkContrast >= lightContrast ? ON_LIGHT_ACCENT : ON_DARK_ACCENT;
    }

    /** The relative luminance of an sRGB colour (alpha ignored). */
    static double luminance(int color) {
        return 0.2126 * channel((color >> 16) & 0xFF) + 0.7152 * channel((color >> 8) & 0xFF)
            + 0.0722 * channel(color & 0xFF);
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
