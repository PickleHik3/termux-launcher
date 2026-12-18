package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The folded panes' tabs (#487), pure: while Fold panes into tabs folds the Workspace the tabs
 * share their row equally with a gap between, and each reads "number · name", the name cut to
 * what fits.
 * Positions run along the row (x) or down the rail (y). Worked out when the tabs or the bar's size
 * change, never per draw.
 */
public final class FoldTabs {

    private FoldTabs() {}

    /** The separator between a tab's number and its window's name. */
    public static final String SEPARATOR = " · ";
    /** What stands for the part of a name cut off. */
    public static final String ELLIPSIS = "…";
    /** The room a tab's content keeps from its sides, and between its glyph and its label, in dp. */
    public static final float PAD_DP = 8f;
    public static final float LABEL_GAP_DP = 5f;
    /** The kind glyph's size on a tab, in dp: a pip's ({@link WindowPips#GLYPH_DP}). */
    public static final float GLYPH_DP = WindowPips.GLYPH_DP;

    /** The focused pane's capsule: its wash and rim, as alphas (0-255) of the bar's ink. */
    public static final int LIT_FILL = 0x2E;
    public static final int LIT_RIM = 0x8C;
    /** The lit capsule's rim, dp. */
    public static final float LIT_RIM_DP = 1f;

    /** The least a tab is long, in dp: with less room the tabs are a window of them and "+n". */
    public static final float MIN_TAB_DP = 48f;

    /**
     * Which tabs show: {@code shown} of them from {@code first}, and "+n" cells for the {@code
     * hidden} others (the Switcher's): {@code before} of them in a cell ahead of the tabs, the rest
     * ({@code after}) in a cell behind them, each cell on the side its tabs are hidden on.
     */
    public static final class Window {
        public final int first;
        public final int shown;
        public final int hidden;
        /** How many of the hidden tabs the cell ahead of the shown ones counts; 0: no such cell. */
        public final int before;
        /** How many the cell behind them counts; 0: no such cell. */
        public final int after;

        /** Every hidden tab in one cell behind the shown ones (the window pips' "+n"). */
        public Window(int first, int shown, int hidden) {
            this(first, shown, 0, hidden);
        }

        public Window(int first, int shown, int before, int after) {
            this.first = first;
            this.shown = shown;
            this.before = Math.max(0, before);
            this.after = Math.max(0, after);
            this.hidden = this.before + this.after;
        }

        /** The cells the line holds: a "+n" ahead when any hide there, the tabs, a "+n" behind. */
        public int slots() {
            return shown + (before > 0 ? 1 : 0) + (after > 0 ? 1 : 0);
        }

        /** Whether slot {@code slot} is the "+n" cell ahead of the tabs. */
        public boolean moreBefore(int slot) {
            return before > 0 && slot == 0;
        }

        /** Whether slot {@code slot} is the "+n" cell behind them. */
        public boolean moreAfter(int slot) {
            return after > 0 && slot == slots() - 1;
        }

        /** The tab index slot {@code slot} shows; meaningful only for a slot that is not "+n". */
        public int tabAt(int slot) {
            return first + slot - (before > 0 ? 1 : 0);
        }
    }

    /**
     * The tabs that show on a line {@code lengthPx} long, each at least {@code minPx}, {@code
     * gapPx} between two. All of them when they fit; else a window of them around the focused
     * pane's place ({@code anchor}, see {@link #anchor}) and one "+n" cell for the rest.
     */
    @NonNull
    public static Window window(int count, int anchor, float lengthPx, float gapPx, float minPx) {
        if (count <= 0) return new Window(0, 0, 0);
        int fit = (int) Math.floor((lengthPx + gapPx) / Math.max(1f, minPx + gapPx));
        if (fit >= count) return new Window(0, count, 0);
        int shown = Math.max(1, fit - 1);
        int first = Math.max(0, Math.min(count - shown, anchor - shown / 2));
        return new Window(first, shown, count - shown);
    }

    /**
     * {@link #window}, with each "+n" on the side its tabs are hidden on: those before the window in
     * a cell ahead of it, those after in a cell behind it. Hidden on both sides, the window gives one
     * more slot to the second cell; a line too short for a tab between two cells keeps one, on the
     * side that hides more (ahead on a tie).
     */
    @NonNull
    public static Window sided(int count, int anchor, float lengthPx, float gapPx, float minPx) {
        Window one = window(count, anchor, lengthPx, gapPx, minPx);
        if (one.hidden == 0) return one;
        int fit = (int) Math.floor((lengthPx + gapPx) / Math.max(1f, minPx + gapPx));
        int before = one.first;
        int after = count - one.first - one.shown;
        if (before == 0 || after == 0) return new Window(one.first, one.shown, before, after);
        int shown = fit - 2;
        if (shown < 1) {
            // No room for two cells and a tab between: one cell, on the side that hides more.
            return before >= after
                ? new Window(one.first, one.shown, one.hidden, 0)
                : new Window(one.first, one.shown, 0, one.hidden);
        }
        int first = Math.max(0, Math.min(count - shown, anchor - shown / 2));
        return new Window(first, shown, first, count - first - shown);
    }

    /**
     * Where the focused pane stands among the tabs: its own tab's index {@code focusedIndex} when
     * it has one; else its place is the first number missing from 1, 2, ... in {@code numbers}
     * (the tabs' own, ascending), the tab index the focused pane would sit before.
     */
    public static int anchor(@NonNull int[] numbers, int count, int focusedIndex) {
        if (focusedIndex >= 0 && focusedIndex < count) return focusedIndex;
        for (int i = 0; i < count; i++) if (numbers[i] != i + 1) return i;
        return count;
    }

    /** {@link #anchor(int[], int, int)} for tabs without the focused pane's. */
    public static int anchor(@NonNull int[] numbers, int count) {
        return anchor(numbers, count, -1);
    }

    /** Measures a label's length in px. */
    public interface Measure {
        float of(@NonNull String text);
    }

    /**
     * Tab {@code index} of {@code count} on a line from {@code start} to {@code end}, {@code gapPx}
     * between two: its start in {@code out[0]} and end in {@code out[1]}.
     */
    public static void cell(int index, int count, float start, float end, float gapPx, @NonNull float[] out) {
        int n = Math.max(1, count);
        float share = Math.max(0f, (end - start - gapPx * (n - 1)) / n);
        out[0] = start + index * (share + gapPx);
        out[1] = out[0] + share;
    }

    /**
     * Tab {@code number}'s label for {@code roomPx}: the number, then as much of {@code name} as
     * fits after {@link #SEPARATOR}, cut with {@link #ELLIPSIS}; the number alone when none of the
     * name fits; null when not even the number does (the glyph stands alone).
     */
    @Nullable
    public static String label(int number, @NonNull String name, float roomPx, @NonNull Measure measure) {
        String digits = Integer.toString(number);
        if (roomPx <= 0f || measure.of(digits) > roomPx) return null;
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return digits;
        String whole = digits + SEPARATOR + trimmed;
        if (measure.of(whole) <= roomPx) return whole;
        String prefix = digits + SEPARATOR;
        for (int keep = trimmed.length() - 1; keep >= 1; keep--) {
            String cut = prefix + trimmed.substring(0, keep).trim() + ELLIPSIS;
            if (measure.of(cut) <= roomPx) return cut;
        }
        return digits;
    }
}
