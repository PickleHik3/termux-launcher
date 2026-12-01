package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * A tab group's tab bar on its window's top border (spec "The tiling wall", design A of the "Tab
 * group designs" board): it rides on the border, so it takes no rows from the window. It shrinks
 * like a browser's: every tab shows its icon and name while they fit; past that the shown tab keeps
 * its name and the others shrink to icons; past even that the bar scrolls, the shown tab kept whole.
 * Pure: the frame applies the answer and asks again whenever the width, the tabs or the shown one
 * change.
 */
final class TabStripLayout {

    /** A tab's capsule height, in dp at 1× text. */
    static final float BAR_DP = 26f;
    /** The bar's top below the frame's top edge, in dp: it reads as lying on the border. */
    static final float BAR_TOP_DP = 3f;
    /** The room the bar keeps from the window's sides, in dp, clear of its corners. */
    static final float SIDE_DP = 12f;
    /** The even padding between the bar's capsule row and the tabs inside it, in dp. */
    static final float ROW_PAD_DP = 3f;
    /** The gap between two tabs, in dp. */
    static final float GAP_DP = 4f;
    /** The narrowest tab that shows its name (glyph and a useful piece of it), in dp at 1× text. */
    static final float EXPANDED_DP = 88f;
    /** A tab shrunk to its icon, in dp at 1× text. */
    static final float COMPACT_DP = 32f;
    /** The widest a named tab grows, in dp. */
    static final float EXPANDED_MAX_DP = 220f;
    /** A tab's label size, in sp. */
    static final float TEXT_SP = 12f;
    /** The largest the font scale grows the bar, its tabs and their labels. */
    static final float TEXT_SCALE_CAP = 1.6f;

    /** What a touch lands on, for the cursor ({@link TilingTabStrip#partAt}). */
    static final int ON_NOTHING = 0;
    static final int ON_TAB = 1;
    /** The part that picks the whole window up: the window pill, or a tab bar's free space. */
    static final int ON_GRIP = 2;
    static final int ON_CONTROL = 3;

    /** The tabs in their room: each one's left and width (px, from the room's left), and whether it scrolls. */
    static final class Tabs {
        @NonNull final float[] lefts;
        @NonNull final float[] widths;
        /** Whether each tab shows its name (expanded) or only its icon (compact). */
        @NonNull final boolean[] expanded;
        /** The tabs' whole width, gaps included. */
        final float content;
        /** Whether the tabs are wider than their room: the bar scrolls. */
        final boolean scrolls;

        Tabs(@NonNull float[] lefts, @NonNull float[] widths, @NonNull boolean[] expanded, float content,
             boolean scrolls) {
            this.lefts = lefts;
            this.widths = widths;
            this.expanded = expanded;
            this.content = content;
            this.scrolls = scrolls;
        }
    }

    private TabStripLayout() {}

    /** The font scale as the bar follows it: at least 1, at most {@link #TEXT_SCALE_CAP}. */
    static float textScale(float fontScale) {
        float scale = fontScale > 0f ? fontScale : 1f;
        return Math.max(1f, Math.min(scale, TEXT_SCALE_CAP));
    }

    /** A tab's capsule height in px, grown with the text. */
    static float barPx(float density, float fontScale) {
        return BAR_DP * textScale(fontScale) * density;
    }

    /** The band along the window's top the bar stands in, px: its top offset and its capsules. */
    static float heightPx(float density, float fontScale) {
        return BAR_TOP_DP * density + barPx(density, fontScale);
    }

    /** The bar's room in a window {@code widthPx} wide: from {@link #SIDE_DP} to {@link #SIDE_DP} from its right. */
    static float roomPx(float widthPx, float density) {
        return Math.max(0f, widthPx - 2f * SIDE_DP * density);
    }

    /**
     * The tabs' room inside the capsule row, px: {@link #roomPx} less the row's padding on both
     * sides. The tabs start {@link #SIDE_DP} + {@link #ROW_PAD_DP} from the window's left.
     */
    static float tabsRoomPx(float widthPx, float density) {
        return Math.max(0f, roomPx(widthPx, density) - 2f * ROW_PAD_DP * density);
    }

    /** The tabs' height inside the row, px: the row's less its padding above and below. */
    static float tabPx(float density, float fontScale) {
        return barPx(density, fontScale) - 2f * ROW_PAD_DP * density;
    }

    /**
     * The capsule row's width, px: the tabs' content (or their room, when the bar scrolls) and
     * the padding on both sides; never wider than {@link #roomPx}, so a pane narrower than its
     * tabs gets a row as wide as the pane's room.
     */
    static float rowPx(@NonNull Tabs tabs, float widthPx, float density) {
        float inner = Math.min(tabs.content, tabsRoomPx(widthPx, density));
        return Math.min(roomPx(widthPx, density), inner + 2f * ROW_PAD_DP * density);
    }

    /** The narrowest named tab, in px: raised with the font scale. */
    static float expandedPx(float density, float fontScale) {
        return EXPANDED_DP * textScale(fontScale) * density;
    }

    /** A tab shrunk to its icon, in px: raised with the font scale. */
    static float compactPx(float density, float fontScale) {
        return COMPACT_DP * textScale(fontScale) * density;
    }

    /**
     * {@code count} tabs in {@code roomPx}, tab {@code shown} selected. Every tab is named and
     * shares the room equally while each keeps the named width ({@code room >= n·E + (n−1)·G});
     * below that the others shrink to icons and the shown one takes the rest, down to an icon (the
     * bar scrolls only then). Named widths stop at
     * {@link #EXPANDED_MAX_DP}.
     */
    @NonNull
    static Tabs tabs(float roomPx, int count, int shown, float density, float fontScale) {
        int n = Math.max(0, count);
        float[] lefts = new float[n];
        float[] widths = new float[n];
        boolean[] expanded = new boolean[n];
        if (n == 0) return new Tabs(lefts, widths, expanded, 0f, false);
        int sel = Math.max(0, Math.min(n - 1, shown));
        float room = Math.max(0f, roomPx);
        float e = expandedPx(density, fontScale);
        float c = compactPx(density, fontScale);
        float g = GAP_DP * density;
        float max = Math.max(e, EXPANDED_MAX_DP * density);
        if (n == 1) {
            widths[0] = Math.min(room, max);
            expanded[0] = true;
        } else if (room >= n * e + (n - 1) * g) {
            float each = Math.min((room - (n - 1) * g) / n, max);
            for (int i = 0; i < n; i++) {
                widths[i] = each;
                expanded[i] = true;
            }
        } else {
            float others = (n - 1) * (c + g);
            // Too narrow for them all: the others keep their icon's width and the shown tab takes
            // what is left, its name shortening down to its own icon. Only when even icons do not
            // fit does the bar scroll.
            float selected = Math.min(Math.max(room - others, c), max);
            for (int i = 0; i < n; i++) {
                widths[i] = i == sel ? selected : c;
                expanded[i] = i == sel;
            }
        }
        float x = 0f;
        for (int i = 0; i < n; i++) {
            lefts[i] = x;
            x += widths[i] + (i < n - 1 ? g : 0f);
        }
        return new Tabs(lefts, widths, expanded, x, x > room + 0.5f);
    }

    /** The tab under room x {@code x}, the bar scrolled by {@code scroll}; -1 between or past them. */
    static int tabAt(@NonNull Tabs tabs, float x, float scroll) {
        float cx = x + scroll;
        for (int i = 0; i < tabs.lefts.length; i++) {
            if (cx >= tabs.lefts[i] && cx < tabs.lefts[i] + tabs.widths[i]) return i;
        }
        return -1;
    }

    /**
     * The scroll that keeps tab {@code shown} whole in a room {@code roomPx} wide, moving
     * {@code scroll} as little as it can, and never past the tabs' ends.
     */
    static float scrollToShow(@NonNull Tabs tabs, int shown, float roomPx, float scroll) {
        if (tabs.lefts.length == 0) return 0f;
        float most = Math.max(0f, tabs.content - Math.max(0f, roomPx));
        int sel = Math.max(0, Math.min(tabs.lefts.length - 1, shown));
        float left = tabs.lefts[sel];
        float right = left + tabs.widths[sel];
        float s = scroll;
        if (right - s > roomPx) s = right - roomPx;
        if (left - s < 0f) s = left;
        return Math.max(0f, Math.min(most, s));
    }

    /** The scroll {@code scroll} kept inside the tabs' ends for a room {@code roomPx} wide. */
    static float clampScroll(@NonNull Tabs tabs, float roomPx, float scroll) {
        return Math.max(0f, Math.min(Math.max(0f, tabs.content - Math.max(0f, roomPx)), scroll));
    }

    /** The insertion slot (0..count) for {@code x} in the tabs' content: before the first tab whose middle is past it. */
    static int insertionAt(@NonNull Tabs tabs, float x) {
        int n = tabs.lefts.length;
        for (int i = 0; i < n; i++) {
            if (x < tabs.lefts[i] + tabs.widths[i] / 2f) return i;
        }
        return n;
    }
}
