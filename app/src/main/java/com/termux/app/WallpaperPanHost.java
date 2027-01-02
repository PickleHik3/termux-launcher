package com.termux.app;

import androidx.annotation.NonNull;

/** Where the user is on the map of places, and what shows the wallpaper. */
final class WallpaperPanHost implements com.termux.app.chrome.WallpaperPan.Host {
    @NonNull private final TermuxActivity mActivity;

    WallpaperPanHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    /** Home's row where it stands now: a page from 0, -1 the Assistant's. */
    private float homeColumn() {
        com.termux.app.wall.PaneWallController wall = mActivity.mPaneWallController;
        return wall == null ? 0f : wall.rowPosition() - wall.homeRowStop(0);
    }

    @Override public float column() {
        return mActivity.mTilingDesktop == null ? homeColumn() : com.termux.app.wall.WallMap.column(homeColumn(),
            homePages(), stackLevel(0), stackLevel(1), stackShare(), mActivity.mStackAxis.sideways(), mActivity.mTilingDesktop);
    }

    @Override public float row() {
        return com.termux.app.wall.WallMap.row(homeColumn(),
            mActivity.mTilingDesktop == null ? 0 : mActivity.mTilingDesktop.assistantStandsBy(), stackLevel(0), stackLevel(1),
            stackShare(), mActivity.mStackAxis.sideways(), mActivity.mStackFirstLevel);
    }

    /** The level of the place the stack leaves (0), or of the one it is on the way to (1). */
    private int stackLevel(int next) {
        return mActivity.mStackStep.levelAt((int) Math.max(0f, mActivity.mStackPosition) + next, mActivity.mStackAxis);
    }

    private float stackShare() {
        float position = Math.max(0f, mActivity.mStackPosition);
        return position - (int) position;
    }

    /** Home's pages in its row, without the Assistant's; none where there is no Home. */
    @Override public int homePages() {
        return mActivity.homePagesInRow();
    }

    @NonNull @Override public com.termux.app.chrome.WallpaperFrame frame() {
        return mActivity.mWallpaperFrame;
    }

    @Override public int widthPx() {
        return mActivity.getResources().getDisplayMetrics().widthPixels;
    }

    @Override public int heightPx() {
        return mActivity.getResources().getDisplayMetrics().heightPixels;
    }

    @Override public boolean reducedMotion() {
        return mActivity.isReducedMotionEnabled();
    }

    @Override public float springTime() {
        return com.termux.app.AnimationSpeed.springTime(mActivity);
    }

    @Override public void placed(float column, float row) {
        mActivity.placeLayeredPhoto(mActivity.mWallpaperParallax.offsetPx());
        if (mActivity.mScene == null) return;
        mActivity.mScene.setBehindShare(mActivity.behindShare());
        // How far along its row the place stands; beside Home, Workspace 1 ends the row.
        int stops = homePages() + (mActivity.mPaneWallController == null ? 0 : mActivity.mPaneWallController.homeRowStop(0))
            + (mActivity.mStackAxis.sideways() && mActivity.mStackLastLevel > 0 ? 1 : 0);
        mActivity.mScene.setPageOffset(com.termux.app.wall.WallParallax.pageFraction(
            column + (mActivity.mPaneWallController == null ? 0 : mActivity.mPaneWallController.homeRowStop(0)), stops));
        boolean drifts = mActivity.sceneDriftAllowed();
        // A scene goes down by its own reach, not the managed still's: an app-only shader or a framed
        // video has no still to read it from.
        mActivity.mScene.setRow(drifts, row);
        com.termux.app.terminal.StarSkyFeed.setRow(drifts, row, heightPx());
        // Across it follows its still's pan; with none it has the standard reach to itself.
        boolean still = mActivity.mWallpaperFrame.sparePx() > 0 || mActivity.mWallpaperFrame.panLeftPx() > 0;
        mActivity.setScenePanPx(still ? mActivity.mWallpaperParallax.offsetPx()
            : com.termux.app.chrome.scene.SceneController.panAcrossPx(drifts, widthPx(), column));
    }

    @Override public void restsAt(float acrossPx, float downPx) {
        if (mActivity.mChrome == null || !mActivity.mChrome.ink().standOn(Math.round(acrossPx), Math.round(downPx))) return;
        // A crossing between Home and the Assistant has brought the arriving page's ink along; its settle, just
        // after this frame, looks again. Asked here, the bar would take the ink of the page it left for a frame.
        if (!mActivity.mPageSlide.running()) mActivity.inkOnPicture();
    }

    @Override public void redraw(boolean pagesReaimed) {
        mActivity.redrawWallpaperReaders(pagesReaimed);
    }
}
