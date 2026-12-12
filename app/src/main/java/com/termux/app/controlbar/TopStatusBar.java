package com.termux.app.controlbar;

import androidx.annotation.Nullable;

/**
 * The top status bar (#492, board "Home · status on top"), pure: one card wearing Global's Corners
 * (half its height at most; 2026-12-12, no longer always a capsule) as tall as its
 * items ({@link StatusPlacement#topBarDp}) under Android's status bar, {@link #SIDE_MARGIN_DP} in from
 * each side, the place and its marks at its start and the indicators at its end. It stands while
 * the layout in front has status on top, keyboard up or down. The top spot ({@link ControlBarView#topSpot}, {@link TopSpot}) applies these answers.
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

    /**
     * Whether the bar stands: the top row of the layout in front holds something (Home's over Home,
     * a Workspace's over its panes) and the dock itself is shown. It stays while typing: the
     * panes under it give the keyboard their bottom, never the bar its top.
     */
    public static boolean shown(boolean held, boolean dockShown) {
        return held && dockShown;
    }

    /** The bar's length across a pane {@code windowPx} wide, px. */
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
