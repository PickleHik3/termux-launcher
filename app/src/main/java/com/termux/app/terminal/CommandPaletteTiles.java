package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * The command palette's tile grid in the control bar's context: how many columns fit, where each
 * tile and divider stands, and how tall the results want to be. Pure, in dp; the view scales.
 */
final class CommandPaletteTiles {

    static final float TILE_H_DP = 49f;
    static final float TILE_GAP_DP = 4f;
    static final float ICON_DP = 29f;
    /**
     * Inset of the grid from the frame's sides, and the same above and below the first and last
     * line: a tile in a corner keeps one gap to both edges, and its corner is the frame's less it.
     */
    static final float SIDE_PAD_DP = 10f;
    static final float VERTICAL_PAD_DP = SIDE_PAD_DP;
    /**
     * A tile's corner, px: concentric with the card the palette is drawn in, whose corner is
     * {@code cardCornerPx}, at the tile's real gap to the card's side: the content's own inset
     * from that card ({@code contentInsetPx}) plus {@link #SIDE_PAD_DP}.
     */
    static float tileRadiusPx(float cardCornerPx, float contentInsetPx, float tileHeightPx,
                              float density) {
        return ConcentricCorner.radiusPx(cardCornerPx, Math.max(0f, contentInsetPx)
            + SIDE_PAD_DP * density, tileHeightPx, density);
    }

    /** A category's full-width rule between two runs of tiles. */
    static final float DIVIDER_H_DP = 22f;
    /** The most the results ask for before they scroll inside. */
    static final float RESULTS_CAP_DP = 315f;

    /** Icon inset in a tile, and the gap from the icon to the name. */
    static final float TILE_PAD_DP = 10f;
    static final float ICON_GAP_DP = 8f;
    /** The shortest name worth a column, at font scale 1. */
    static final float MIN_NAME_DP = 56f;
    /** A contact tile's trailing call glyph and the gap before it (the chip's 20 dp plus 5). */
    static final float TRAIL_DP = 25f;

    private CommandPaletteTiles() {}

    /**
     * Two columns when a half-width tile still holds its icon, a useful name at this font
     * scale and a contact's call glyph, otherwise one, so no tile ever drops its call. An unknown width (0) takes the common two.
     */
    static int columnsFor(float widthPx, float fontScale, float density) {
        if (widthPx <= 0f || density <= 0f) return 2;
        float widthDp = widthPx / density;
        float tileDp = (widthDp - 2f * SIDE_PAD_DP - TILE_GAP_DP) / 2f;
        float scale = Math.max(1f, fontScale);
        float neededDp = 2f * TILE_PAD_DP + ICON_DP + ICON_GAP_DP + MIN_NAME_DP * scale + TRAIL_DP;
        return tileDp >= neededDp ? 2 : 1;
    }

    /**
     * Places {@code count} rows, an entry as a tile and anything else as a full-width divider; a
     * divider ends the run of tiles above it. Fills {@code top} and {@code height} (dp from the
     * list's top) and {@code col}, and returns the content's height in dp, 0 with no rows.
     */
    static float layout(@NonNull boolean[] isEntry, int count, int columns, @NonNull float[] top,
                        @NonNull float[] height, @NonNull int[] col) {
        if (count <= 0) return 0f;
        int cols = Math.max(1, columns);
        float y = VERTICAL_PAD_DP;
        int c = 0;
        for (int i = 0; i < count; i++) {
            if (isEntry[i]) {
                top[i] = y;
                height[i] = TILE_H_DP;
                col[i] = c;
                if (++c == cols) {
                    c = 0;
                    y += TILE_H_DP + TILE_GAP_DP;
                }
            } else {
                if (c > 0) {
                    c = 0;
                    y += TILE_H_DP + TILE_GAP_DP;
                }
                top[i] = y;
                height[i] = DIVIDER_H_DP;
                col[i] = 0;
                y += DIVIDER_H_DP + TILE_GAP_DP;
            }
        }
        if (c > 0) y += TILE_H_DP + TILE_GAP_DP;
        return y - TILE_GAP_DP + VERTICAL_PAD_DP;
    }

    /**
     * The height the results want, in dp: {@code results} tiles in {@code columns} columns, up to
     * {@code capDp}, where they scroll inside. 0 with no results.
     */
    static float wantedResultsHeightDp(int results, int columns, float capDp) {
        if (results <= 0) return 0f;
        int cols = Math.max(1, columns);
        int lines = (results + cols - 1) / cols;
        return capped(2f * VERTICAL_PAD_DP + lines * TILE_H_DP + (lines - 1) * TILE_GAP_DP, capDp);
    }

    /** {@code contentDp} held to {@code capDp}; the view's own content, dividers included. */
    static float capped(float contentDp, float capDp) {
        return Math.max(0f, Math.min(contentDp, capDp));
    }

    /**
     * Where arrow keys move the focus among {@code count} rows, {@code selectable} marking the
     * tiles. Vertical moves one line ({@code columns} rows), horizontal one row; {@code dir} is
     * -1 or +1. The target clamps to the list, then slides on in {@code dir} to a selectable
     * row, and back toward {@code current} if none lies that way; no selection (-1) lands on
     * the first selectable. Returns {@code current} when nothing can move.
     */
    static int step(int current, int dir, boolean vertical, int columns,
                    @NonNull boolean[] selectable, int count) {
        if (count <= 0) return current;
        if (current < 0) {
            for (int i = 0; i < count; i++) if (selectable[i]) return i;
            return current;
        }
        int d = dir < 0 ? -1 : 1;
        int target = current + d * (vertical ? Math.max(1, columns) : 1);
        target = Math.max(0, Math.min(count - 1, target));
        for (int i = target; i >= 0 && i < count; i += d) if (selectable[i]) return i == current ? current : i;
        for (int i = target; i != current; i -= d) if (i >= 0 && i < count && selectable[i]) return i;
        return current;
    }

    /** Whether the count chip reads actions: the query starts with {@code >}. */
    static boolean countsActions(@NonNull String query) {
        return CommandPaletteRanking.Query.parse(query).actionsOnly;
    }

    /**
     * Whether Left and Right browse the tiles or move the query's caret: the tiles only after an
     * Up or Down has moved into them, back to the caret on typing, a caret move, Backspace or a
     * new query.
     */
    static final class Browse {
        private boolean mBrowsing;

        void verticalStep() {
            mBrowsing = true;
        }

        void edited() {
            mBrowsing = false;
        }

        boolean horizontalMovesTiles(int columns) {
            return mBrowsing && columns >= 2;
        }
    }
}
