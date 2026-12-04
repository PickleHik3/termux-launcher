package com.termux.app.controlbar;

import androidx.annotation.Nullable;

/**
 * The top status bar (#492, board "Home · status on top"), pure: one capsule {@link
 * StatusPlacement#TOP_BAR_DP} tall under Android's status bar, {@link #SIDE_MARGIN_DP} in from
 * each side, Home's pages pill at its start and the indicators at its end. It stands only while
 * status is on top and Home is in front. {@link TopStatusBarView} applies these answers.
 */
public final class TopStatusBar {

    private TopStatusBar() {}

    /** The air between the bar and each side of the screen, dp. */
    public static final float SIDE_MARGIN_DP = 12f;
    /**
     * The air inside the bar at each end, px: what its pills keep above and below, so each stands
     * as far from the end as from the top and its corner is concentric with the bar's.
     */
    public static float endPadPx(float barHeightPx, float density) {
        return ControlBarPlacement.edgeGapPx(0f, barHeightPx, PageSegments.heightPx(barHeightPx, density));
    }

    /** The air between the items of the row, dp: the indicators keep it from the pill before them. */
    public static final float GAP_DP = 8f;

    /** Whether the bar stands: status on top, Home in front, and the dock itself shown. */
    public static boolean shown(@Nullable String place, boolean home, boolean dockShown) {
        return StatusPlacement.TOP.equals(StatusPlacement.of(place)) && home && dockShown;
    }

    /** The bar's length across a window {@code windowPx} wide, px. */
    public static float widthPx(float windowPx, float density) {
        return Math.max(0f, windowPx - 2f * SIDE_MARGIN_DP * density);
    }

    /**
     * How far the bar stands below the top of the layer that holds it, px: {@link
     * StatusPlacement#topBarTopPx} from the window's top, less where the layer starts in it.
     * Android's status bar and cutout do not move with the keyboard, so neither does the bar.
     */
    public static int topInLayerPx(int statusBarPx, int cutoutBottomPx, int layerTopPx, float density) {
        return Math.max(0, StatusPlacement.topBarTopPx(statusBarPx, cutoutBottomPx, density) - layerTopPx);
    }
}
