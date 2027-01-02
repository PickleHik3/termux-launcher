package com.termux.app;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.EditText;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.inappkeyboard.KeyboardOwner;
import com.termux.shared.view.KeyboardUtils;

/** The bar's quick reply (a slide up on the bar): the shade's notifications, the keys and the sheets' glass. */
final class QuickReplyHost implements com.termux.app.controlbar.QuickReply.Host {
    @NonNull private final TermuxActivity mActivity;

    QuickReplyHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean hasAccess() {
        return com.termux.app.launcher.notifications.LauncherNotificationAccess.isEnabled(mActivity);
    }
    @Nullable @Override public android.service.notification.StatusBarNotification[] active() {
        return com.termux.launcherctl.LauncherCtlNotificationListener.activeNotifications();
    }
    @Nullable @Override public android.service.notification.StatusBarNotification find(@NonNull String key) {
        return com.termux.launcherctl.LauncherCtlNotificationListener.findActive(key);
    }
    @Nullable @Override public Drawable appIcon(@NonNull String packageName) {
        return com.termux.app.launcher.icon.PackageIcons.artwork(mActivity, packageName);
    }
    @Nullable @Override public CharSequence appLabel(@NonNull String packageName) {
        try {
            android.content.pm.PackageManager pm = mActivity.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0));
        } catch (Exception e) {
            return null;
        }
    }
    @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
        // A popup off the Dock: a raised sheet on the stored frame, as every popup's.
        return mActivity.trmxFramedSheetGlass(radiusPx, anchor);
    }
    @Override public float cornerRadiusPx() { return mActivity.new ControlBarHost().cornerRadiusPx(); }
    // The theme's ink, until the card stands somewhere: then the one that reads there.
    @Override public int ink() { return com.termux.app.surfaces.EditSurfaceLook.ink(mActivity); }
    @Override public int inkAt(@NonNull View card) { return mActivity.raisedInk(card); }
    @Override public int accent() { return mActivity.resolveAzGestureAccentColor(); }
    @Override public void claimKeys(@NonNull EditText field, @NonNull Runnable send) {
        mActivity.mQuickReplySend = send;
        boolean inApp = mActivity.isInAppKeyboardEnabled() && mActivity.mInAppKeyboard != null;
        field.setShowSoftInputOnFocus(!inApp);
        if (!inApp) {
            // The launcher's keyboard is off: the phone's is the only one, through the ride.
            mActivity.onSystemImeRequested();
            KeyboardUtils.showSoftKeyboard(mActivity, field);
            return;
        }
        mActivity.restoreInAppKeyboardTypingClaim();
        mActivity.mTouchpad.showKeysForTyping();
        // The reply is an entry: it raises the keyboard as its own (KeyboardOwner.Raiser.ENTRY),
        // and only what it raised goes with it.
        mActivity.mInAppKeyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.ENTRY_OPENED,
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason.TEXT_ENTRY,
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason.TOOL);
    }
    @Override public void releaseKeys() {
        mActivity.mQuickReplySend = null;
        if (!(mActivity.isInAppKeyboardEnabled() && mActivity.mInAppKeyboard != null)) {
            View root = mActivity.mTermuxActivityRootView;
            if (root != null) KeyboardUtils.hideSoftKeyboard(mActivity, root);
            return;
        }
        mActivity.restoreInAppKeyboardTypingClaim();
        // Whoever raised it lowers it: a keyboard you claimed meanwhile stays, and one a
        // hardware keyboard kept down for the reply is forgotten with it.
        mActivity.mInAppKeyboard.onOwnerEvent(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.ENTRY_CLOSED,
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason.TEXT_ENTRY,
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason.TOOL);
    }
    @Override public boolean onKeyboard(float rawX, float rawY) {
        return mActivity.isPointOnInAppKeyboard(rawX, rawY);
    }
}
