package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The folded windows' tabs as floating glass pills in a row above a row-form control bar (the
 * developer's ask, 2026-12-03), pure: each pill {@link #HEIGHT_FACTOR} of the height a tab had in
 * the bar, sized to its content up to {@link #MAX_DP}, the whole row centred and never wider than
 * the bar. When they do not fit they shrink towards {@link FoldTabs#MIN_TAB_DP}, and past that
 * the window of tabs around the focused window plus a "+n" cell ({@link FoldTabs#window}), as the
 * row in the bar did. This row's height and gap are the one number the pills' view, its place and
 * the Workspaces' room above the bar all read.
 *
 * <p>Beside a rail the same pills stand in a column ({@link #columnLayout}), {@link #COLUMN_DP}
 * wide, stacked from the rail's top on the terminal's side; {@link #columnRoomPx} is the one
 * number the column's view, its place, the Workspaces' room and the palette's clearance read.
 */
public final class FoldTabRow {

    private FoldTabRow() {}

    /** A pill is this much of the height a tab had in the bar's glass. */
    public static final float HEIGHT_FACTOR = 0.7f;
    /** The air between two pills, and between the row and the bar: a title bar's floating-button gap. */
    public static final float GAP_DP = 4f;
    /** The longest a pill grows to for a long name, dp. */
    public static final float MAX_DP = 168f;

    /** The column's width beside a rail, dp: the same for every pill, so the room beside the rail does not move with the tabs. */
    public static final float COLUMN_DP = 104f;
    /** The least a pill shrinks to in a column that is too short for them whole, dp. */
    public static final float MIN_COLUMN_PILL_DP = 20f;

    /** A pill's height for tabs that were {@code oldHeightPx} tall. */
    public static float heightPx(float oldHeightPx) {
        return Math.round(Math.max(0f, oldHeightPx) * HEIGHT_FACTOR);
    }

    /** What the row takes above the bar: its pills and the air between it and the bar. */
    public static float roomPx(float pillHeightPx, float gapPx) {
        return Math.max(0f, pillHeightPx) + Math.max(0f, gapPx);
    }

    /** What the column takes beside a rail: its width and the air between it and the rail. */
    public static float columnRoomPx(float columnWidthPx, float gapPx) {
        return Math.max(0f, columnWidthPx) + Math.max(0f, gapPx);
    }

    /**
     * The pills of a column {@code availPx} tall for {@code count} tabs: {@code pillPx} tall each,
     * {@code gapPx} between two, from the top. Too many shrink towards {@code minPx}, then the
     * window around the focused tab ({@code anchor}) and a "+n" cell stand. In the result
     * {@code lefts} are the pills' tops and {@code widths} their heights.
     */
    @NonNull
    public static Layout columnLayout(int count, int anchor, float availPx, float pillPx, float gapPx, float minPx) {
        float[] natural = new float[Math.max(0, count)];
        java.util.Arrays.fill(natural, pillPx);
        float least = Math.min(minPx, pillPx);
        Layout l = layout(natural, count, anchor, availPx, gapPx, least, pillPx);
        if (l.slots() > 0) {
            float shift = l.lefts[0];
            for (int i = 0; i < l.lefts.length; i++) l.lefts[i] -= shift;
        }
        return l;
    }

    /**
     * How much further the palette's glass reaches above the bar's row while it is open, so its
     * content stands above the pills and not under them: their room, none when it is shut.
     */
    public static int paletteClearPx(boolean paletteOpen, int foldRowPx) {
        return paletteOpen ? Math.max(0, foldRowPx) : 0;
    }

    /** The row's pills: which tabs, where (x from the row's left), how wide. */
    public static final class Layout {
        public final int first;
        public final int shown;
        public final int hidden;
        /** Left and width per slot: the tabs shown, then the "+n" cell when any are hidden. */
        @NonNull public final float[] lefts;
        @NonNull public final float[] widths;

        Layout(int first, int shown, int hidden, @NonNull float[] lefts, @NonNull float[] widths) {
            this.first = first;
            this.shown = shown;
            this.hidden = hidden;
            this.lefts = lefts;
            this.widths = widths;
        }

        public int slots() {
            return shown + (hidden > 0 ? 1 : 0);
        }
    }

    /**
     * The pills for {@code count} tabs whose content wants {@code natural} px each, in a row at
     * most {@code rowPx} wide, {@code gapPx} between two, none shorter than {@code minPx} or
     * longer than {@code maxPx}; {@code anchor} is the focused window's place among the tabs.
     */
    @NonNull
    public static Layout layout(@NonNull float[] natural, int count, int anchor, float rowPx, float gapPx,
                                float minPx, float maxPx) {
        int fits = (int) Math.floor((rowPx + gapPx) / Math.max(1f, minPx + gapPx));
        // Every slot must fit: a row too narrow for a tab and "+n" holds "+n" alone, which still
        // reaches every window through the Workspace list.
        FoldTabs.Window window = count > 0 && count > fits && fits < 2
            ? new FoldTabs.Window(0, 0, count) : FoldTabs.window(count, anchor, rowPx, gapPx, minPx);
        float least = Math.min(minPx, Math.max(0f, rowPx));
        int slots = window.slots();
        float[] widths = new float[slots];
        float[] lefts = new float[slots];
        float sum = 0f;
        for (int i = 0; i < slots; i++) {
            boolean more = i >= window.shown;
            widths[i] = more ? least : Math.max(least, Math.min(maxPx, natural[window.first + i]));
            sum += widths[i];
        }
        float total = sum + gapPx * Math.max(0, slots - 1);
        if (total > rowPx && slots > 0) {
            float spare = 0f;
            for (int i = 0; i < slots; i++) spare += widths[i] - least;
            float cut = Math.min(1f, spare <= 0f ? 0f : (total - rowPx) / spare);
            sum = 0f;
            for (int i = 0; i < slots; i++) {
                widths[i] -= (widths[i] - least) * cut;
                sum += widths[i];
            }
            total = sum + gapPx * (slots - 1);
        }
        float x = Math.max(0f, (rowPx - total) / 2f);
        for (int i = 0; i < slots; i++) {
            lefts[i] = x;
            x += widths[i] + gapPx;
        }
        return new Layout(window.first, window.shown, window.hidden, lefts, widths);
    }
}
