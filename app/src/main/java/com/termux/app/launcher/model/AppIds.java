package com.termux.app.launcher.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the drawer's apps go by in a command: an app's package, or its whole id where another app has the same one. */
public final class AppIds {
    private final Map<String, Integer> mSharing = new HashMap<>();
    private final Map<String, LauncherAppEntry> mById = new HashMap<>();

    public AppIds(@NonNull List<LauncherAppEntry> apps) {
        for (LauncherAppEntry app : apps) mSharing.merge(app.packageLower, 1, Integer::sum);
        for (LauncherAppEntry app : apps) {
            mById.put(app.appRef.stableId(), app);
            // Under its package alone, the first there is: what opens when the package is asked for.
            mById.putIfAbsent(app.appRef.packageName, app);
        }
    }

    /** A clone, a second icon and a Linux app share their package with another. */
    @NonNull
    public String of(@NonNull AppRef app) {
        Integer sharing = mSharing.get(app.packageName.toLowerCase(java.util.Locale.US));
        // One that is not listed, such as a hidden app, has its package named only by its whole id: a listed one may go by it.
        LauncherAppEntry listed = mById.get(app.packageName);
        return sharing != null && sharing == 1 && listed != null && listed.appRef.stableId().equals(app.stableId()) ? app.packageName : app.stableId();
    }

    /** The app that goes by {@code id}, or null. */
    @Nullable
    public LauncherAppEntry find(@NonNull String id) {
        return mById.get(id.trim());
    }
}
