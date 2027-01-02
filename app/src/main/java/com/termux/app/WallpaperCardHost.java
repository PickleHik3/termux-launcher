package com.termux.app;

import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What edit mode's Wallpaper card asks of the launcher. */
final class WallpaperCardHost
        implements com.termux.app.chrome.wallpaper.WallpaperCard.Host {
    @NonNull private final TermuxActivity mActivity;

    WallpaperCardHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public void buildPicker(
            @NonNull com.termux.app.chrome.wallpaper.PickerNavigator navigator,
            @NonNull java.util.function.Consumer<com.termux.app.chrome.wallpaper.PickerPage> ready) {
        mActivity.mPickerRestore = mActivity.mEditModePickerRestore;
        mActivity.mEditModePickerRestore = null;
        // A photo waiting for the card's picker: the page opens on it and tries it.
        if (mActivity.mPickerRestore == null && mActivity.mWaitingPhoto != null) {
            mActivity.mPickerRestore = mActivity.mWaitingPhoto;
            mActivity.mWaitingPhoto = null;
        }
        mActivity.buildWallpaperPicker(navigator, true, ready);
    }

    @Override public void mount(@Nullable View view) {
        mActivity.mEditMode.setUnderTouch(view);
    }

    @Override public boolean framedForLauncherAlone() {
        com.termux.app.chrome.wallpaper.WallpaperPickerPage live = mActivity.mLiveWallpaperPage;
        // The page is gone between visits and while it rebuilds: the last answer stands, so a
        // launcher-only crop never lands on the phone for want of one.
        if (live != null) mActivity.mFramedForLauncherAlone = live.forLauncherAlone();
        return mActivity.mFramedForLauncherAlone;
    }

    @Override @NonNull public com.termux.app.chrome.wallpaper.CardRows rows() { return com.termux.app.editmode.EditRows.KIT; }
}
