package com.termux.app;

import androidx.annotation.NonNull;

import com.termux.app.terminal.inappkeyboard.KeyboardGeometryChoreographer;

final class KeyboardMover implements com.termux.app.place.PageSlide.Keyboard,
        com.termux.app.place.KeyboardTravel.Views {
    @NonNull private final TermuxActivity mActivity;

    KeyboardMover(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public void translate(float px) {
        mActivity.mKeyboardTravelPx = px;
        mActivity.applyKeyboardTranslation();
    }
    @Override public void sides(boolean fromHome, boolean toHome, float progress,
                                int leavesDirection) {
        mActivity.mKeyboardRenderer.setEnds(fromHome, toHome, progress, leavesDirection);
    }
    @Override public void endSides() { mActivity.mKeyboardRenderer.clearEnds(); }
    @Override public void cover(int px) {
        if (mActivity.mPaneController != null) mActivity.mPaneController.setTravelBottomCoverPx(px);
    }
    @Override public void bringUp(@NonNull com.termux.app.page.PageKind place) {
        if (mActivity.mInAppKeyboard == null) return;
        mActivity.mQuietKeyboardChange = true;
        // Held below the screen by the travel: its reveal is not gated on its backdrop
        // (KeyboardGeometryChoreographer#onVisibilityRequested).
        mActivity.mKeyboardOpensBelowScreen = true;
        try {
            // The place keeps the system IME until the travel lands: the flag change that takes
            // it back relayouts the whole window.
            mActivity.mInAppKeyboard.showForTravel(place == com.termux.app.page.PageKind.TERMINAL
                ? com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason
                    .TERMINAL_TAP
                : com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason
                    .KEYBOARD_ACTION);
        } finally {
            mActivity.mQuietKeyboardChange = false;
            mActivity.mKeyboardOpensBelowScreen = false;
        }
    }
}
