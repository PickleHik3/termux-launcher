package com.termux.app.setup;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.termux.app.HomeAppChooser;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.shared.android.PermissionUtils;

/**
 * What the Permissions card reads and asks, one place per permission. Every ask reuses the way the
 * app already asks for it; none is made twice by itself.
 */
final class PermissionActions {

    /** A request code TermuxActivity.onRequestPermissionsResult does not act on. */
    static final int REQUEST_CODE_MICROPHONE = 4790;
    /** Handled there by the weather's refresh, which is harmless when nothing changed. */
    static final int REQUEST_CODE_LOCATION = 4711;
    /** Handled there by reading the wallpaper again. */
    static final int REQUEST_CODE_WALLPAPER = 4713;
    /** Handled there by the first-launch flow's notification result. */
    static final int REQUEST_CODE_NOTIFICATIONS = 4714;

    private PermissionActions() {}

    static boolean has(@NonNull Context context, @NonNull String permission) {
        return ContextCompat.checkSelfPermission(context, permission)
            == PackageManager.PERMISSION_GRANTED;
    }

    // ---- what the phone allows now ----------------------------------------------------------

    static boolean filesGranted(@NonNull Context context) {
        try {
            return PermissionUtils.checkStoragePermission(context, false);
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    static boolean notificationsGranted(@NonNull Context context) {
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    static boolean locationGranted(@NonNull Context context) {
        return has(context, Manifest.permission.ACCESS_COARSE_LOCATION)
            || has(context, Manifest.permission.ACCESS_FINE_LOCATION);
    }

    static boolean wallpaperGranted(@NonNull Context context) {
        return has(context, Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    static boolean microphoneGranted(@NonNull Context context) {
        return has(context, Manifest.permission.RECORD_AUDIO);
    }

    // ---- asks -------------------------------------------------------------------------------

    /**
     * All files access: the phone's own page on Android 11 and up, the storage box before it.
     * TermuxActivity sets up the ~/storage links when either comes back.
     */
    static void askFiles(@NonNull Activity activity) {
        try {
            PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(activity,
                PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION, true, false);
        } catch (RuntimeException unavailable) {
            openAppDetails(activity);
        }
    }

    /**
     * Whether asking for notifications can bring up the phone's box. Android drops the request,
     * with nothing shown, from an app that targets a version without it: the notification page is
     * the only way then.
     */
    static boolean canAskNotifications(@NonNull Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && context.getApplicationInfo().targetSdkVersion >= Build.VERSION_CODES.TIRAMISU;
    }

    /** The phone's box the first time; afterwards the app's notification page, as the box is gone. */
    static void askNotifications(@NonNull Activity activity, boolean askedBefore) {
        if (!askedBefore && canAskNotifications(activity)
            && !has(activity, Manifest.permission.POST_NOTIFICATIONS)) {
            ActivityCompat.requestPermissions(activity,
                new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_CODE_NOTIFICATIONS);
            return;
        }
        start(activity, new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName()));
    }

    static void askNotificationAccess(@NonNull Activity activity) {
        if (start(activity, LauncherNotificationAccess.detailSettingsIntent(activity)))
            return;
        start(activity, LauncherNotificationAccess.listSettingsIntent());
    }

    /** The runtime box the first time; afterwards the app's own page. */
    static void askRuntime(@NonNull Activity activity, @NonNull String permission, int requestCode,
                           boolean askedBefore) {
        if (askedBefore) {
            openAppDetails(activity);
            return;
        }
        ActivityCompat.requestPermissions(activity, new String[] {permission}, requestCode);
    }

    static void askHomeApp(@NonNull Activity activity) {
        HomeAppChooser.open(activity);
    }

    /** The accessibility service that turns the screen off. */
    static void askAccessibility(@NonNull Activity activity) {
        start(activity, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    static void openAppDetails(@NonNull Activity activity) {
        start(activity, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", activity.getPackageName(), null)));
    }

    /** Starts a page; false when the phone has none or refuses it. */
    private static boolean start(@NonNull Activity activity, @NonNull Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }
}
