package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * The window header's geometry (spec "Adaptive glass terminal tabs", section 02, with the header
 * decisions of 2026-11-29): a tab group's header holds its tabs, a single window's its title (icon
 * and name, left-aligned, no capsule), then the drag handle (in the middle of a single window's
 * header, of the free space in a group's), and the window buttons (Minimize, Maximize when it
 * would change anything, Close), each in its own circle, or, where those do not fit, one ⋯ in it that opens the
 * window menu. Pure: the header applies the answer and asks again whenever the width, the tabs or
 * the shown one change.
 *
 * <p>The capsules keep one padding, {@link #INSET_DP}, from the window's top and sides, and their
 * corners are concentric with the window's ({@link #capsuleRadiusPx}).
 *
 * <p>The tabs follow the spec's algorithm ({@link #tabs}): one tab fills its room; while every tab
 * keeps the expanded width they all share it equally; otherwise the others are compact (glyph and
 * ordinal) and the shown one takes the rest, or the expanded width with the strip scrolling. The
 * shown tab is never wider than its room, so it is never cut. An expanded tab stops at
 * {@link #EXPANDED_MAX_DP}, so the grip keeps the rest of the header.
 */
final class TabStripLayout {

    /** A tab's touch row, which is also a button's square target, in dp. */
    static final float TARGET_DP = 48f;
    /** A tab's visible capsule, in dp at 1× text. */
    static final float CAPSULE_DP = 36f;
    /**
     * The one padding between the capsules and the window's edge, in dp: above them, before the
     * first and after the last control. The concentric corner takes the same inset.
     */
    static final float INSET_DP = 10f;
    /** The header's height at 1× text, in dp: the capsule and its padding above and below. */
    static final float HEADER_DP = CAPSULE_DP + 2f * INSET_DP;
    /** The least capsule corner, in dp, however square the window. */
    static final float CAPSULE_RADIUS_MIN_DP = 4f;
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
    /** The drag handle glyph's drawn width, in dp (Material drag_indicator laid flat: 16×10dp of its 24dp box). */
    static final float HANDLE_DP = 16f;
    /** The most window buttons that stand at the header's right when they fit. */
    static final int BUTTONS = 3;
    /** A tab's label size, in sp. */
    static final float TEXT_SP = 12.5f;
    /** The largest the font scale grows the header, its tabs and their labels. */
    static final float TEXT_SCALE_CAP = 1.6f;

    /** What a press on the header lands on ({@link #hit}). */
    static final int ON_NOTHING = 0;
    static final int ON_TAB = 1;
    static final int ON_GRIP = 2;
    static final int ON_CONTROL = 3;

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
        /** A single window's header: its one tab is a title (no capsule), the handle in the header's middle. */
        final boolean titled;
        /** The tabs' room: where they are drawn and scrolled. */
        final float tabsLeft;
        final float tabsRight;
        /** The grip's span; empty ({@code gripRight <= gripLeft}) when there is no room for one. */
        final float gripLeft;
        final float gripRight;
        /** The drag handle's centre, as drawn. */
        final float handleCentre;
        /** Where a press takes the grip: a 48dp target round the handle, inside the grip's span. */
        final float gripTouchLeft;
        final float gripTouchRight;
        /** Whether the window buttons show; false when they fold into one ⋯. */
        final boolean buttons;
        /** How many window buttons stand there when they show (2 or 3). */
        final int buttonCount;
        /** Where the controls' targets (the buttons, or the ⋯) start; their drawn circles end at the right inset. */
        final float controlsLeft;
        /** One control's square target, in px. */
        final float target;

        Header(@NonNull Tabs tabs, boolean titled, float tabsLeft, float tabsRight, float gripLeft, float gripRight,
               float handleCentre, float gripTouchLeft, float gripTouchRight,
               boolean buttons, int buttonCount, float controlsLeft, float target) {
            this.tabs = tabs;
            this.titled = titled;
            this.tabsLeft = tabsLeft;
            this.tabsRight = tabsRight;
            this.gripLeft = gripLeft;
            this.gripRight = gripRight;
            this.handleCentre = handleCentre;
            this.gripTouchLeft = gripTouchLeft;
            this.gripTouchRight = gripTouchRight;
            this.buttons = buttons;
            this.buttonCount = buttonCount;
            this.controlsLeft = controlsLeft;
            this.target = target;
        }

        boolean hasGrip() {
            return gripRight > gripLeft;
        }

        /** Where control {@code k}'s circle and icon are centred: the middle of its 48dp target. */
        float controlCenterX(int k) {
            return controlsLeft + target * (k + 0.5f);
        }

        /** Where the controls' targets end: the last circle's edge is at the right inset. */
        float controlsRight() {
            return controlsLeft + controls() * target;
        }

        /** How many controls stand at the right: the buttons, or the one ⋯. */
        int controls() {
            return buttons ? buttonCount : 1;
        }
    }

    private TabStripLayout() {}

    /** The font scale as the header follows it: at least 1, at most {@link #TEXT_SCALE_CAP}. */
    static float textScale(float fontScale) {
        float scale = fontScale > 0f ? fontScale : 1f;
        return Math.max(1f, Math.min(scale, TEXT_SCALE_CAP));
    }

    /** The header's height in px: the capsule (grown with the text) and {@link #INSET_DP} above and below. */
    static float heightPx(float density, float fontScale) {
        return capsulePx(density, fontScale) + 2f * INSET_DP * density;
    }

    /** The capsule's height in px: {@link #CAPSULE_DP}, grown with the text. */
    static float capsulePx(float density, float fontScale) {
        return CAPSULE_DP * textScale(fontScale) * density;
    }

    /**
     * A window button's glass circle diameter in px: the capsule's height, so the header's
     * {@link #INSET_DP} padding stays above and below it, centred on the icon.
     */
    static float buttonCirclePx(float density, float fontScale) {
        return capsulePx(density, fontScale);
    }

    /**
     * The capsules' corner in px, concentric with the window's corner {@code windowRadiusPx} (as
     * resolved for its size and the user's setting): that radius less the inset, never under
     * {@link #CAPSULE_RADIUS_MIN_DP} and never past half the capsule. Every capsule takes it.
     */
    static float capsuleRadiusPx(float windowRadiusPx, float density, float fontScale) {
        float concentric = Math.max(0f, windowRadiusPx) - INSET_DP * density;
        float most = capsulePx(density, fontScale) / 2f;
        return Math.min(most, Math.max(CAPSULE_RADIUS_MIN_DP * density, concentric));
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
     * The spec's layout of {@code count} tabs in {@code roomPx}, tab {@code shown} selected. Every
     * tab expands equally while each keeps the expanded width ({@code room >= n·E + (n−1)·G});
     * below that the others are compact. The expanded widths stop at {@link #EXPANDED_MAX_DP}; the
     * shown tab never outgrows the room.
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
            // One tab fills its room (up to the widest).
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
            float required = e + others;
            // Too narrow for them all, the shown tab keeps the expanded width (the strip scrolls),
            // but never more than the room: it is never cut.
            float selected = room >= required ? Math.min(room - others, max) : Math.min(e, room);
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

    /** {@link #header(float, int, int, int, float, float)} with all {@link #BUTTONS} buttons. */
    @NonNull
    static Header header(float widthPx, int count, int shown, float density, float fontScale) {
        return header(widthPx, count, shown, BUTTONS, density, fontScale);
    }

    /**
     * The header of a window {@code widthPx} wide holding {@code count} tabs, tab {@code shown}
     * selected, with {@code buttonCount} window buttons (Maximize stays out where it would change
     * nothing). The buttons show while the tabs (unscrolled), a least grip and the buttons all fit;
     * below that they fold into one ⋯. The grip is the free space after the tabs; in a group it
     * yields to tabs that can all expand and its handle stands in its middle. A single window
     * ({@code count} 1) is titled: its handle stands in the header's middle where its target
     * clears the title's least width and the controls, and the title takes the room before it.
     */
    @NonNull
    static Header header(float widthPx, int count, int shown, int buttonCount, float density, float fontScale) {
        int n = Math.max(1, count);
        int bc = Math.max(1, Math.min(BUTTONS, buttonCount));
        float width = Math.max(0f, widthPx);
        float inset = INSET_DP * density;
        float g = GAP_DP * density;
        float target = TARGET_DP * density;
        float gripMin = GRIP_MIN_DP * density;
        float e = expandedPx(density, fontScale);
        float c = compactPx(density, fontScale);
        float usable = Math.max(0f, width - 2f * inset);
        float tabsMin = n == 1 ? e : e + (n - 1) * (c + g);
        boolean buttons = usable >= tabsMin + g + gripMin + g + bc * target;
        float controls = (buttons ? bc : 1) * target;
        // The drawn circles end at the right inset, as the left content starts at it; the 48dp
        // targets overhang into the padding (or pull in when the circle outgrows them).
        float controlsLeft = width - inset - controls + (target - buttonCirclePx(density, fontScale)) / 2f;
        float tabRoom = Math.max(0f, controlsLeft - g - inset);
        float half = target / 2f;
        float room;
        // A single window's handle stands in the header's middle, moved only to stay clear of the
        // title's least width and of the controls; the title takes the room left of it.
        float handle = Float.NaN;
        if (n == 1) {
            float least = inset + e + g;
            float most = controlsLeft - g;
            if (most - least >= gripMin) {
                handle = least + half <= most - half
                    ? Math.max(least + half, Math.min(most - half, width / 2f)) : (least + most) / 2f;
                room = Math.max(least, handle - half) - g - inset;
            } else {
                room = tabRoom;
            }
        } else {
            float allExpanded = n * e + (n - 1) * g;
            float reserve;
            if (tabRoom >= allExpanded && tabRoom - gripMin - g < allExpanded) {
                // Every tab can show its label: they take the grip's least room.
                reserve = 0f;
            } else {
                // A least grip is kept while the shown tab still gets its expanded width beside it.
                reserve = tabRoom - gripMin - g >= e ? gripMin + g : 0f;
            }
            room = tabRoom - reserve;
        }
        Tabs tabs = tabs(room, n, shown, density, fontScale);
        float tabsRight = inset + Math.min(tabs.content, room);
        float gripLeft = tabsRight + g;
        float gripRight = controlsLeft - g;
        if (gripRight - gripLeft < gripMin) gripRight = gripLeft;
        float centre = gripRight > gripLeft ? (Float.isNaN(handle) ? (gripLeft + gripRight) / 2f : handle) : gripLeft;
        // The press that takes the handle: its 48dp target, inside the grip's span.
        float touchLeft = gripLeft;
        float touchRight = gripLeft;
        if (gripRight > gripLeft) {
            touchLeft = Math.max(gripLeft, centre - half);
            touchRight = Math.min(gripRight, centre + half);
        }
        return new Header(tabs, n == 1, inset, tabsRight, gripLeft, gripRight, centre, touchLeft, touchRight,
            buttons, bc, controlsLeft, target);
    }

    /**
     * What a press at header x {@code x} lands on, the tabs scrolled by {@code scroll}: a control's
     * index ({@code out[1]}) inside its 48dp square, a tab's index on its capsule, the grip on its
     * dots and their padding, else nothing. {@code out[0]} takes the kind ({@link #ON_TAB} …).
     */
    static void hit(@NonNull Header fit, float x, float scroll, @NonNull int[] out) {
        out[0] = ON_NOTHING;
        out[1] = -1;
        if (x >= fit.controlsLeft) {
            int k = (int) ((x - fit.controlsLeft) / fit.target);
            if (k >= 0 && k < fit.controls()) {
                out[0] = ON_CONTROL;
                out[1] = k;
            }
            return;
        }
        if (x >= fit.tabsLeft && x < fit.tabsRight) {
            float cx = x - fit.tabsLeft + scroll;
            for (int i = 0; i < fit.tabs.lefts.length; i++) {
                if (cx >= fit.tabs.lefts[i] && cx < fit.tabs.lefts[i] + fit.tabs.widths[i]) {
                    out[0] = ON_TAB;
                    out[1] = i;
                    return;
                }
            }
            return;
        }
        if (fit.hasGrip() && x >= fit.gripTouchLeft && x < fit.gripTouchRight) out[0] = ON_GRIP;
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
