package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

final class PageSlideHost implements com.termux.app.place.PageSlideController.Host {
    @NonNull private final TermuxActivity mActivity;

    PageSlideHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable @Override public com.termux.app.wall.PaneWallController walls() { return mActivity.mPaneWallController; }
    @NonNull @Override public com.termux.app.page.PageKind front() { return mActivity.mResting.kind(); }
    @Override public boolean mayMove() {
        return !mActivity.mKeyboardSwipeTravel && !mActivity.isReducedMotionEnabled() && !mActivity.mSheets.isAppDrawerEngaged()
            && !mActivity.mPicker.isOpen() && mActivity.appliedContentReservationPx() >= 0;
    }
    @Override public boolean moved() { return mActivity.mChromeTravelMoved; }
    @Override public void setMoved() { mActivity.mChromeTravelMoved = true; }
    @Override public boolean restsWithKeyboard(@NonNull com.termux.app.page.PageKind page) {
        return mActivity.sideRestKeyboardUp(page);
    }
    @Override public int keyboardPx() {
        return Math.max(0, mActivity.isInAppKeyboardShown() ? mActivity.travelKeyboardLaidOutPx() : mActivity.mKeyboardDownLaidOutPx);
    }
    @Override public float keyboardDownPx() { return mActivity.mKeyboardTravelPx; }
    @NonNull @Override public com.termux.app.place.PageSlide.End endOf(
            @NonNull com.termux.app.page.PageKind page) {
        return new com.termux.app.place.PageSlide.End(mActivity.endpointPageOf(page), mActivity.pageLayoutOf(page));
    }
    @Override public int layoutsRevision() { return mActivity.pageLayoutsRevision(); }
    @Override public void onBegan(@NonNull com.termux.app.wall.PageRef here,
                                  @NonNull com.termux.app.wall.PageRef there) {
        mActivity.mKeyboardRenderer.setWindowEndKeyboard(here.isHome(), there.isHome(),
            mActivity.sideRestKeyboardUp(there.kind));
        mActivity.endLegendBlend();
        mActivity.syncLegibilityCrossing();
        mActivity.beginLegendBlend(here, there);
        // The bands keep the even-out they stand on while the ground moves under them; the
        // landing lets it go after its own frame (runLandingSettle).
        if (mActivity.mChrome != null) mActivity.mChrome.holdEvenOut();
    }
    @Override public void inks(float share) { mActivity.legendBlend(share); }
}
