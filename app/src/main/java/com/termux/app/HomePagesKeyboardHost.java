package com.termux.app;

import androidx.annotation.NonNull;

final class HomePagesKeyboardHost
        implements com.termux.app.place.HomePagesKeyboard.Host {
    @NonNull private final TermuxActivity mActivity;

    HomePagesKeyboardHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public float shift() { return mActivity.mWidgetPaneController.homePageShiftFraction(); }
    @Override public boolean settling() { return mActivity.mWidgetPaneController.isHomePageSettling(); }
    @Override public int pageIndex() { return mActivity.mWidgetPaneController.homePageIndex(); }
    @NonNull @Override public com.termux.app.wall.WallPages pages() { return mActivity.wallPages(); }
    @Override public int revision() { return mActivity.pageLayoutsRevision(); }
    @Override public int keyboardOf(int pageId) { return mActivity.homePageKeyboard(pageId); }
    @Override public boolean wallSlides() { return mActivity.mPageSlide.running(); }
    @Override public void ride(int leaving, int arriving, float progress, int leavesDirection) {
        mActivity.mKeyboardRenderer.setHomePageKeyboards(leaving, arriving);
        mActivity.mKeyboardRenderer.setEnds(true, true, progress, leavesDirection);
    }
    @Override public void endRide() { mActivity.mKeyboardRenderer.clearEnds(); }
    @Override public void atRest() { mActivity.onHomePageAtRest(); }
}
