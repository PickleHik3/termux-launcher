package com.termux.app.controlbar;

/**
 * A wall page under a row-form bar riding the keyboard with the bar (the Assistant's composer),
 * pure. The bar rides the stack by its translation ({@link ControlBarPlacement#rideTyPx}); the page
 * cannot be laid out on every frame, so while the bar rides it is laid out once, low enough that
 * the bar's drawn top never goes under it ({@link #laidOutInsetPx}), and its shape ends at the
 * bar's drawn top on each frame ({@link #cutPx}): a transform of its outline, with the content at
 * its foot translated the same. When the bar lands the page is laid out at its rest, the same
 * number the bar's top lands on, so the cut is 0 there and nothing moves.
 */
public final class PageKeyboardRide {

    private PageKeyboardRide() {}

    /**
     * Where the page is laid out above the wall's bottom: its rest's inset, or while the bar rides
     * ({@code riding}) no higher than the lowest the bar's drawn top goes on the way
     * ({@code rideFloorPx}), so the cut alone carries its bottom.
     */
    public static int laidOutInsetPx(int restInsetPx, boolean riding, int rideFloorPx) {
        int rest = Math.max(0, restInsetPx);
        return riding ? Math.min(rest, Math.max(0, rideFloorPx)) : rest;
    }

    /**
     * How far above its laid-out bottom ({@code laidOutInsetPx} above the wall's bottom; negative
     * before its first layout) the page's shape ends on a frame whose bar top is drawn
     * {@code barTopAbovePx} up: to the bar's top, 0 where the page already ends above it.
     */
    public static int cutPx(int laidOutInsetPx, float barTopAbovePx) {
        if (laidOutInsetPx < 0 || Float.isNaN(barTopAbovePx)) return 0;
        return Math.max(0, Math.round(barTopAbovePx) - laidOutInsetPx);
    }

    /** Where the page's shape is drawn to end above the wall's bottom: its layout and its cut. */
    public static int drawnInsetPx(int laidOutInsetPx, int cutPx) {
        return Math.max(0, laidOutInsetPx) + Math.max(0, cutPx);
    }
}
