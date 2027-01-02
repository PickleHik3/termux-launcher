package com.termux.app;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.notice.TerminalDress;

/** The activity's half of the sheet plane's seam. */
final class TerminalSheetHost implements com.termux.app.terminal.TerminalSheetController.Host {
    @NonNull private final TermuxActivity mActivity;

    TerminalSheetHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override public com.termux.app.chrome.GlassMotion glassMotion() {
        return com.termux.app.chrome.GlassMotion.of(mActivity.mPreferences);
    }

    @Override public boolean glassTouchLightAllowed() {
        return mActivity.isGlassTouchLightAllowed();
    }

    @NonNull @Override public Context context() {
        return mActivity;
    }

    @Nullable @Override public <T extends View> T findView(int viewId) {
        return mActivity.findViewById(viewId);
    }

    @Override public void yieldCompetingPlanes() {
        // Guarded on the open check rather than reached through the lazy accessor, so a session
        // that never pulls the drawer down does not build one just because it opened a prompt.
        if (mActivity.isAppDrawerOpen()) mActivity.mSheets.appDrawerControllerIfBuilt().closeImmediate();
    }

    @Override public void ensureInAppTypingKeyboard() {
        mActivity.ensureInAppTypingKeyboard();
    }

    @Override public void setSheetInterceptorActive(boolean active) {
        mActivity.mSheets.setTerminalSheetInterceptorActive(active);
        // Released, the last sheet closed: the keyboard its typing raised goes with it
        // (whoever raised it lowers it; a keyboard you had or claimed meanwhile stays).
        if (!active && mActivity.mInAppKeyboard != null)
            mActivity.mInAppKeyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.ENTRY_CLOSED,
                com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason.TEXT_ENTRY,
                com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason.TOOL);
        // After the plane's visibility, which the emptied sheet changes right after this call.
        View root = mActivity.mTermuxActivityRootView;
        if (root != null) root.post(mActivity.mTrackpadSheetSync);
    }

    @Override public boolean isPointOnInAppKeyboard(float rawX, float rawY) {
        return mActivity.isPointOnInAppKeyboard(rawX, rawY);
    }

    @Override public boolean inAppKeyboardBoundsOnScreen(@NonNull Rect out) {
        return mActivity.mInAppKeyboard != null && mActivity.mInAppKeyboard.getKeyboardRectOnScreen(out);
    }

    @Override public boolean applyWallpaperFrost(@NonNull ImageView frost) {
        return mActivity.mSheets.applyTerminalSheetWallpaperFrost(frost);
    }

    @Override public int glassBlurDp() {
        return mActivity.terminalSheetBlurDp();
    }

    @NonNull @Override public Drawable sheetSurface() {
        return mActivity.mSheets.buildTerminalSheetSurface();
    }

    @Override public boolean terminalFrameOnScreen(@NonNull Rect out) {
        return mActivity.terminalFrameOnScreen(out);
    }

    @Override public float terminalCornerRadiusPx() {
        return mActivity.terminalEdgeCornerRadiusPx();
    }

    @Nullable @Override public TerminalDress.Source terminalDressSource() {
        return mActivity.terminalDressSource();
    }

    @Override public boolean isReducedMotionEnabled() {
        return mActivity.isReducedMotionEnabled();
    }
}
