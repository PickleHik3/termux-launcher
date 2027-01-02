package com.termux.app;

import android.view.View;
import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.FrequentShow;

import java.util.Collections;
import java.util.List;

/** The Dock's Frequent apps item: the launcher's stores behind it, listened to from its first ask. */
final class FrequentAppsHost implements com.termux.app.controlbar.ControlBar.FrequentHost {
    @NonNull private final TermuxActivity mActivity;

    FrequentAppsHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull private com.termux.app.controlbar.FrequentAppsSource source() {
        if (mActivity.mFrequentApps == null) {
            mActivity.mFrequentApps = new com.termux.app.controlbar.FrequentAppsSource(mActivity,
                () -> mActivity.mArrangementAutosaveHandler.post(mActivity::refreshFrequentApps));
        }
        return mActivity.mFrequentApps;
    }

    @NonNull @Override public List<com.termux.app.launcher.model.LauncherAppEntry> apps(
            @NonNull FrequentShow show, boolean besidePins) {
        // The stores outlive the activity: nothing listens again once it is gone.
        return mActivity.isDestroyed() ? Collections.emptyList() : source().ranked(show, besidePins);
    }

    @NonNull @Override public com.termux.app.controlbar.ControlBarView.PinnedApp tile(
            @NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
        return source().tile(entry);
    }

    @Override public void open(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
        mActivity.openDockEntry(entry);
    }

    @Override public void hold(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry,
                               @NonNull View anchor) {
        if (mActivity.mAppShelf == null) return;
        mActivity.mAppShelf.showFrequentAppMenuFor(anchor, entry, () -> {
            if (mActivity.mFrequentApps != null) mActivity.mFrequentApps.hide(entry);
        });
    }
}
