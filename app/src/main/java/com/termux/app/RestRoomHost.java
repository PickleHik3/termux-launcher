package com.termux.app;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout;

final class RestRoomHost implements com.termux.app.place.RestRoom.Host {
    @NonNull private final TermuxActivity mActivity;

    RestRoomHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override public com.termux.app.page.PageKind front() { return mActivity.mResting.kind(); }
    @NonNull @Override public PlaceLayout layout() { return mActivity.pageLayout(); }
    @NonNull @Override public PlaceLayout restLayout(@NonNull com.termux.app.page.PageKind page) {
        return mActivity.pageLayoutOf(page);
    }
    @Override public int keyboardEdgeGapPx(boolean floating) { return mActivity.keyboardEdgeGapPx(floating); }
    @Override public int keyboardHeightPx() {
        return mActivity.inAppKeyboardKeysPx(mActivity.isInAppKeyboardShown() ? mActivity.mKeyboardGeometry.measureHeightPx()
            : mActivity.mKeyboardGeometry.desiredHeightPx());
    }
    @Override public int imeLiftPx() { return mActivity.mImeLiftPx; }
}
