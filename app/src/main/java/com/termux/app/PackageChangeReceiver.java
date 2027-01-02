package com.termux.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;

class PackageChangeReceiver extends BroadcastReceiver {
    @NonNull private final TermuxActivity mActivity;

    PackageChangeReceiver(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !mActivity.consumesPackageChanges())
            return;
        String action = intent.getAction();
        if (Intent.ACTION_PACKAGE_ADDED.equals(action) ||
            Intent.ACTION_PACKAGE_REMOVED.equals(action) ||
            Intent.ACTION_PACKAGE_CHANGED.equals(action) ||
            Intent.ACTION_PACKAGE_REPLACED.equals(action)) {
            mActivity.notePendingChangedPackage(intent.getData() != null
                ? intent.getData().getSchemeSpecificPart() : null);
            // A package change can also be a default-role change (a new browser, a new dialer).
            com.termux.app.launcher.drawer.AppDrawerSystemRoleResolver.invalidate();
            mActivity.schedulePackageRefresh(false, true);
        }
    }
}
