package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The folded panes' tabs as floating glass capsules in a row above a row-form control bar, pure
 * (spec dock-folders-workspace-view-2026-12-16): each capsule {@link #HEIGHT_FACTOR} of the height
 * a tab had in the bar, the row as wide as the Dock ({@link #sidePx}), every capsule an equal share
 * of it ({@link #fill}), so two fill the row on a first split and they shrink as panes come. Below
 * {@link FoldTabs#MIN_TAB_DP} each, the window of tabs around the focused pane stands with a "+n"
 * cell on each side tabs hide on ({@link FoldTabs#sided}). A capsule's corner follows the panes' ({@link #cornerPx}). This
 * row's height and gap are the one number the capsules' view, its place and a folded Workspace's
 * reserve ({@link #reserve}) all read.
 *
 * <p>Beside a rail the same pills stand in a column ({@link #columnLayout}), {@link #COLUMN_DP}
 * wide, stacked from where the windows start on the terminal's side; {@link #columnRoomPx} is the one
 * number the column's view, its place, the folded Workspace's reserve and the palette's clearance read.
 */
public final class FoldTabRow {

    private FoldTabRow() {}

    /** A pill is this much of the height a tab had in the bar's glass. */
    public static final float HEIGHT_FACTOR = 0.7f;
    /** The capsules' arrival and leaving: how long, and how far they rise from the Dock. */
    public static final long ARRIVE_MS = 180L;
    public static final float RISE_DP = 6f;

    /** The air between two pills, and between the row and the bar: a title bar's floating-button gap. */
    public static final float GAP_DP = 4f;

    /** The column's width beside a rail, dp: the same for every pill, so the room beside the rail does not move with the tabs. */
    public static final float COLUMN_DP = 104f;
    /** The least a pill shrinks to in a column that is too short for them whole, dp. */
    public static final float MIN_COLUMN_PILL_DP = 20f;

    /**
     * The row's inset from each screen side, px: the bar's own side margin ({@code marginPx}), so a
     * Floating Dock's row is its card's width; a Docked Dock runs edge to edge, so its row keeps at
     * least {@code leastDockedPx} (the pinned apps' least inset) from each side.
     */
    public static int sidePx(boolean docked, int marginPx, int leastDockedPx) {
        int margin = Math.max(0, marginPx);
        return docked ? Math.max(margin, Math.max(0, leastDockedPx)) : margin;
    }

    /** A capsule's corner radius: the panes' {@code paneRadiusPx}, at most half its {@code heightPx}. */
    public static float cornerPx(float paneRadiusPx, float heightPx) {
        return Math.max(0f, Math.min(paneRadiusPx, heightPx / 2f));
    }

    /**
     * The capsules for {@code count} tabs in a row {@code rowPx} wide, {@code gapPx} between two:
     * every slot an equal share of the row, from its left edge to its right. All of them while each
     * share is at least {@code minPx}; else a window of them around the focused tab ({@code anchor})
     * and a "+n" cell on each side tabs hide on ({@link FoldTabs#sided}); a row too narrow for a tab
     * and "+n" holds "+n" alone.
     */
    @NonNull
    public static Layout fill(int count, int anchor, float rowPx, float gapPx, float minPx) {
        int fits = (int) Math.floor((rowPx + gapPx) / Math.max(1f, minPx + gapPx));
        FoldTabs.Window window = count > 0 && count > fits && fits < 2
            ? new FoldTabs.Window(0, 0, count) : FoldTabs.sided(count, anchor, rowPx, gapPx, minPx);
        int slots = window.slots();
        float[] lefts = new float[slots];
        float[] widths = new float[slots];
        float[] cell = new float[2];
        for (int i = 0; i < slots; i++) {
            FoldTabs.cell(i, slots, 0f, Math.max(0f, rowPx), gapPx, cell);
            lefts[i] = cell[0];
            widths[i] = cell[1] - cell[0];
        }
        return new Layout(window, lefts, widths);
    }

    /** A pill's height for tabs that were {@code oldHeightPx} tall. */
    public static float heightPx(float oldHeightPx) {
        return Math.round(Math.max(0f, oldHeightPx) * HEIGHT_FACTOR);
    }

    /** What the row takes above the bar: its pills and the air between it and the bar. */
    public static float roomPx(float pillHeightPx, float gapPx) {
        return Math.max(0f, pillHeightPx) + Math.max(0f, gapPx);
    }

    /**
     * The capsules' room a folded Workspace keeps ({@link com.termux.app.tiling.KeyboardFold.Reserve}):
     * the row's room under its panes, or beside a rail the column's on the rail's side. It follows
     * the bar's form alone, never the place in front or the bar's showing (a full-screen page never
     * folds), so a trip Home or a swipe to another Workspace resizes nothing.
     */
    @NonNull
    public static com.termux.app.tiling.KeyboardFold.Reserve reserve(boolean rail, boolean railOnLeft,
                                                                     float rowRoomPx, float columnRoomPx) {
        if (!rail) return new com.termux.app.tiling.KeyboardFold.Reserve(0f, 0f, rowRoomPx);
        return railOnLeft ? new com.termux.app.tiling.KeyboardFold.Reserve(columnRoomPx, 0f, 0f)
            : new com.termux.app.tiling.KeyboardFold.Reserve(0f, columnRoomPx, 0f);
    }

    /** How the capsules change at a sync ({@link #motion}). */
    public enum Motion {
        /** Shown or hidden at once, or no change. */
        NONE,
        /** They fade in and rise: the Workspace in front folded. */
        ARRIVE,
        /** They fade out and sink: the Workspace in front is back to one pane. */
        LEAVE
    }

    /** No place yet: the bar has no rows. */
    public static final int NO_PLACE = Integer.MIN_VALUE;

    /**
     * The capsules arrive and leave with their own Workspace's fold, once each: its first split, its
     * last pane back alone. {@code placeBefore} and {@code placeNow} name the place in front (Home
     * and each Workspace one number each); a change of place (Home, another Workspace) shows or
     * hides them at once, so coming back to a folded Workspace does not play the arrival again.
     */
    @NonNull
    public static Motion motion(int placeBefore, boolean foldedBefore, int placeNow, boolean foldedNow) {
        if (placeBefore != placeNow || foldedBefore == foldedNow) return Motion.NONE;
        return foldedNow ? Motion.ARRIVE : Motion.LEAVE;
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
        Layout l = fit(natural, count, anchor, availPx, gapPx, least, pillPx);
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
        /** Which slots are tabs and which "+n" ({@link FoldTabs.Window#moreBefore}, {@code moreAfter}). */
        @NonNull public final FoldTabs.Window window;
        /**
         * Left and width per slot, in order along the line: the "+n" cell ahead when tabs hide
         * there, the tabs shown, the "+n" cell behind when tabs hide there.
         */
        @NonNull public final float[] lefts;
        @NonNull public final float[] widths;

        Layout(@NonNull FoldTabs.Window window, @NonNull float[] lefts, @NonNull float[] widths) {
            this.window = window;
            this.first = window.first;
            this.shown = window.shown;
            this.hidden = window.hidden;
            this.lefts = lefts;
            this.widths = widths;
        }

        public int slots() {
            return window.slots();
        }
    }

    /**
     * The column's pills for {@code count} tabs wanting {@code natural} px each, in at most
     * {@code rowPx}, {@code gapPx} between two, none shorter than {@code minPx} or longer than
     * {@code maxPx}; {@code anchor} is the focused pane's place among the tabs.
     */
    @NonNull
    private static Layout fit(@NonNull float[] natural, int count, int anchor, float rowPx, float gapPx,
                                float minPx, float maxPx) {
        int fits = (int) Math.floor((rowPx + gapPx) / Math.max(1f, minPx + gapPx));
        // Every slot must fit: a row too narrow for a tab and "+n" holds "+n" alone, which still
        // reaches every window through the Workspace list.
        FoldTabs.Window window = count > 0 && count > fits && fits < 2
            ? new FoldTabs.Window(0, 0, count) : FoldTabs.sided(count, anchor, rowPx, gapPx, minPx);
        float least = Math.min(minPx, Math.max(0f, rowPx));
        int slots = window.slots();
        float[] widths = new float[slots];
        float[] lefts = new float[slots];
        float sum = 0f;
        for (int i = 0; i < slots; i++) {
            boolean more = window.moreBefore(i) || window.moreAfter(i);
            widths[i] = more ? least : Math.max(least, Math.min(maxPx, natural[window.tabAt(i)]));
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
        return new Layout(window, lefts, widths);
    }
}
