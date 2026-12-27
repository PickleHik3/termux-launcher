package com.termux.app.activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.R;
import com.termux.app.fragments.settings.termux.ServicesPermissionsPreferencesFragment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowEnvironment;

/** "Fix" beside Files and media closed Settings and asked for nothing (2026-12-27). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class SettingsFilesAccessRowTest {

    @Test
    public void filesAndMediaOpensAndroidsPageForThisApp() {
        ShadowEnvironment.addExternalDir("shared");
        Intent intent = new Intent(org.robolectric.RuntimeEnvironment.getApplication(), SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_INITIAL_FRAGMENT, ServicesPermissionsPreferencesFragment.class.getName());
        try (ActivityController<SettingsActivity> controller =
                 Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume()) {
            SettingsActivity activity = controller.get();
            activity.getSupportFragmentManager().executePendingTransactions();
            PreferenceFragmentCompat page = (PreferenceFragmentCompat)
                activity.getSupportFragmentManager().findFragmentById(R.id.settings);
            Preference row = page.findPreference("app_launcher_storage_access");
            assertNotNull(row);

            row.performClick();

            Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(opened);
            assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, opened.getAction());
            assertEquals(Uri.parse("package:" + activity.getPackageName()), opened.getData());
        }
    }
}
