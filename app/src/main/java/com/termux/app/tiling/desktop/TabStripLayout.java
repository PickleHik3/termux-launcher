package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * The window header's geometry (spec "Adaptive glass terminal tabs", section 02, with the header
 * decisions of 2026-11-29): every window's header holds its tabs (one for a single window), the
 * dot grip in the free space after them, and the window buttons (Minimize, Maximize, Close) or,
 * where those do not fit, one ⋯ that opens the window menu. Pure: the header applies the answer and
 * asks again whenever the width, the tabs or the shown one change.
 *
 * <p>The tabs follow the spec's algorithm ({@link #tabs}): one tab fills its room; two share it
 * equally while both keep the expanded width; otherwise the others are compact (glyph and ordinal)
 * and the shown one takes the rest, or the expanded width with the strip scrolling. An expanded tab
 * stops at {@link #EXPANDED_MAX_DP}, so the grip keeps the rest of the header.
 */
final class TabStripLayout {

    /** The header's height at 1× text, in dp: a 48dp touch row and 4dp above and below. */
    static final float HEADER_DP = 56f;
    /** A tab's touch row, which is also a button's square target, in dp. */
    static final float TARGET_DP = 48f;
    /** A tab's visible capsule, in dp at 1× text. */
    static final float CAPSULE_DP = 36f;
    /** The capsule's corner, in dp. */
    static final float CAPSULE_RADIUS_DP = 12f;
    /** The room each side of the header keeps from the window's edge, in dp. */
    static final float INSET_DP = 6f;
    /** The gap between two tabs, and between the tabs, the grip and the buttons, in dp. */
    static final float GAP_DP = 4f;
    /** The narrowest expanded tab (glyph and a useful piece of its folder), in dp at 1× text. */
    static final float EXPANDED_DP = 88f;
    /** The narrowest compact tab (glyph and ordinal), in dp: never under the 48dp target. */
    static final float COMPACT_DP = TARGET_DP;
    /** The widest an expanded tab grows, in dp: the rest of the header is the grip's. */
    static final float EXPANDED_MAX_DP = 220f;
    /** The least grip worth drawing and holding, in dp. */
    static final float GRIP_MIN_DP = 24f;
    /** How many window buttons stand at the header's right when they fit. */
    static final int BUTTONS = 3;
    /** A tab's label size, in sp. */
    static final float TEXT_SP = 12.5f;
    /** The largest the font scale grows the header, its tabs and their labels. */
    static final float TEXT_SCALE_CAP = 1.6f;

    /** The tabs in their room: each one's left and width (px, from the room's left), and whether it scrolls. */
    static final class Tabs {
        @NonNull final float[] lefts;
        @NonNull final float[] widths;
        /** Whether each tab shows its label (expanded) or only its glyph and ordinal (compact). */
        @NonNull final boolean[] expanded;
        /** The tabs' whole width, gaps included. */
        final float content;
        /** Whether the tabs are wider than their room: the strip scrolls. */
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

    /** The whole header across a window: the tabs' room, the grip and the controls, in px from its left. */
    static final class Header {
        @NonNull final Tabs tabs;
        /** The tabs' room: where they are drawn and scrolled. */
        final float tabsLeft;
        final float tabsRight;
        /** The grip's span; empty ({@code gripRight <= gripLeft}) when there is no room for one. */
        final float gripLeft;
        final float gripRight;
        /** Whether the three buttons show; false when they fold into one ⋯. */
        final boolean buttons;
        /** Where the controls (the buttons, or the ⋯) start; they end at the right inset. */
        final float controlsLeft;
        /** One control's square target, in px. */
        final float target;

        Header(@NonNull Tabs tabs, float tabsLeft, float tabsRight, float gripLeft, float gripRight,
               boolean buttons, float controlsLeft, float target) {
            this.tabs = tabs;
            this.tabsLeft = tabsLeft;
            this.tabsRight = tabsRight;
            this.gripLeft = gripLeft;
            this.gripRight = gripRight;
            this.buttons = buttons;
            this.controlsLeft = controlsLeft;
            this.target = target;
        }

        boolean hasGrip() {
            return gripRight > gripLeft;
        }

        /** How many controls stand at the right: {@link #BUTTONS}, or the one ⋯. */
        int controls() {
            return buttons ? BUTTONS : 1;
        }
    }

    private TabStripLayout() {}

    /** The font scale as the header follows it: at least 1, at most {@link #TEXT_SCALE_CAP}. */
    static float textScale(float fontScale) {
        float scale = fontScale > 0f ? fontScale : 1f;
        return Math.max(1f, Math.min(scale, TEXT_SCALE_CAP));
    }

    /** The header's height in px: {@link #HEADER_DP}, raised as the capsule grows with the text. */
    static float heightPx(float density, float fontScale) {
        return (HEADER_DP + CAPSULE_DP * (textScale(fontScale) - 1f)) * density;
    }

    /** The capsule's height in px: {@link #CAPSULE_DP}, grown with the text. */
    static float capsulePx(float density, float fontScale) {
        return CAPSULE_DP * textScale(fontScale) * density;
    }

    /** The narrowest expanded tab, in px: raised with the font scale. */
    static float expandedPx(float density, float fontScale) {
        return EXPANDED_DP * textScale(fontScale) * density;
    }

    /** The narrowest compact tab, in px: raised with the font scale, never under the target. */
    static float compactPx(float density, float fontScale) {
        return COMPACT_DP * textScale(fontScale) * density;
    }

    /**
     * The spec's layout of {@code count} tabs in {@code roomPx}, tab {@code shown} selected. The
     * expanded widths stop at {@link #EXPANDED_MAX_DP}; no target goes under {@link #COMPACT_DP}.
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
            // One tab fills its room (up to the widest), never under a target.
            widths[0] = Math.max(c, Math.min(room, max));
            expanded[0] = true;
        } else if (n == 2 && room >= 2f * e + g) {
            float each = Math.min((room - g) / 2f, max);
            widths[0] = each;
            widths[1] = each;
            expanded[0] = true;
            expanded[1] = true;
        } else {
            float others = (n - 1) * (c + g);
            float required = e + others;
            float selected = room >= required ? Math.min(room - others, max) : e;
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

    /**
     * The header of a window {@code widthPx} wide holding {@code count} tabs, tab {@code shown}
     * selected. The three buttons show while the tabs (unscrolled), a least grip and the buttons
     * all fit; below that they fold into one ⋯. The grip is the free space after the tabs.
     */
    @NonNull
    static Header header(float widthPx, int count, int shown, float density, float fontScale) {
        int n = Math.max(1, count);
        float width = Math.max(0f, widthPx);
        float inset = INSET_DP * density;
        float g = GAP_DP * density;
        float target = TARGET_DP * density;
        float gripMin = GRIP_MIN_DP * density;
        float e = expandedPx(density, fontScale);
        float c = compactPx(density, fontScale);
        float usable = Math.max(0f, width - 2f * inset);
        float tabsMin = n == 1 ? e : e + (n - 1) * (c + g);
        boolean buttons = usable >= tabsMin + g + gripMin + g + BUTTONS * target;
        float controls = (buttons ? BUTTONS : 1) * target;
        float controlsLeft = width - inset - controls;
        float tabRoom = Math.max(0f, usable - controls - g);
        // A least grip is kept while the shown tab still gets its expanded width beside it.
        float reserve = tabRoom - gripMin - g >= e ? gripMin + g : 0f;
        float room = tabRoom - reserve;
        Tabs tabs = tabs(room, n, shown, density, fontScale);
        float tabsRight = inset + Math.min(tabs.content, room);
        float gripLeft = tabsRight + g;
        float gripRight = controlsLeft - g;
        if (gripRight - gripLeft < gripMin) gripRight = gripLeft;
        return new Header(tabs, inset, tabsRight, gripLeft, gripRight, buttons, controlsLeft, target);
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
