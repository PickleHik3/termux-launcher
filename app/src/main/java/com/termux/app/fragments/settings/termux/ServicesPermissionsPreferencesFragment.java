package com.termux.app.fragments.settings.termux;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.TermuxInstaller;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.StatusActionPreference;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.launcher.LauncherLockAccessibilityAccess;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences;

/** Connected-service health and all user-facing permissions in one destination. */
@Keep
public final class ServicesPermissionsPreferencesFragment extends MaterialPreferenceFragment {
    private static final String STORAGE = "app_launcher_storage_access";
    private static final String WALLPAPER = "app_launcher_wallpaper_access";
    private static final int REQUEST_WALLPAPER_READ = 4713;
    private static final int REQUEST_STORAGE = 4714;
    private static final String STATE_STORAGE_ASKED = "storage_asked";
    private static final String NOTIFICATION_ACCESS = "app_launcher_notification_access";
    private static final String ACCESSIBILITY = "app_launcher_accessibility_lock_access";
    private static final String NOTIFICATIONS = "app_launcher_notification_settings";
    private static final String OTHER = "app_launcher_app_permissions";

    /** The row sent the person to Android for the storage permission, and it was not given yet. */
    private boolean mStorageAsked;
    /** The permission asked for last had been refused once, so Android had one more dialog to show for it. */
    private boolean mDialogDue;

    @Override public void onCreatePreferences(Bundle state, String rootKey) {
        mStorageAsked = state != null && state.getBoolean(STATE_STORAGE_ASKED);
        Context context = getContext();
        if (context == null) return;
        setPreferencesFromResource(R.xml.services_permissions_preferences, rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        bindPermissionActions(context);
        Preference other = findPreference(OTHER);
        if (other instanceof StatusActionPreference) ((StatusActionPreference) other).setState(
            getString(R.string.settings_status_available), getString(R.string.settings_manage_action),
            StatusActionPreference.Tone.NEUTRAL);
        configureTermuxApi(context);
        refresh(context);
    }

    @Override public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_destination_services_permissions);
        Context context = getContext();
        if (context == null) return;
        configureTermuxApi(context);
        refresh(context);
        if (mStorageAsked && storageAllowed(context)) {
            mStorageAsked = false;
            TermuxInstaller.linkStorageIfMissing(context);
        }
    }

    private void refresh(@NonNull Context context) {
        refreshShizuku();
        setPermission(STORAGE, storageAllowed(context));
        refreshWallpaperRead(context);
        setPermission(NOTIFICATION_ACCESS, LauncherNotificationAccess.isEnabled(context));
        setOptionalPermission(ACCESSIBILITY, LauncherLockAccessibilityAccess.isEnabled(context));
        setPermission(NOTIFICATIONS, NotificationManagerCompat.from(context).areNotificationsEnabled());
    }

    private void refreshShizuku() {
        Preference row = findPreference("service_shizuku");
        if (!(row instanceof StatusActionPreference)) return;
        PrivilegedBackendManager.BackendState state = PrivilegedBackendManager.getInstance().getBackendState();
        boolean connected = state == PrivilegedBackendManager.BackendState.READY
            || state == PrivilegedBackendManager.BackendState.FALLBACK_SHELL;
        boolean permission = state == PrivilegedBackendManager.BackendState.PERMISSION_DENIED;
        ((StatusActionPreference) row).setState(getString(connected ? R.string.settings_status_connected
            : permission ? R.string.settings_status_permission_required : R.string.settings_status_unavailable),
            getString(connected ? R.string.settings_manage_action : R.string.settings_connect_action),
            connected ? StatusActionPreference.Tone.POSITIVE : permission
                ? StatusActionPreference.Tone.WARNING : StatusActionPreference.Tone.ERROR);
    }

    private void configureTermuxApi(@NonNull Context context) {
        Preference row = findPreference("service_termux_api");
        if (!(row instanceof StatusActionPreference)) return;
        boolean installed = TermuxAPIAppSharedPreferences.build(context, false) != null;
        ((StatusActionPreference) row).setState(getString(installed ? R.string.settings_status_installed
            : R.string.settings_status_not_installed), getString(installed
                ? R.string.settings_configure_action : R.string.settings_install_action),
            installed ? StatusActionPreference.Tone.POSITIVE : StatusActionPreference.Tone.WARNING);
        if (installed) {
            row.setFragment("com.termux.app.fragments.settings.TermuxAPIPreferencesFragment");
            row.setSummary(R.string.settings_service_configure_summary);
            row.setOnPreferenceClickListener(null);
        } else {
            row.setFragment(null);
            row.setSummary(R.string.settings_termux_api_install_summary);
            row.setOnPreferenceClickListener(preference -> {
                ShareUtils.openUrl(context, TermuxConstants.TERMUX_API_GITHUB_RELEASES_URL);
                return true;
            });
        }
    }

    private void bindPermissionActions(@NonNull Context context) {
        click(STORAGE, preference -> { openStorageAccess(context); return true; });
        click(WALLPAPER, preference -> {
            // Once granted, the only way back out is the system screen — the app cannot revoke it.
            if (PermissionUtils.checkPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE))
                openAppDetails(context);
            else
                askWithDialog(REQUEST_WALLPAPER_READ, Manifest.permission.READ_EXTERNAL_STORAGE);
            return true;
        });
        // The per-app detail screen only exists from API 30; older versions need the list.
        click(NOTIFICATION_ACCESS, preference -> {
            if (!start(LauncherNotificationAccess.detailSettingsIntent(context)))
                start(LauncherNotificationAccess.listSettingsIntent());
            return true;
        });
        click(ACCESSIBILITY, preference -> { start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return true; });
        click(NOTIFICATIONS, preference -> { start(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName())); return true; });
        click(OTHER, preference -> { openAppDetails(context); return true; });
    }

    private static boolean storageAllowed(@NonNull Context context) {
        return PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(context, -1, true, false);
    }

    /** Android's own page for all files, where it is also taken back; its dialog on Android 10 and older. */
    private void openStorageAccess(@NonNull Context context) {
        mStorageAsked = !storageAllowed(context);
        Uri app = Uri.parse("package:" + context.getPackageName());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!start(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).setData(app)))
                start(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        } else if (mStorageAsked) {
            askWithDialog(REQUEST_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE);
        } else {
            openAppDetails(context);
        }
    }

    private void askWithDialog(int requestCode, @NonNull String... permissions) {
        mDialogDue = shouldShowRequestPermissionRationale(permissions[0]);
        requestPermissions(permissions, requestCode);
    }

    private boolean openAppDetails(@NonNull Context context) {
        return start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:" + context.getPackageName())));
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(STATE_STORAGE_ASKED, mStorageAsked);
    }

    /**
     * The glass bands blur a crop of the system wallpaper, and on devices that still gate the
     * {@code WallpaperManager} read behind legacy storage access the read fails without this
     * permission. "Files and media" above prioritizes all-files access, which does not imply it —
     * so an install can read "Allowed" there while the blur has nothing to work with. Own row.
     */
    private void refreshWallpaperRead(@NonNull Context context) {
        boolean allowed = PermissionUtils.checkPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);
        setPermission(WALLPAPER, allowed);
        Preference row = findPreference(WALLPAPER);
        if (row != null) row.setSummary(allowed ? R.string.settings_wallpaper_access_allowed_summary
            : R.string.settings_wallpaper_access_fix_summary);
    }

    @Override public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                                     @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Context context = getContext();
        if (context == null || (requestCode != REQUEST_WALLPAPER_READ && requestCode != REQUEST_STORAGE)) return;
        refreshWallpaperRead(context);
        // Refused for good, Android answers at once and shows nothing: the app's page is where it can still be given.
        if (grantResults.length > 0 && grantResults[0] != PackageManager.PERMISSION_GRANTED
            && !mDialogDue && !shouldShowRequestPermissionRationale(permissions[0])) openAppDetails(context);
    }

    private void click(String key, Preference.OnPreferenceClickListener listener) {
        Preference preference = findPreference(key);
        if (preference != null) preference.setOnPreferenceClickListener(listener);
    }

    private void setPermission(String key, boolean allowed) {
        Preference row = findPreference(key);
        if (!(row instanceof StatusActionPreference)) return;
        ((StatusActionPreference) row).setState(getString(allowed ? R.string.settings_status_allowed
            : R.string.settings_status_action_needed), getString(allowed
                ? R.string.settings_manage_action : R.string.settings_fix_action),
            allowed ? StatusActionPreference.Tone.POSITIVE : StatusActionPreference.Tone.WARNING);
        row.setSummary(allowed ? R.string.settings_permission_allowed_summary : R.string.settings_permission_fix_summary);
    }

    /**
     * A permission nothing depends on: only the A-Z double-tap lock can use it, and Shizuku does
     * the same job without it. The row is marked optional so "off" reads as neutral, and its
     * summary names that purpose instead of the generic "tap to fix".
     */
    private void setOptionalPermission(String key, boolean allowed) {
        setPermission(key, allowed);
        Preference row = findPreference(key);
        if (!(row instanceof StatusActionPreference)) return;
        ((StatusActionPreference) row).setOptional(true);
        row.setSummary(R.string.settings_accessibility_optional_summary);
    }

    private boolean start(Intent intent) {
        try { startActivity(intent); return true; }
        catch (ActivityNotFoundException | SecurityException ignored) { return false; }
    }
}
