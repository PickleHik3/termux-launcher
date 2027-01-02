package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.X11Apps;

import java.util.ArrayList;
import java.util.List;

/**
 * The Linux side of saved Workspaces (#431): the Wayland runner's launch keys, and the
 * process's relauncher, which finds each app in the Linux app catalogue and launches it as a
 * window of its own.
 */
final class SavedLinuxAppsHost implements com.termux.app.tiling.desktop.TilingDesktop.SavedLinuxApps {
    @NonNull private final TermuxActivity mActivity;
    @NonNull private final com.termux.app.wayland.WaylandAppRunner mRunner;
    @NonNull private final com.termux.app.x11.LinuxAppRelauncher mRelauncher;

    SavedLinuxAppsHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
        mRunner = com.termux.app.wayland.WaylandAppRunner.shared(mActivity);
        mRelauncher = com.termux.app.x11.LinuxAppRelauncher.shared(mRunner::keyFor);
    }

    @Override @Nullable public String launchKey(long linuxId) { return mRunner.keyFor(linuxId); }

    @Override @Nullable public String claimRelaunched(long linuxId) { return mRelauncher.claim(linuxId); }

    @Override public void relaunch(@NonNull List<com.termux.app.tiling.SavedWorkspace.Relaunch> apps,
                                   @NonNull com.termux.app.tiling.desktop.TilingDesktop.RelaunchAnswer answer) {
        List<com.termux.app.x11.LinuxAppRelauncher.Request> requests = new ArrayList<>(apps.size());
        for (com.termux.app.tiling.SavedWorkspace.Relaunch app : apps) {
            requests.add(new com.termux.app.x11.LinuxAppRelauncher.Request(app.paneId, app.key, app.appId));
        }
        mRelauncher.relaunch(requests, app -> com.termux.app.launcher.LauncherAppLauncher.launchEntryNewWindow(
                mActivity, new com.termux.app.launcher.model.LauncherAppEntry(
                    X11Apps.ref(app.id), app.name, null)),
            new com.termux.app.x11.LinuxAppRelauncher.Answer() {
                @Override public void launched(long token, @NonNull String key) { answer.launched(token, key); }
                @Override public void notFound(long token) { answer.notFound(token); }
            });
    }
}
