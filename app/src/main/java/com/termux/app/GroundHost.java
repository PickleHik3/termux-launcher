package com.termux.app;

import android.graphics.Rect;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.ChromeRenderer;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

final class GroundHost implements com.termux.app.chrome.ScreenGround.Host {
    @NonNull private final TermuxActivity mActivity;

    GroundHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean wallpaperShows() { return mActivity.shouldUseWallpaperPassthroughMode(); }
    @Override public boolean liveBlur() { return mActivity.mLiveBlur; }

    @Override public int workspaceTintPercent() {
        return mActivity.mPreferences != null ? mActivity.mPreferences.getTerminalWallpaperDim()
            : TermuxPreferenceConstants.TERMUX_APP.DEFAULT_TERMINAL_WALLPAPER_DIM;
    }

    @Override public int homeTintPercent() {
        return mActivity.mPreferences != null ? mActivity.mPreferences.getHomeWallpaperDim()
            : TermuxPreferenceConstants.TERMUX_APP.DEFAULT_HOME_WALLPAPER_DIM;
    }

    @Override public int baseColour() {
        return mActivity.getTermuxThemeColor(com.termux.shared.R.attr.termuxColorSurfaceBase, R.color.termux_surface_base);
    }

    @NonNull @Override public Rect wallpaperRect() { return mActivity.getManagedWallpaperFrameRect(); }

    @Nullable @Override public java.util.List<com.termux.app.page.PageKind> cells() {
        return mActivity.mPaneWallController == null ? null : mActivity.mPaneWallController.cellKinds();
    }

    @Override public int cell() { return mActivity.mPaneWallController == null ? 0 : mActivity.mPaneWallController.currentCellIndex(); }

    @Override public boolean barRect(@NonNull Rect into) {
        View bar = mActivity.mControlBar == null ? null : mActivity.mControlBar.view();
        if (bar == null) return false;
        bar.getLocationOnScreen(mActivity.mControlBarAt);
        into.set(mActivity.mControlBarAt[0], mActivity.mControlBarAt[1], mActivity.mControlBarAt[0] + bar.getWidth(),
            mActivity.mControlBarAt[1] + bar.getHeight());
        return true;
    }

    @Override public long arrivalFadeMs() {
        return com.termux.app.tiling.desktop.StackMotion.fadeMs(mActivity);
    }

    /** The Workspace card's rows for frames dim or light up as the window turns bare or framed. */
    @Override public void onBareTurned() { mActivity.mEditMode.bareWindowChanged(); }

    @Override public void onGroundChanged(boolean underBar) {
        if (mActivity.mChrome != null) mActivity.mChrome.ink().invalidate();
        if (underBar && mActivity.mControlBar != null) mActivity.mControlBar.reink();
        else mActivity.mRetro.skin().readGround();
        mActivity.syncStatusIcons();
        // Home's words are first read before its ground is known, or while another place is in front: read again on theirs.
        if (!mActivity.mPageSlide.running()) mActivity.inkHomeWhereItStands();
    }

    @Override public void onGroundRead() {
        mActivity.syncNavigationIcons();
        // The keyboard's frame follows a blurrier bare window in and out (inAppKeyboardFrameBlurDp):
        // asked once per change, and only of a keyboard up; one coming up is dressed as it stands.
        int blur = mActivity.inAppKeyboardFrameBlurDp();
        if (blur == mActivity.mKeyboardFrameBlurSeen) return;
        boolean first = mActivity.mKeyboardFrameBlurSeen < 0;
        mActivity.mKeyboardFrameBlurSeen = blur;
        if (!first && mActivity.mChrome != null && mActivity.isInAppKeyboardShown())
            mActivity.mChrome.requestSync(ChromeRenderer.SCOPE_KEYBOARD_BACKDROP | ChromeRenderer.SCOPE_ACCESSORY_RENDER);
    }
}
