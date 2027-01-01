package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * A Trmx pane's titlebar geometry ({@code docs/architecture/wall-and-workspaces.md}): one thin bar flush
 * with the pane's top edge, or its bottom edge when the bar is set to the bottom; the name or a
 * tab group's tabs on its left, the pane pill on its right; the pill's buttons and a tab's
 * Close pill float just off the bar, under it (over it when the bar is at the bottom). Pure: the
 * frame draws the answer and asks again only when its size or the look changes.
 *
 * <p>Coordinates are the frame's, in px from its top left.
 */
final class TitleBar {

    /** The bar's height at 1x text, in dp. */
    static final float BAR_DP = 18f;
    /** How far into the bar from the content its tint eases out, in dp ({@link #seamFade}). */
    static final float SEAM_FADE_DP = 6f;
    /** The largest the font scale grows the bar and its labels. */
    static final float TEXT_SCALE_CAP = 1.3f;
    /** The pane pill, in dp: a short capsule centred in the bar's height. */
    static final float PILL_WIDTH_DP = PanePill.WIDTH_DP;
    static final float PILL_HEIGHT_DP = PanePill.HEIGHT_DP;
    /** How far a press beside the pill still takes it, in dp. */
    static final float PILL_REACH_DP = 8f;
    /** The room the name (or the first tab) keeps from the pane's side, in dp. */
    static final float NAME_PAD_DP = 8f;
    /** The room between the tabs and the pill's reach, in dp. */
    static final float ROOM_GAP_DP = 4f;
    /** A floating button's size, the room between buttons, and the air between them and the bar, in dp. */
    static final float BUTTON_DP = 30f;
    static final float BUTTON_GAP_DP = 2f;
    static final float FLOAT_GAP_DP = 4f;
    /** How many buttons a tiled pane's pill grows into without Settings: minimise, maximise, float, close. */
    static final int BUTTONS = 4;
    /** How far a tab is pulled off its row before it tears away into a carry, in dp. */
    static final float TEAR_DP = 24f;
    /** The share of the pull a tab shows while it still holds to its row. */
    static final float STICK = 0.25f;

    /** A rectangle in the frame, px. */
    static final class Box {
        final float left;
        final float top;
        final float right;
        final float bottom;

        Box(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }

        float centerX() {
            return (left + right) / 2f;
        }

        float centerY() {
            return (top + bottom) / 2f;
        }

        boolean contains(float x, float y) {
            return x >= left && x < right && y >= top && y < bottom;
        }
    }

    private TitleBar() {}

    /** The font scale as the bar follows it: at least 1, at most {@link #TEXT_SCALE_CAP}. */
    static float textScale(float fontScale) {
        float scale = fontScale > 0f ? fontScale : 1f;
        return Math.max(1f, Math.min(scale, TEXT_SCALE_CAP));
    }

    /** The bar's height in px, grown with the text. */
    static float barPx(float density, float fontScale) {
        return BAR_DP * textScale(fontScale) * density;
    }

    /** The bar of a frame {@code width} x {@code height}: flush with its top, or its bottom when {@code atBottom}. */
    @NonNull
    static Box bar(float width, float height, float barPx, boolean atBottom) {
        float w = Math.max(0f, width);
        float h = Math.max(0f, height);
        float b = Math.min(Math.max(0f, barPx), h);
        return atBottom ? new Box(0f, h - b, w, h) : new Box(0f, 0f, w, b);
    }

    /**
     * As {@link #bar(float, float, float, boolean)}, a top bar standing {@code topOffsetPx} down the
     * frame: a bare pane reaches under the Workspace's top bar, and its own bar stands below that.
     */
    @NonNull
    static Box bar(float width, float height, float barPx, boolean atBottom, float topOffsetPx) {
        Box box = bar(width, height, barPx, atBottom);
        if (atBottom || topOffsetPx <= 0f) return box;
        float shift = Math.min(topOffsetPx, Math.max(0f, height) - box.bottom);
        return shift <= 0f ? box : new Box(box.left, box.top + shift, box.right, box.bottom + shift);
    }

    /** The bar's edge facing the pane's content, px. */
    static float contentEdgeY(@NonNull Box bar, boolean atBottom) {
        return atBottom ? bar.top : bar.bottom;
    }

    /**
     * The band of the bar beside the content across which its tint eases out, px: {@link #SEAM_FADE_DP}
     * at {@code density}, never more than half the bar. The bar and the body read as one slab of
     * glass, with no line between them (pong 2026-12-04: a hairline and the tint's hard edge drew a
     * dark seam there).
     */
    @NonNull
    static Box seamFade(@NonNull Box bar, boolean atBottom, float density) {
        float fade = Math.min(SEAM_FADE_DP * Math.max(0f, density), bar.height() / 2f);
        return atBottom ? new Box(bar.left, bar.top, bar.right, bar.top + fade)
            : new Box(bar.left, bar.bottom - fade, bar.right, bar.bottom);
    }

    /**
     * The pill's room from the bar's right inner edge, px: the name's room from the left
     * ({@link #NAME_PAD_DP}), counted from where the pane's corner of radius {@code cornerPx}
     * curves in at the pill's top, so a round corner never crowds it.
     */
    static float pillPadPx(float barPx, float cornerPx, float density) {
        float pillTop = Math.max(0f, (barPx - PILL_HEIGHT_DP * density) / 2f);
        return NameStripPolicy.leadPx(cornerPx, pillTop, 0f) + NAME_PAD_DP * density;
    }

    /** The pane pill of a frame {@code width} wide whose bar is {@code bar}. */
    @NonNull
    static Box pill(float width, @NonNull Box bar, float cornerPx, float density) {
        float right = Math.max(0f, width) - pillPadPx(bar.height(), cornerPx, density);
        float w = PILL_WIDTH_DP * density;
        float h = PILL_HEIGHT_DP * density;
        float cy = bar.centerY();
        return new Box(right - w, cy - h / 2f, right, cy + h / 2f);
    }

    /** Where a press takes the pill: the bar's height, from a little left of the pill to the frame's right. */
    @NonNull
    static Box pillTouch(float width, @NonNull Box bar, @NonNull Box pill, float density) {
        return new Box(Math.max(0f, pill.left - PILL_REACH_DP * density), bar.top, Math.max(0f, width), bar.bottom);
    }

    /**
     * Where the name or the first tab starts, px from the frame's left: {@link #NAME_PAD_DP} in from
     * where the pane's corner curves in at the icon's top, as the pill keeps from the right
     * ({@link #pillPadPx}), so a round corner never crowds the icon.
     */
    static float leadPx(float barPx, float cornerPx, float iconPx, float density) {
        float iconTop = Math.max(0f, (barPx - iconPx) / 2f);
        return NameStripPolicy.leadPx(cornerPx, iconTop, 0f) + NAME_PAD_DP * density;
    }

    /** The room the name or the tabs have, px: from {@code leadPx} to a gap short of the pill's reach. */
    static float roomPx(float leadPx, @NonNull Box pillTouch, float density) {
        return Math.max(0f, pillTouch.left - ROOM_GAP_DP * density - leadPx);
    }

    /** A row of {@code count} buttons' width, px. */
    static float buttonsWidthPx(float density, int count) {
        int n = Math.max(1, count);
        return n * BUTTON_DP * density + (n - 1) * BUTTON_GAP_DP * density;
    }

    /** The four buttons' row width, px. */
    static float buttonsWidthPx(float density) {
        return buttonsWidthPx(density, BUTTONS);
    }

    /**
     * The four buttons the pill grows into: just under the bar (over it when {@code atBottom}),
     * their right edge under the pill's, kept inside the frame's left where they fit.
     */
    @NonNull
    static Box buttons(float width, @NonNull Box bar, @NonNull Box pill, float density, boolean atBottom) {
        return buttons(width, bar, pill, density, atBottom, BUTTONS);
    }

    /** The {@code count} buttons a pane offers, placed as {@link #buttons(float, Box, Box, float, boolean)}. */
    @NonNull
    static Box buttons(float width, @NonNull Box bar, @NonNull Box pill, float density, boolean atBottom,
                       int count) {
        float w = buttonsWidthPx(density, count);
        float right = pill.right;
        float left = right - w;
        if (left < 0f && w <= Math.max(0f, width)) {
            left = 0f;
            right = w;
        }
        return floating(left, right, bar, density, atBottom);
    }

    /** A tab's Close pill: one button under the tab from {@code tabLeft} to {@code tabRight}, kept inside the frame. */
    @NonNull
    static Box closePill(float tabLeft, float tabRight, float width, @NonNull Box bar, float density,
                         boolean atBottom) {
        return tabControls(tabLeft, tabRight, width, bar, density, atBottom, 1);
    }

    /**
     * The shown tab's {@code count} buttons (Move, Rename, Close): a row under the tab from
     * {@code tabLeft} to {@code tabRight}, centred on it and kept inside the frame.
     */
    @NonNull
    static Box tabControls(float tabLeft, float tabRight, float width, @NonNull Box bar, float density,
                           boolean atBottom, int count) {
        float w = buttonsWidthPx(density, count);
        float half = w / 2f;
        float frame = Math.max(0f, width);
        float cx = (tabLeft + tabRight) / 2f;
        if (frame >= w) cx = Math.max(half, Math.min(frame - half, cx));
        return floating(cx - half, cx + half, bar, density, atBottom);
    }

    /**
     * The room the last tab of a tab group keeps at its trailing end for the pane pill, px: from
     * the pill's reach to the frame's right, and the gap before it. The pill sits inside that tab.
     */
    static float pillReservePx(float width, @NonNull Box pillTouch, float density) {
        return Math.max(0f, Math.max(0f, width) - pillTouch.left + ROOM_GAP_DP * density);
    }

    /**
     * The lit tab's corner radius, px: the pane's own corner ({@code cornerPx}), so the tab's
     * corners match the frame's, capped only by half the tab's {@code height}.
     */
    static float litRadiusPx(float cornerPx, float height) {
        return Math.max(0f, Math.min(cornerPx, Math.max(0f, height) / 2f));
    }

    /**
     * A Float's buttons placed outside it: {@code inside} (as {@link #buttons} or
     * {@link #tabControls} placed them) moved to the bar's far side, above a bar at the top and
     * below one at the bottom, when they fit between {@code roomTop} and {@code roomBottom} (the
     * room Floats stand in, the frame's coordinates); else {@code inside} as it is. NaN: no room
     * given, as a tiled pane's, whose buttons stay inside it.
     */
    @NonNull
    static Box outsideWhereRoom(@NonNull Box inside, @NonNull Box bar, float density, boolean atBottom,
                                float roomTop, float roomBottom) {
        if (Float.isNaN(roomTop) || Float.isNaN(roomBottom)) return inside;
        Box outside = floating(inside.left, inside.right, bar, density, !atBottom);
        return outside.top >= roomTop && outside.bottom <= roomBottom ? outside : inside;
    }

    @NonNull
    private static Box floating(float left, float right, @NonNull Box bar, float density, boolean atBottom) {
        float b = BUTTON_DP * density;
        float gap = FLOAT_GAP_DP * density;
        float top = atBottom ? bar.top - gap - b : bar.bottom + gap;
        return new Box(left, top, right, top + b);
    }

    /** How far a tab is pulled across its row before it tears away, px. */
    static float tearPx(float density) {
        return TEAR_DP * density;
    }

    /** Whether a tab pulled {@code dy} px across its row tears away into a carry. */
    static boolean tears(float dy, float tearPx) {
        return Math.abs(dy) >= tearPx;
    }

    /** The offset across the row a tab pulled {@code dy} px shows while it holds to its row. */
    static float held(float dy, float tearPx) {
        float most = Math.max(0f, tearPx) * STICK;
        return Math.max(-most, Math.min(most, dy * STICK));
    }

    /**
     * The tab a slide of tab {@code from} to insertion slot {@code slot} lands beside (its index),
     * and whether it goes before it: {@code {index, before ? 1 : 0}}; null when it stays where it is.
     */
    static int[] reorder(int from, int slot, int count) {
        if (from < 0 || from >= count || slot < 0 || slot > count) return null;
        if (slot == from || slot == from + 1) return null;
        return slot < from ? new int[] {slot, 1} : new int[] {slot - 1, 0};
    }

    /** How far from the tab row's ends a sliding finger starts to scroll it, in dp. */
    static final float EDGE_SCROLL_ZONE_DP = 28f;
    /** The most the row scrolls in one step, in dp (at the row's very end). */
    static final float EDGE_SCROLL_STEP_DP = 6f;

    /**
     * How far a tab row scrolls this step for a finger at {@code x} (the frame's) over a row from
     * {@code rowLeft} to {@code rowRight}: negative toward the left end, positive toward the right,
     * 0 in the middle; faster the closer to (or past) the end.
     */
    static float edgeScrollStepPx(float x, float rowLeft, float rowRight, float density) {
        float zone = Math.min(EDGE_SCROLL_ZONE_DP * density, Math.max(0f, (rowRight - rowLeft) / 2f));
        if (zone <= 0f) return 0f;
        float max = EDGE_SCROLL_STEP_DP * density;
        if (x < rowLeft + zone) return -max * Math.min(1f, (rowLeft + zone - x) / zone);
        if (x > rowRight - zone) return max * Math.min(1f, (x - (rowRight - zone)) / zone);
        return 0f;
    }

    /**
     * The one-shot grow of the buttons' slab {@code to} out of the pill {@code from}: its scale
     * about the slab's top left, then the shift of that corner to the pill's, as
     * {@code {scaleX, scaleY, translateX, translateY}}; the slab starts here and eases to
     * {@code {1, 1, 0, 0}}.
     */
    @NonNull
    static float[] growFrom(@NonNull Box from, @NonNull Box to) {
        float sx = to.width() > 0f ? Math.max(0f, Math.min(1f, from.width() / to.width())) : 1f;
        float sy = to.height() > 0f ? Math.max(0f, Math.min(1f, from.height() / to.height())) : 1f;
        return new float[] {sx, sy, from.left - to.left, from.top - to.top};
    }
}
