package com.termux.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.crash.TermuxCrashUtils;

class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
    @NonNull private final TermuxActivity mActivity;

    TermuxActivityBroadcastReceiver(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null)
            return;
        // Before the visibility gate: Termux:Styling normally broadcasts while this activity is in
        // the background, and the user's pick must not be dropped for that.
        StylingAppPicks.heed(mActivity, intent, mActivity.mPreferences, mActivity.mEditModePanes::forgetScheme);
        if (mActivity.mIsVisible) {
            mActivity.fixTermuxActivityBroadcastReceiverIntent(intent);
            switch(intent.getAction()) {
                case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                    Logger.logDebug(TermuxActivity.LOG_TAG, "Received intent to notify app crash");
                    TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, TermuxActivity.LOG_TAG);
                    return;
                case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                    if (intent.getBooleanExtra(TermuxService.EXTRA_FIRST_SESSION_RESTYLE, false)) {
                        if (!mActivity.mFirstSessionRestyleWanted) {
                            Logger.logDebug(TermuxActivity.LOG_TAG, "First shell's styling already on screen; not reloading");
                            return;
                        }
                        mActivity.mFirstSessionRestyleWanted = false;
                    }
                    Logger.logDebug(TermuxActivity.LOG_TAG, "Received intent to reload styling");
                    TermuxActivity.sPendingStyleReloadOnNextResume = false;
                    TermuxActivity.sPendingStyleReloadRecreateActivity = true;
                    mActivity.reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                    return;
                case TERMUX_ACTIVITY.ACTION_RELOAD_APP_DRAWER:
                    TermuxActivity.sPendingAppDrawerReloadOnNextResume = false;
                    if (mActivity.mSheets.appDrawerControllerIfBuilt() != null)
                        mActivity.mSheets.appDrawerControllerIfBuilt().onPreferencesReloaded();
                    return;
                case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                    Logger.logDebug(TermuxActivity.LOG_TAG, "Received intent to request storage permissions");
                    mActivity.requestStoragePermission(false);
                    return;
                case Intent.ACTION_DATE_CHANGED:
                case Intent.ACTION_TIME_CHANGED:
                case Intent.ACTION_TIMEZONE_CHANGED:
                    mActivity.refreshCalendarIconsIfDayChanged();
                    return;
                default:
            }
        }
    }
}
