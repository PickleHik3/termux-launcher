package com.termux.app.controlbar;


/**
 * The top status bar (#492, board "Home · status on top"), pure: one card wearing Global's Corners
 * (half its height at most; 2026-12-12, no longer always a capsule) as tall as its
 * items ({@link StatusPlacement#topBarDp}) under Android's status bar, Margin in from each side
 * (Floating), or full width from the screen's top behind Android's status bar (Docked, spec
 * one-bar-geometry-2026-12-13), the place and its marks at its start and the indicators at its end. It stands while
 * the layout in front has status on top, keyboard up or down. The top spot ({@link ControlBarView#topSpot}, {@link TopSpot}) applies these answers.
 */
public final class TopStatusBar {

    private TopStatusBar() {}

    /**
     * The air inside the bar at each end, px: its items' own ({@link DockButtonRows#ITEM_AIR_DP}),
     * the same as above and below them ({@link StatusPlacement#topBarHeightPx}).
     */
    public static float endPadPx(float density) {
        return DockButtonRows.ITEM_AIR_DP * density;
    }

    /**
     * {@link #endPadPx(float)} at a Docked bar's ends, which are the screen's own: with its items
     * {@code insetPx} under the screen's top, wide enough that a piece with corners of
     * {@code pieceCornerPx} stands clear of the screen's round corner ({@code screenCornerPx}).
     */
    public static float dockedEndPadPx(int insetPx, float pieceCornerPx, float screenCornerPx, float density) {
        // The screen's curve is symmetric: the room from the side for a piece so far from the top.
        return Math.max(endPadPx(density), com.termux.app.chrome.FullScreenCornerPolicy.cornerClearGapPx(
            insetPx + Math.round(endPadPx(density)), pieceCornerPx, screenCornerPx));
    }

    /**
     * Whether the bar stands: the top row of the layout in front holds something (Home's over Home,
     * a Workspace's over its panes) and the dock itself is shown. It stays while typing: the
     * panes under it give the keyboard their bottom, never the bar its top.
     */
    public static boolean shown(boolean held, boolean dockShown) {
        return held && dockShown;
    }

    /**
     * The room a Docked bar reaches up behind Android's status bar and cutout, px: what its items
     * stand under, as a Floating bar stands under it.
     */
    public static int dockedInsetPx(int statusBarPx, int cutoutBottomPx) {
        return Math.max(Math.max(0, statusBarPx), Math.max(0, cutoutBottomPx));
    }

    /**
     * {@link #dockedInsetPx(int, int)}, or in Full screen with the items risen past the camera
     * ({@link TopBarCamera}) the air a Floating bar keeps above it: both forms' items stand on one line.
     */
    public static int dockedInsetPx(int statusBarPx, int cutoutBottomPx, boolean rises, float density) {
        return rises ? StatusPlacement.topBarTopPx(statusBarPx, 0, density) : dockedInsetPx(statusBarPx, cutoutBottomPx);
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
