package com.termux.app;

import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/** What Depth effects reads and asks of the launcher in edit mode. */
final class DepthEffectsHost implements com.termux.app.chrome.wallpaper.DepthEffects.Host {
    @NonNull private final TermuxActivity mActivity;

    DepthEffectsHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable @Override public com.termux.app.chrome.WallpaperBackdropView backdrop() {
        return mActivity.mWallpaperBackdropView;
    }

    @Nullable @Override public com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper layered() {
        return mActivity.mLayeredPhoto;
    }

    @Nullable @Override public android.content.SharedPreferences prefs() {
        return mActivity.mPreferences == null ? null : mActivity.mPreferences.getSharedPreferences();
    }

    @Override public void select(@NonNull String thingId) {
        if (mActivity.mEditMode.isOpen()) mActivity.mEditMode.select(thingId);
    }

    @Override public void landed() {
        TermuxActivity.onHomeWallpaperApplied(mActivity.getApplicationContext(), true);
    }

    @Override public void syncLayered() {
        if (!mActivity.isFinishing() && !mActivity.isDestroyed()) mActivity.updateWallpaperBackdrop();
    }
    @Override public float miniatureScale() {
        return mActivity.mEditMode.miniatureScale();
    }
    @Override public int topBarsBottomOnScreen() {
        // The status bar and Home's top bar are in the window's terms: the window's place on
        // the screen is added, for a window that does not start at the screen's top.
        View root = mActivity.findViewById(R.id.activity_termux_root_view);
        int[] at = new int[2];
        int windowTop = 0;
        if (root != null) {
            root.getRootView().getLocationOnScreen(at);
            windowTop = at[1];
        }
        int bottom = mActivity.mLastStatusBarInsetTop + windowTop;
        // The widget behind the subject is Home's: Home's top bar, by the band its own placement gives it.
        boolean homeBar = mActivity.mControlBar != null && mActivity.mControlBar.topHeld();
        if (root != null) bottom = Math.max(bottom, windowTop + mActivity.topBarBandPx(root, homeBar, true));
        return bottom;
    }

    @Override @NonNull public com.termux.app.chrome.wallpaper.CardRows rows() { return com.termux.app.editmode.EditRows.KIT; }

    @Override public void openAddAimedAt(@NonNull String thingId) {
        if (mActivity.mEditMode.isOpen()) mActivity.mEditMode.openAddAimedAt(thingId);
    }

    @Override public void openAddReplacing(@NonNull String thingId) {
        if (mActivity.mEditMode.isOpen()) mActivity.mEditMode.openAddReplacing(thingId);
    }

    @Nullable @Override public com.termux.app.chrome.wallpaper.BehindApps behindApps() {
        return mActivity.depthWidgets();
    }

    @Nullable @Override public com.termux.app.launcher.widget.builtin.BuiltinWidgetHost builtins() {
        return mActivity.mWidgetPaneController == null ? null : mActivity.mWidgetPaneController.builtins();
    }

    @Nullable @Override public com.termux.app.launcher.widget.WidgetGridMetrics gridMetrics() {
        return mActivity.mWidgetPaneController == null ? null : mActivity.mWidgetPaneController.gridMetrics();
    }
}
