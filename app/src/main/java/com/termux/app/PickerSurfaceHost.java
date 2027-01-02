package com.termux.app;

import android.content.Context;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The first launch's picker stands in this window. */
final class PickerSurfaceHost
        implements com.termux.app.chrome.wallpaper.WallpaperPickerSurface.Host {
    @NonNull private final TermuxActivity mActivity;

    PickerSurfaceHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override public Context context() {
        return mActivity;
    }

    @Nullable @Override public ViewGroup content() {
        return com.termux.app.window.WindowLayers.windowRoot(mActivity);
    }

    @Override public void build(@NonNull com.termux.app.chrome.wallpaper.PickerNavigator navigator,
            @NonNull java.util.function.Consumer<com.termux.app.chrome.wallpaper.PickerPage> ready) {
        mActivity.buildWallpaperPicker(navigator, false, ready);
    }

    @Override public void holdPaneWall(boolean held) {
        if (mActivity.mPaneWallController != null) mActivity.mPaneWallController.setGesturesEnabled(!held);
    }

    @Override public void groundUnderStatusBar(@androidx.annotation.ColorInt int ground) {
        mActivity.mStatusIcons.cover(com.termux.app.chrome.StatusIcons.Cover.WALLPAPER_PICKER, ground);
    }

    @Override public void onClosed() {
        mActivity.mPickerRestore = null;
        mActivity.syncTrackpadSheet();
        mActivity.resumeSetupWizardAfterPicker();
    }
}
