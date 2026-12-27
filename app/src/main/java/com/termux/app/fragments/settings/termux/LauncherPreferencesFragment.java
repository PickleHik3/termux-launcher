package com.termux.app.fragments.settings.termux;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.app.notice.AppNotice;
import com.termux.R;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.launcher.LauncherLockAccessibilityAccess;
import com.termux.app.launcher.PinnedAppsEditor;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

@Keep
public class LauncherPreferencesFragment extends MaterialPreferenceFragment {

    /**
     * The XML this page inflates. The overview is this class itself; each focused subpage (dock,
     * search, lock) is a thin subclass naming its own XML and title, so the click listeners below
     * keep working on whichever of their rows a page holds (every lookup is null-tolerant).
     */
    @androidx.annotation.XmlRes
    protected int preferencesXml() {
        return R.xml.launcher_preferences;
    }

    @androidx.annotation.StringRes
    protected int titleRes() {
        return R.string.settings_section_dock_drawer;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null)
            return;
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setPreferenceDataStore(TermuxStylePreferencesDataStore.getInstance(context));
        setPreferencesFromResource(preferencesXml(), rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        updateDrawerLayoutSummary();
        Preference linuxApps = findPreference(TermuxPreferenceConstants.TERMUX_APP.KEY_X11_DRAWER_APPS);
        if (linuxApps != null) {
            if (!com.termux.app.x11.X11ServerSupport.isAvailable(context)) linuxApps.setVisible(false);
            linuxApps.setPreferenceDataStore(new DrawerAppsDataStore(context));
        }

        Preference lockMethodPreference = findPreference("app_launcher_az_lock_method");
        if (lockMethodPreference != null) {
            lockMethodPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                if ("accessibility".equals(newValue) && !LauncherLockAccessibilityAccess.isEnabled(context)) {
                    showAccessibilityLockPrompt(context);
                }
                return true;
            });
        }

        Preference defaultAppsPreference = findPreference("app_launcher_default_buttons");
        if (defaultAppsPreference != null) {
            defaultAppsPreference.setOnPreferenceClickListener(preference -> {
                Context ctx = getContext();
                if (ctx != null) PinnedAppsEditor.show(ctx, null);
                return true;
            });
        }

        Preference resetRankingPreference = findPreference("app_launcher_reset_usage_ranking");
        if (resetRankingPreference != null) {
            resetRankingPreference.setOnPreferenceClickListener(preference -> {
                Context ctx = getContext();
                if (ctx == null) return true;
                new MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.termux_app_launcher_reset_usage_ranking_confirm_title)
                    .setMessage(R.string.termux_app_launcher_reset_usage_ranking_confirm_message)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                        LauncherUsageStatsStore.getInstance(ctx).clear();
                        AppNotice.show(ctx, R.string.termux_app_launcher_reset_usage_ranking_done, false);
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
                return true;
            });
        }
    }

    /** Show Linux apps in drawer: the launcher's own key, and the drawer re-reads its list on a change. */
    private static final class DrawerAppsDataStore extends androidx.preference.PreferenceDataStore {
        private final Context context;

        DrawerAppsDataStore(@NonNull Context context) {
            this.context = context.getApplicationContext();
        }

        @Override
        public void putBoolean(String key, boolean value) {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences launcher =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
            if (launcher == null) return;
            launcher.setX11DrawerAppsEnabled(value);
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context).refreshAsync(null, null);
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences launcher =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
            return launcher == null ? defValue : launcher.isX11DrawerAppsEnabled();
        }
    }

    private void updateDrawerLayoutSummary() {
        Preference layout = findPreference("app_launcher_drawer_layout");
        if (layout == null || getContext() == null) return;
        String value = TermuxStylePreferencesDataStore.getInstance(getContext()).getString(
            TermuxPreferenceConstants.TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_VIEW_TYPE);
        int summary = TermuxPreferenceConstants.TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_DEFAULT.equals(value)
            ? R.string.settings_app_drawer_view_type_default
            : TermuxPreferenceConstants.TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_HORIZONTAL.equals(value)
            ? R.string.settings_app_drawer_view_type_horizontal
            : TermuxPreferenceConstants.TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_CATEGORIES.equals(value)
                ? R.string.settings_app_drawer_view_type_categories
                : R.string.settings_app_drawer_view_type_vertical;
        layout.setSummary(summary);
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (context == null) return;
        if (getActivity() != null) {
            getActivity().setTitle(titleRes());
        }
        updateDrawerLayoutSummary();
    }

    private void showAccessibilityLockPrompt(Context context) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.termux_app_launcher_accessibility_lock_prompt_title)
            .setMessage(R.string.termux_app_launcher_accessibility_lock_prompt_message)
            .setPositiveButton(R.string.termux_app_launcher_accessibility_lock_prompt_enable, (dialog, which) -> {
                if (!startSettingsIntent(context, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
                    AppNotice.show(context, R.string.termux_app_launcher_permission_settings_unavailable, false);
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private boolean startSettingsIntent(Context context, Intent intent) {
        if (intent == null) return false;
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
