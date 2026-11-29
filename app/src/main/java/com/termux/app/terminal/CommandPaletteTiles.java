package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * The command palette's tile grid in the control bar's context: how many columns fit, where each
 * tile and divider stands, and how tall the results want to be. Pure, in dp; the view scales.
 */
final class CommandPaletteTiles {

    static final float TILE_H_DP = 49f;
    static final float TILE_GAP_DP = 4f;
    static final float TILE_RADIUS_DP = 15f;
    static final float ICON_DP = 29f;
    /** Inset of the grid from the frame's sides, and above and below the first and last line. */
    static final float SIDE_PAD_DP = 10f;
    static final float VERTICAL_PAD_DP = 6f;
    /** A category's full-width rule between two runs of tiles. */
    static final float DIVIDER_H_DP = 22f;
    /** The most the results ask for before they scroll inside. */
    static final float RESULTS_CAP_DP = 315f;

    /** Icon inset in a tile, and the gap from the icon to the name. */
    static final float TILE_PAD_DP = 10f;
    static final float ICON_GAP_DP = 8f;
    /** The shortest name worth a column, at font scale 1. */
    static final float MIN_NAME_DP = 56f;

    private CommandPaletteTiles() {}

    /**
     * Two columns when a half-width tile still holds its icon and a useful name at this font
     * scale, otherwise one. An unknown width (0) takes the common two.
     */
    static int columnsFor(float widthPx, float fontScale, float density) {
        if (widthPx <= 0f || density <= 0f) return 2;
        float widthDp = widthPx / density;
        float tileDp = (widthDp - 2f * SIDE_PAD_DP - TILE_GAP_DP) / 2f;
        float scale = Math.max(1f, fontScale);
        float neededDp = 2f * TILE_PAD_DP + ICON_DP + ICON_GAP_DP + MIN_NAME_DP * scale;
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

    /** Whether the count chip reads actions: the query starts with {@code >}. */
    static boolean countsActions(@NonNull String query) {
        return CommandPaletteRanking.Query.parse(query).actionsOnly;
    }
}
