package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.preference.ListPreference;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowLooper;

/** Settings › Performance › Terminal effect with a stored Starfield the glass cannot show. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PerformancePreferencesFragmentTest {
    private Context context;
    private TermuxAppSharedPreferences prefs;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        prefs = TermuxAppSharedPreferences.build(context, false);
        assertNotNull(prefs);
    }

    @Test
    public void unavailableStarfieldDisplaysNoneWithoutPersistingIt() {
        prefs.setUseSystemWallpaperEnabled(false);   // no wallpaper behind: terminal glass off
        prefs.setTerminalRetroEffect("starfield");

        Intent intent = SettingsActivity.createFragmentIntent(context,
            PerformancePreferencesFragment.class, R.string.settings_destination_performance, null, null);
        ActivityController<SettingsActivity> controller =
            Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume();
        SettingsActivity activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        ShadowLooper.idleMainLooper();
        Fragment fragment = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(fragment instanceof PerformancePreferencesFragment);
        ListPreference effect = ((PerformancePreferencesFragment) fragment)
            .findPreference("terminal_retro_effect");
        assertNotNull(effect);

        assertEquals("the dialog's checked row is None", 0,
            effect.findIndexOfValue(effect.getValue()));
        assertEquals("None", String.valueOf(effect.getEntry()));
        assertEquals("the stored id is unchanged", "starfield",
            TermuxAppSharedPreferences.build(context, false).getTerminalRetroEffect());

        prefs.setUseSystemWallpaperEnabled(true);    // glass back
        controller.pause().resume();
        ShadowLooper.idleMainLooper();
        assertEquals("Starfield is back", "starfield", effect.getValue());
        assertEquals("Starfield", String.valueOf(effect.getEntry()));
        assertEquals("starfield",
            TermuxAppSharedPreferences.build(context, false).getTerminalRetroEffect());
    }

    @Test
    public void pickingNoneWhileStarfieldHiddenPersistsNone() throws Exception {
        // The registry is built once per process: one an earlier test built reads that test's
        // stores, so this test's saves would go there.
        java.lang.reflect.Field registry = com.termux.app.settings.LauncherSettings.class
            .getDeclaredField("sRegistry");
        registry.setAccessible(true);
        registry.set(null, null);
        prefs.setUseSystemWallpaperEnabled(false);   // terminal glass off: Starfield not offered
        prefs.setTerminalRetroEffect("starfield");

        Intent intent = SettingsActivity.createFragmentIntent(context,
            PerformancePreferencesFragment.class, R.string.settings_destination_performance, null, null);
        SettingsActivity activity =
            Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        ShadowLooper.idleMainLooper();
        Fragment fragment = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        ListPreference effect = ((PerformancePreferencesFragment) fragment)
            .findPreference("terminal_retro_effect");
        assertNotNull(effect);
        assertEquals("none", effect.getValue());

        // What the dialog does when a row is picked.
        if (effect.callChangeListener("none")) effect.setValue("none");
        ShadowLooper.idleMainLooper();

        assertEquals("None is stored", "none",
            TermuxAppSharedPreferences.build(context, false).getTerminalRetroEffect());
    }

    @Test
    public void shownEffectIsNoneOnlyForAStarfieldNotOffered() {
        assertEquals("none", PerformancePreferencesFragment.shownEffect("starfield", false));
        assertEquals("starfield", PerformancePreferencesFragment.shownEffect("starfield", true));
        assertEquals("crt", PerformancePreferencesFragment.shownEffect("crt", false));
    }
}
