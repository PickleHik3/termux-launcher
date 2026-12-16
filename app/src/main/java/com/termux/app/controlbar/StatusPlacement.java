package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where status stands (#492), pure: in the dock (its top row, today's look), on top (one unbroken
 * bar under Android's status bar: the Home pages on its left, the indicators and weather on its
 * right; no clock, media or notification icons), or hidden. Hidden keeps the last place shown, so
 * status comes back where it was. The top bar's geometry and the dock's thickness without its
 * status row are answered here; views only apply them.
 */
public final class StatusPlacement {

    private StatusPlacement() {}

    /** The stored places ({@code bar.status_place}). */
    public static final String DOCK = "dock";
    public static final String TOP = "top";
    public static final String HIDDEN = "hidden";

    /**
     * The top bar's least and most height, dp: as tall as its tallest item's least height
     * ({@link #topBarDp}), so status alone stands at {@link DockBands#STATUS_DP}.
     */
    public static final float MIN_TOP_BAR_DP = DockBands.STATUS_DP;
    public static final float MAX_TOP_BAR_DP = 91f;
    /** The air between the top bar and Android's status bar (or the camera cutout), dp. */
    public static final float TOP_GAP_DP = 8f;

    /** The stored place read leniently: anything unknown is {@link #DOCK}. */
    @NonNull
    public static String of(@Nullable String stored) {
        if (TOP.equals(stored)) return TOP;
        if (HIDDEN.equals(stored)) return HIDDEN;
        return DOCK;
    }

    /**
     * Where status stands on this install: the stored place when there is one; else, for an
     * install from before the Status row, what its Reading switch said ({@code bar.reading}): off
     * is {@link #HIDDEN}, on (or never touched) is {@link #DOCK}, today's look either way.
     */
    @NonNull
    public static String resolve(@Nullable String storedPlace, boolean readingShown) {
        if (storedPlace != null) return of(storedPlace);
        return readingShown ? DOCK : HIDDEN;
    }

    /** Whether status is shown anywhere: the value {@code bar.reading} keeps beside the place. */
    public static boolean shown(@Nullable String place) {
        return !HIDDEN.equals(of(place));
    }

    /** Whether the dock keeps its status row (its top row and the Home button). */
    public static boolean inDock(@Nullable String place) {
        return DOCK.equals(of(place));
    }

    /**
     * The last place status was shown, after a move to {@code next}: {@code next} itself when it
     * shows status, else what was remembered ({@link #DOCK} when nothing was).
     */
    @NonNull
    public static String lastShown(@Nullable String next, @Nullable String remembered) {
        String place = of(next);
        if (!HIDDEN.equals(place)) return place;
        String kept = of(remembered);
        return HIDDEN.equals(kept) ? DOCK : kept;
    }

    /** The top bar's top edge, px: below Android's status bar and the camera cutout, by {@link #TOP_GAP_DP}. */
    public static int topBarTopPx(int statusBarPx, int cutoutBottomPx, float density) {
        return Math.max(Math.max(0, statusBarPx), Math.max(0, cutoutBottomPx)) + Math.round(TOP_GAP_DP * density);
    }

    /**
     * The top bar's height for the items of a top row, dp: the tallest least height among them
     * ({@link DockBands#leastDp}; the row is one line), held to {@link #MIN_TOP_BAR_DP} to
     * {@link #MAX_TOP_BAR_DP}; the least with none.
     */
    public static float topBarDp(@Nullable java.util.List<com.termux.app.controlbar.dock.DockItem> top) {
        float tallest = MIN_TOP_BAR_DP;
        if (top != null) {
            for (com.termux.app.controlbar.dock.DockItem item : top) tallest = Math.max(tallest, DockBands.leastDp(item));
        }
        return Math.min(MAX_TOP_BAR_DP, tallest);
    }

    /**
     * The top bar's height, px, for a top row of items {@code dp} tall ({@link #topBarDp}): the row
     * and no more. The Dock's card keeps its inside air ({@link ControlBarPlacement#INSIDE_AIR_DP})
     * round its rows; the top bar, a band of its own, drops it, and its items keep only their own
     * ({@link DockButtonRows#ITEM_AIR_DP}) from its edges, at their size.
     */
    public static int topBarHeightPx(float dp, float density) {
        return Math.round(Math.max(0f, dp - 2f * ControlBarPlacement.INSIDE_AIR_DP) * density);
    }

    /**
     * How thick a two-row Home dock stands, dp: both rows with status in it, its app row alone
     * (with the card's padding) without. Other forms and places are untouched.
     */
    public static float homeDockThicknessDp(boolean statusInDock) {
        return statusInDock ? ControlBarPlacement.HOME_HEIGHT_DP
            : 2 * ControlBarPlacement.PAD_DP + ControlBarPlacement.HOME_BOTTOM_ROW_DP;
    }
}
