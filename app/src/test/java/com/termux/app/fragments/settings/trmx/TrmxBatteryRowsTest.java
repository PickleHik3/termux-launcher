package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * System's glass and motion switches each say what they give when on and what they give up when
 * off, under the Glass and Motion headings.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxBatteryRowsTest {

    private static PreferenceScreen system() {
        Application app = RuntimeEnvironment.getApplication();
        Intent intent = new Intent(app, SettingsActivity.class).putExtra(
            SettingsActivity.EXTRA_INITIAL_FRAGMENT, TrmxSettingsGroupFragment.SystemGroup.class.getName());
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class, intent)
            .create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        Fragment page = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(String.valueOf(page), page instanceof TrmxSettingsGroupFragment.SystemGroup);
        return ((PreferenceFragmentCompat) page).getPreferenceScreen();
    }

    private static void says(PreferenceScreen screen, String key, int heading, int on, int off) {
        SwitchPreferenceCompat row = screen.findPreference(key);
        assertNotNull(key, row);
        Application app = RuntimeEnvironment.getApplication();
        assertEquals(key, app.getString(on), String.valueOf(row.getSummaryOn()));
        assertEquals(key, app.getString(off), String.valueOf(row.getSummaryOff()));
        assertEquals(key, "terl_heading_" + heading, row.getParent().getKey());
    }

    @Test
    public void eachGlassAndMotionSwitchSaysWhatItGivesAndGivesUp() {
        PreferenceScreen screen = system();
        says(screen, SettingDeclarations.GLASS_REFRACTION.id, R.string.settings_performance_glass_header,
            R.string.settings_performance_glass_refraction_on, R.string.settings_performance_glass_refraction_off);
        says(screen, LiveBlurSettingAdapter.ID, R.string.settings_performance_glass_header,
            R.string.settings_performance_live_blur_on, R.string.settings_performance_live_blur_off);
        says(screen, SettingDeclarations.LIVE_WINDOWS.id, R.string.settings_performance_motion_header,
            R.string.settings_performance_live_windows_on, R.string.settings_performance_live_windows_off);
    }
}
