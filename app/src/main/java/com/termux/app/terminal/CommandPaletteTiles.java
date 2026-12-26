package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * The command palette's results as one row of chips across the card: where each chip stands, how
 * wide it is, how tall the row is, and where an arrow key moves the selection. Chip 0, the best
 * match and the one Enter runs, stands at the row's start and the rest follow it; past the card's
 * width the row scrolls sideways. Pure, in dp; the view measures the words and scales.
 */
final class CommandPaletteTiles {

    /** A chip's height: its name, and the chord under it when it has one. */
    static final float TILE_H_DP = 46f;
    static final float TILE_GAP_DP = 6f;
    static final float ICON_DP = 24f;
    /**
     * Inset of the row from the frame's sides, and the same above and below it: a chip at the
     * row's end keeps one gap to both edges, and its corner is the frame's less it.
     */
    static final float SIDE_PAD_DP = 10f;
    static final float VERTICAL_PAD_DP = 8f;
    /** A chip's inside: the icon's inset, and the gap from the icon to the words. */
    static final float TILE_PAD_DP = 12f;
    static final float ICON_GAP_DP = 8f;
    /** The call chip a contact carries at its end, and the gap before it. */
    static final float ACTION_DP = 22f;
    static final float ACTION_GAP_DP = 6f;
    /**
     * The narrowest and widest a chip is: a short name stays a target, and an action's name is whole
     * in every language, as many differ only in their last word. Past a phone's width a name is cut.
     */
    static final float TILE_MIN_DP = 64f;
    static final float TILE_MAX_DP = 320f;

    /**
     * A chip's corner, px: concentric with the card the palette is drawn in, whose corner is
     * {@code cardCornerPx}, at the chip's real gap to the card's edge: the content's own inset
     * from that card ({@code contentInsetPx}) plus {@link #SIDE_PAD_DP}.
     */
    static float tileRadiusPx(float cardCornerPx, float contentInsetPx, float tileHeightPx,
                              float density) {
        return ConcentricCorner.radiusPx(cardCornerPx, Math.max(0f, contentInsetPx)
            + SIDE_PAD_DP * density, tileHeightPx, density);
    }

    private CommandPaletteTiles() {}

    /** The row's height in dp: a chip and its pads, 0 with no chips. */
    static float rowHeight(int count) {
        return count <= 0 ? 0f : TILE_H_DP + 2f * VERTICAL_PAD_DP;
    }

    /**
     * A chip's width in dp for words {@code wordsDp} wide (the wider of its name and its chord),
     * with or without an icon and a call chip: its pads and parts, held to
     * {@link #TILE_MIN_DP}..{@link #TILE_MAX_DP}. Words wider than that are cut by the view.
     */
    static float chipWidth(float wordsDp, boolean icon, boolean action) {
        float width = 2f * TILE_PAD_DP + Math.max(0f, wordsDp);
        if (icon) width += ICON_DP + ICON_GAP_DP;
        if (action) width += ACTION_DP + ACTION_GAP_DP;
        return Math.max(TILE_MIN_DP, Math.min(TILE_MAX_DP, width));
    }

    /**
     * A label in the row (a category's name or a notice) {@code wordsDp} wide: its words and a
     * chip's pads, no wider than {@code roomDp} (the row's width less its side pads).
     */
    static float labelWidth(float wordsDp, float roomDp) {
        return Math.max(0f, Math.min(Math.max(0f, wordsDp) + 2f * TILE_PAD_DP, roomDp));
    }

    /**
     * Places {@code count} chips of {@code width} along the row from its start, in order, one gap
     * apart. Fills {@code left} (dp from the row's start) and returns the row's content width in
     * dp, its side pads included; 0 with no chips.
     */
    static float layout(@NonNull float[] width, int count, @NonNull float[] left) {
        if (count <= 0) return 0f;
        float x = SIDE_PAD_DP;
        for (int i = 0; i < count; i++) {
            left[i] = x;
            x += width[i] + (i < count - 1 ? TILE_GAP_DP : 0f);
        }
        return x + SIDE_PAD_DP;
    }

    /**
     * How far the row scrolls so a chip at {@code chipLeft}, {@code chipWidth} wide, shows whole
     * in a viewport {@code viewport} wide over content {@code content} wide: {@code current} when
     * it already does, else just far enough, keeping {@code slack} beside the chip so the next one
     * peeks. Held to 0..the row's end.
     */
    static float scrollToShow(float current, float chipLeft, float chipWidth, float content,
                              float viewport, float slack) {
        float max = Math.max(0f, content - viewport);
        float offset = current;
        if (chipLeft + chipWidth + slack > offset + viewport)
            offset = chipLeft + chipWidth + slack - viewport;
        if (chipLeft - slack < offset) offset = chipLeft - slack;
        return Math.max(0f, Math.min(max, offset));
    }

    /**
     * Where an arrow moves the selection among {@code count} chips, {@code selectable} marking
     * the entries: {@code forward} to the next entry along the row, else back toward the best
     * match at its start; labels are stepped over. No selection (-1) lands on the first entry.
     * Returns {@code current} when there is no entry that way.
     */
    static int step(int current, boolean forward, @NonNull boolean[] selectable, int count) {
        if (current < 0) {
            for (int i = 0; i < count; i++) if (selectable[i]) return i;
            return current;
        }
        int d = forward ? 1 : -1;
        for (int i = current + d; i >= 0 && i < count; i += d) if (selectable[i]) return i;
        return current;
    }

    /** Whether the count chip reads actions: the query starts with {@code >}. */
    static boolean countsActions(@NonNull String query) {
        return CommandPaletteRanking.Query.parse(query).actionsOnly;
    }
}
