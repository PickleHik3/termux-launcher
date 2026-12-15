package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * The command palette's results as one column of rows: where each row and divider stands, how tall
 * the results want to be, and where an arrow key moves the selection. Row 0, the best match and
 * the one Enter runs, stands on the bottom edge beside the keyboard, and the rest stack upward
 * from it. Pure, in dp; the view scales.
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

    /** A category's rule over its run of rows. */
    static final float DIVIDER_H_DP = 22f;
    /** The most the results ask for before they scroll inside. */
    static final float RESULTS_CAP_DP = 315f;

    /** Icon inset in a tile, and the gap from the icon to the name. */
    static final float TILE_PAD_DP = 10f;
    static final float ICON_GAP_DP = 8f;

    private CommandPaletteTiles() {}

    /**
     * Places {@code count} rows from the bottom up: row 0 on the bottom edge, each later row
     * above the one before. A row that is not an entry is a divider heading the entries after
     * it, so it stands above them and below the next divider's run. Fills {@code top} and
     * {@code height} (dp from the list's top) and returns the content's height in dp, 0 with no
     * rows.
     */
    static float layout(@NonNull boolean[] isEntry, int count, @NonNull float[] top,
                        @NonNull float[] height) {
        if (count <= 0) return 0f;
        float content = 2f * VERTICAL_PAD_DP - TILE_GAP_DP;
        for (int i = 0; i < count; i++) {
            height[i] = isEntry[i] ? TILE_H_DP : DIVIDER_H_DP;
            content += height[i] + TILE_GAP_DP;
        }
        float y = content - VERTICAL_PAD_DP;
        int i = 0;
        while (i < count) {
            // One run: an optional divider, then its entries, which go in first, under it.
            int divider = isEntry[i] ? -1 : i;
            int end = divider < 0 ? i : i + 1;
            while (end < count && isEntry[end]) end++;
            for (int row = divider < 0 ? i : i + 1; row < end; row++) {
                y -= height[row];
                top[row] = y;
                y -= TILE_GAP_DP;
            }
            if (divider >= 0) {
                y -= height[divider];
                top[divider] = y;
                y -= TILE_GAP_DP;
            }
            i = end;
        }
        return content;
    }

    /** {@code contentDp} held to {@code capDp}; the view's own content, dividers included. */
    static float capped(float contentDp, float capDp) {
        return Math.max(0f, Math.min(contentDp, capDp));
    }

    /**
     * Where Up ({@code up}) or Down moves the selection among {@code count} rows,
     * {@code selectable} marking the entries. Up is the next entry after {@code current}, since
     * the rows stack upward, and Down the one before; dividers are stepped over. No selection
     * (-1) lands on the first entry, the one on the bottom edge. Returns {@code current} when
     * there is no entry that way.
     */
    static int step(int current, boolean up, @NonNull boolean[] selectable, int count) {
        if (current < 0) {
            for (int i = 0; i < count; i++) if (selectable[i]) return i;
            return current;
        }
        int d = up ? 1 : -1;
        for (int i = current + d; i >= 0 && i < count; i += d) if (selectable[i]) return i;
        return current;
    }

    /** Whether the count chip reads actions: the query starts with {@code >}. */
    static boolean countsActions(@NonNull String query) {
        return CommandPaletteRanking.Query.parse(query).actionsOnly;
    }
}
