package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What the display server's lifecycle needs from the activity. */
final class DisplayServerHost implements com.termux.app.x11.DisplayServer.Host {
    @NonNull private final TermuxActivity mActivity;

    DisplayServerHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public void setStartFailure(@Nullable String reason) {
        mActivity.setDisplayStartFailure(reason);
    }

    @Override public boolean hasDisplayWindow() {
        return mActivity.mPaneWallController != null && mActivity.mPaneWallController.displayWindow() != null;
    }

    @Override public void onDisplayTornDown() {
        mActivity.tearDownEmbeddedDisplayWindow();
    }

    @Override public void onLinuxAppsRunningChanged(boolean running) {
        if (mActivity.mLinuxApps != null) mActivity.mLinuxApps.onDisplayRunningChanged(running);
    }

    @Override public void syncRunningChrome(boolean running) {
        com.termux.app.x11.X11PaneFrame frame = mActivity.mPaneWallController == null
            ? null : mActivity.mPaneWallController.displayWindow();
        if (frame != null) frame.applyRunning(running);
        mActivity.mTouchpad.syncDisplayTouchpad();
        mActivity.syncDisplayEnvironment();
    }

    @Override public void afterRunningChanged(boolean running) {
        // A display that stopped has nothing left to type into.
        if (!running) mActivity.mDisplayKeys.hideDisplaySystemKeyboard();
        mActivity.mDisplayKeys.syncDisplayKeyboardRoute();
    }

    @Nullable @Override public TermuxService service() { return mActivity.mTermuxService; }

    @Nullable @Override public com.termux.shared.termux.settings.preferences
            .TermuxAppSharedPreferences preferences() {
        return mActivity.mPreferences;
    }

    @Override public boolean isActivityGone() { return mActivity.isFinishing() || mActivity.isDestroyed(); }
}
