package com.termux.app;

import androidx.annotation.NonNull;

/** What the AI page's ride reads of the bar and the window. */
final class AssistantRideBar implements com.termux.app.assistant.AssistantRideAdapter.Bar {
    @NonNull private final TermuxActivity mActivity;

    AssistantRideBar(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean standsOnRowBar() {
        return mActivity.mControlBarLayout != null && mActivity.mControlBar != null && !mActivity.mControlBar.form().isRail()
            && mActivity.mResting.is(com.termux.app.page.PageKind.ASSISTANT);
    }
    @Override public boolean crossing() { return mActivity.mPageSlide.running(); }
    @Override public boolean ridingKeyboard() { return mActivity.mControlBarLayout.carriesPage(); }
    @Override public int rideFloorPx() { return mActivity.mControlBarLayout.pageFloorAbovePx(); }
    @Override public float drawnOutlineTopAbovePx() {
        return mActivity.mControlBarLayout.drawnOutlineTopAbovePx();
    }
    @Override public int restWallInsetPx() {
        return mActivity.pageRestWallInsetPx(com.termux.app.page.PageKind.ASSISTANT);
    }
    @Override public boolean canWriteRoom() {
        return mActivity.mPaneWallController != null && !mActivity.mPageSlide.running();
    }
}
