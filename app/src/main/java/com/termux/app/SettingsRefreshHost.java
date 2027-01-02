package com.termux.app;

import androidx.annotation.NonNull;

import com.termux.app.settings.SettingsRefreshScreen;

final class SettingsRefreshHost implements SettingsRefreshScreen.Host {
    @NonNull private final TermuxActivity mActivity;

    SettingsRefreshHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean isGone() {
        return mActivity.isFinishing() || mActivity.isDestroyed() || mActivity.mPreferences == null;
    }

    @Override public void post(@NonNull Runnable work) {
        mActivity.mSettingsRefreshHandler.post(work);
    }

    @Override public void restyle(boolean recreate) {
        mActivity.reloadActivityStyling(recreate);
    }

    @Override public void applyFontSizes() {
        if (mActivity.mTermuxTerminalViewClient != null) mActivity.mTermuxTerminalViewClient.applyGlobalFontSize();
    }

    @Override public void applyCursor() {
        mActivity.applyCursorToTerminals();
    }
}
