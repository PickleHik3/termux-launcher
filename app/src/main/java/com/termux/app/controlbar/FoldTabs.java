package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The folded windows' tabs (#487) in the bar's row (spec terl-tiling-rework, decision 7), pure:
 * with the keyboard up and Fold into tabs the tabs take the Workspace's row whole, sharing it
 * equally with a gap between, and each reads "number · name", the name cut to what fits.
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

    /** The least a tab is long, in dp: with less room the tabs are a window of them and "+n". */
    public static final float MIN_TAB_DP = 48f;

    /**
     * Which tabs show: {@code shown} of them from {@code first}, and a "+n" cell for the {@code
     * hidden} others (the Switcher's), which takes the last slot of the line.
     */
    public static final class Window {
        public final int first;
        public final int shown;
        public final int hidden;

        public Window(int first, int shown, int hidden) {
            this.first = first;
            this.shown = shown;
            this.hidden = hidden;
        }

        /** The cells the line holds: the tabs shown, and "+n" when any are hidden. */
        public int slots() {
            return shown + (hidden > 0 ? 1 : 0);
        }
    }

    /**
     * The tabs that show on a line {@code lengthPx} long, each at least {@code minPx}, {@code
     * gapPx} between two. All of them when they fit; else a window of them around the focused
     * window's place ({@code anchor}, see {@link #anchor}) and one "+n" cell for the rest.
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
     * Where the focused window stands among the tabs: the focused window has no tab, so its place
     * is the first number missing from 1, 2, ... in {@code numbers} (the tabs' own, ascending);
     * the tab index the focused window would sit before.
     */
    public static int anchor(@NonNull int[] numbers, int count) {
        for (int i = 0; i < count; i++) if (numbers[i] != i + 1) return i;
        return count;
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
