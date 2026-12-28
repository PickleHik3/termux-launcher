package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

import java.util.Locale;

/**
 * The command palette's results as lines of tiles, two to a line on an upright phone: how many
 * stand side by side, where each one stands, how tall the results want to be, and where an arrow key
 * moves the selection. Row 0, the best match and the one Enter runs, stands at the start of the line
 * beside the search line; the rest fill that line and then the ones above it, so the likeliest are
 * nearest the thumbs. Places are counted up from the results' bottom edge. Pure, in dp; the view
 * measures the words and scales.
 */
final class CommandPaletteTiles {

    /** A tile's least height: its name, and the chord under it when it has one. */
    static final float TILE_H_DP = 46f;
    static final float TILE_GAP_DP = 6f;
    static final float ICON_DP = 24f;
    /**
     * Inset of the tiles from the frame's sides, and the same above and below them: a tile in a
     * corner keeps one gap to both edges, and its corner is the frame's less it.
     */
    static final float SIDE_PAD_DP = 10f;
    static final float VERTICAL_PAD_DP = 8f;
    /** A tile's inside: the icon's inset, and the gap from the icon to the words. */
    static final float TILE_PAD_DP = 12f;
    static final float ICON_GAP_DP = 8f;
    /** The call chip a contact carries at its end, and the gap before it. */
    static final float ACTION_DP = 22f;
    static final float ACTION_GAP_DP = 6f;
    /** The room for a name that two columns keep, at font scale 1: a longer one takes its second line. */
    private static final float NAME_MIN_DP = 54f;
    /** The room for a name that a third column and more leave, at font scale 1. */
    private static final float NAME_ROOMY_DP = 66f;
    /** The most tiles side by side, on a wide card. */
    private static final int COLUMNS_MAX = 4;
    /** The lines the results show before they scroll. */
    static final int LINES_SHOWN = 4;
    /** The least a tile keeps between two lines of its name and its edges, above and below together. */
    private static final float NAME_AIR_DP = 8f;
    /** A category's name over the tiles it heads. */
    static final float CATEGORY_H_DP = 24f;

    /** An arrow key's way over the tiles. */
    enum Way { UP, DOWN, LEFT, RIGHT }

    /**
     * A tile's corner, px: concentric with the card the palette is drawn in, whose corner is
     * {@code cardCornerPx}, at the tile's real gap to the card's edge: the content's own inset
     * from that card ({@code contentInsetPx}) plus {@link #SIDE_PAD_DP}.
     */
    static float tileRadiusPx(float cardCornerPx, float contentInsetPx, float tileHeightPx,
                              float density) {
        return ConcentricCorner.radiusPx(cardCornerPx, Math.max(0f, contentInsetPx)
            + SIDE_PAD_DP * density, tileHeightPx, density);
    }

    private CommandPaletteTiles() {}

    /**
     * How many tiles stand side by side on a card {@code cardDp} wide: as many as still hold an
     * icon, a useful name at this font scale and a contact's call chip. Two hold on longest, down
     * to a small phone or large text; one is left for very large text. An unknown width (0) takes
     * the common two.
     */
    static int columnsFor(float cardDp, float fontScale) {
        if (cardDp <= 0f) return 2;
        int roomy = columnsHolding(cardDp, NAME_ROOMY_DP * Math.max(1f, fontScale));
        if (roomy >= 2) return Math.min(COLUMNS_MAX, roomy);
        return columnsHolding(cardDp, NAME_MIN_DP * Math.max(1f, fontScale)) >= 2 ? 2 : 1;
    }

    private static int columnsHolding(float cardDp, float nameDp) {
        float least = 2f * TILE_PAD_DP + ICON_DP + ICON_GAP_DP + nameDp + ACTION_GAP_DP + ACTION_DP;
        return (int) ((cardDp - 2f * SIDE_PAD_DP + TILE_GAP_DP) / (least + TILE_GAP_DP));
    }

    /** One tile's width with {@code columns} of them across a card {@code cardDp} wide. */
    static float tileWidth(float cardDp, int columns) {
        int cols = Math.max(1, columns);
        return Math.max(0f, (cardDp - 2f * SIDE_PAD_DP - (cols - 1) * TILE_GAP_DP) / cols);
    }

    /** Every tile's height: room for a name on two lines of {@code nameLineDp}, never less than {@link #TILE_H_DP}. */
    static float tileHeight(float nameLineDp) {
        return Math.max(TILE_H_DP, 2f * nameLineDp + NAME_AIR_DP);
    }

    /**
     * Places {@code count} rows, {@code height} tall each, from the bottom up. An entry is a tile;
     * anything else is a label that takes a line of its own and heads the entries after it, so it
     * stands above them. Fills {@code up} (dp from the results' bottom edge to the row's own) and
     * {@code column}, and returns the content's height in dp, 0 with no rows.
     */
    static float layout(@NonNull boolean[] entry, @NonNull float[] height, int count, int columns,
                        @NonNull float[] up, @NonNull int[] column) {
        if (count <= 0) return 0f;
        int cols = Math.max(1, columns);
        float y = VERTICAL_PAD_DP;
        int i = 0;
        while (i < count) {
            int label = entry[i] ? -1 : i++;
            for (int c = 0; i < count && entry[i]; i++) {
                up[i] = y;
                column[i] = c;
                boolean lineEnds = ++c == cols || i + 1 == count || !entry[i + 1];
                if (!lineEnds) continue;
                y += height[i] + TILE_GAP_DP;
                c = 0;
            }
            if (label < 0) continue;
            up[label] = y;
            column[label] = 0;
            y += height[label] + TILE_GAP_DP;
        }
        return y - TILE_GAP_DP + VERTICAL_PAD_DP;
    }

    /**
     * The height the {@code count} rows placed by {@link #layout} ask of the card, {@code contentDp}
     * tall in all: {@link #LINES_SHOWN} lines of tiles at most, then they scroll. More than those
     * end on the gap over a whole line, the one nearest that height since labels shift the lines,
     * so none is cut along the card's edge.
     */
    static float wantedHeight(@NonNull float[] up, @NonNull float[] height, int count,
                              float contentDp, float tileHeightDp) {
        float lines = VERTICAL_PAD_DP + LINES_SHOWN * (tileHeightDp + TILE_GAP_DP);
        if (contentDp <= lines - TILE_GAP_DP + VERTICAL_PAD_DP) return contentDp;
        float best = lines;
        float off = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            float end = up[i] + height[i] + TILE_GAP_DP;
            if (Math.abs(end - lines) >= off) continue;
            off = Math.abs(end - lines);
            best = end;
        }
        return Math.min(contentDp, best);
    }

    /**
     * How far the results scroll so a row standing {@code up} from their bottom edge, {@code height}
     * tall, shows whole in a viewport {@code viewport} tall over content {@code content} tall:
     * {@code current} when it already does, else just far enough, keeping {@code slack} beside the
     * row so the next line peeks. Held to 0..the far end.
     */
    static float scrollToShow(float current, float up, float height, float content,
                              float viewport, float slack) {
        float max = Math.max(0f, content - viewport);
        float offset = current;
        if (up + height + slack > offset + viewport) offset = up + height + slack - viewport;
        if (up - slack < offset) offset = up - slack;
        return Math.max(0f, Math.min(max, offset));
    }

    /**
     * Where an arrow moves the selection among {@code count} rows placed by {@link #layout},
     * {@code entry} marking the tiles: up or down to the nearest tile of the next line that way,
     * left or right along the line. Labels are stepped over. No selection (-1) lands on the first
     * entry. Returns {@code current} when nothing stands that way.
     */
    static int step(int current, @NonNull Way way, @NonNull boolean[] entry, @NonNull float[] up,
                    @NonNull int[] column, int count) {
        if (current < 0 || current >= count) {
            for (int i = 0; i < count; i++) if (entry[i]) return i;
            return -1;
        }
        boolean line = way == Way.LEFT || way == Way.RIGHT;
        int best = current;
        float bestRise = Float.MAX_VALUE;
        int bestAside = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            if (!entry[i] || i == current) continue;
            float rise = way == Way.DOWN ? up[current] - up[i] : up[i] - up[current];
            int across = way == Way.LEFT ? column[current] - column[i] : column[i] - column[current];
            if (line ? rise != 0f || across <= 0 : rise <= 0f) continue;
            int aside = Math.abs(across);
            if (rise > bestRise || (rise == bestRise && aside >= bestAside)) continue;
            best = i;
            bestRise = rise;
            bestAside = aside;
        }
        return best;
    }

    /** Whether the count chip reads actions: the query starts with {@code >}. */
    static boolean countsActions(@NonNull String query) {
        return CommandPaletteRanking.Query.parse(query).actionsOnly;
    }

    /**
     * The letters a contact's circle shows: the first of the first and of the last word that start
     * with a letter; one alone in a script without capitals, whose letters would join. A name of no
     * letters (a bare number) shows {@code #}.
     */
    @NonNull
    static String initials(@NonNull String name) {
        String first = "";
        String last = "";
        for (String word : name.trim().split("\\s+")) {
            if (word.isEmpty() || !Character.isLetter(word.codePointAt(0))) continue;
            String letter = new String(Character.toChars(word.codePointAt(0))).toUpperCase(Locale.ROOT);
            if (first.isEmpty()) first = letter;
            else last = letter;
        }
        if (first.isEmpty()) return "#";
        return first.equals(first.toLowerCase(Locale.ROOT)) ? first : first + last;
    }
}
