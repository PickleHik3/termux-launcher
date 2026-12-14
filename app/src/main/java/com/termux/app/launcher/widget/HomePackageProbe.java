package com.termux.app.launcher.widget;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

/**
 * What the package manager says about a package behind a Home item, and whether an item's app
 * lives in a given profile. A package it cannot read about counts as present: nothing leaves
 * Home on a doubt.
 */
final class HomePackageProbe {
    /** {@code ApplicationInfo.FLAG_INSTALLED}: set for the user the app is installed for. */
    private static final int FLAG_INSTALLED = 1 << 23;
    private static final int MATCH_UNINSTALLED_PACKAGES = 0x00002000;
    private static final int MATCH_ARCHIVED_PACKAGES = 1 << 30;

    enum State { INSTALLED, ARCHIVED, ABSENT, UNKNOWN }

    private HomePackageProbe() {}

    /** The state of {@code packageName} for this launcher's own profile. */
    @NonNull
    static State stateOfOwn(@NonNull Context context, @NonNull String packageName) {
        try {
            PackageManager pm = context.getPackageManager();
            int flags = MATCH_UNINSTALLED_PACKAGES;
            if (Build.VERSION.SDK_INT >= 35) flags |= MATCH_ARCHIVED_PACKAGES;
            PackageInfo info = pm.getPackageInfo(packageName, flags);
            ApplicationInfo app = info.applicationInfo;
            if (app == null) return State.UNKNOWN;
            if (Build.VERSION.SDK_INT >= 35 && app.isArchived) return State.ARCHIVED;
            if ((app.flags & FLAG_INSTALLED) != 0) return State.INSTALLED;
            return State.ABSENT;
        } catch (PackageManager.NameNotFoundException gone) {
            return State.ABSENT;
        } catch (RuntimeException unknown) {
            return State.UNKNOWN;
        }
    }

    /** Whether {@code ref} (an app or a shortcut's owner) is in this launcher's own profile. */
    static boolean isOwnProfile(@NonNull Context context, @NonNull AppRef ref) {
        if (ref.userSerialNumber < 0) return ref.userId < 0;
        return ref.userSerialNumber == serialOf(context, Process.myUserHandle());
    }

    /** Whether {@code ref} lives in {@code user}; an app of unknown profile matches none. */
    static boolean isInProfile(@NonNull Context context, @NonNull AppRef ref,
                               @Nullable UserHandle user) {
        if (user == null) return false;
        if (ref.userSerialNumber < 0) {
            return ref.userId < 0 && user.equals(Process.myUserHandle());
        }
        return ref.userSerialNumber == serialOf(context, user);
    }

    private static long serialOf(@NonNull Context context, @NonNull UserHandle user) {
        try {
            UserManager users = context.getSystemService(UserManager.class);
            return users == null ? -1L : users.getSerialNumberForUser(user);
        } catch (RuntimeException ignored) {
            return -1L;
        }
    }
}
