package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Looper;

import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.launcher.drawer.DrawerSettings;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Drawer › Bottom search bar: on until chosen, and a change reaches a drawer already built. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DrawerSearchBottomPreferenceTest {

    /** The style store is a process-wide singleton: build it afresh for this application. */
    @Before public void freshStore() {
        ReflectionHelpers.setStaticField(TermuxStylePreferencesDataStore.class, "mInstance", null);
    }

    @Test public void theRowAndTheReaderAgreeThatNothingChosenMeansTheBottom() {
        Application app = RuntimeEnvironment.getApplication();
        // Read before inflating: inflating persists the row's own default, which would hide a
        // reader default that disagrees.
        assertTrue(DrawerSettings.searchBottom(app));
        assertTrue("the reader's default", DrawerSettings.SEARCH_BOTTOM_DEFAULT);
        Preference row = inflate(app).findPreference(DrawerSettings.KEY_SEARCH_BOTTOM);
        assertTrue(row instanceof SwitchPreferenceCompat);
        assertEquals("the row's default is the reader's", Boolean.TRUE,
            ReflectionHelpers.getField(row, "mDefaultValue"));
    }

    private static PreferenceScreen inflate(Application app) {
        PreferenceManager manager = new PreferenceManager(app);
        manager.setPreferenceDataStore(TermuxStylePreferencesDataStore.getInstance(app));
        return manager.inflateFromResource(app, R.xml.app_drawer_preferences, null);
    }

    private static SharedPreferences raw(Application app) {
        return app.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Application.MODE_PRIVATE);
    }

    /** The write-back itself: attaching the row stores its XML default, so it must be the new one. */
    @Test public void openingThePageStoresTheDefaultNeverFalse() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        preferences.forgetDrawerSearchBottom(false);
        assertFalse(raw(app).contains(DrawerSettings.KEY_SEARCH_BOTTOM));
        inflate(app);
        assertTrue("attaching persisted the row's default (the write-back is real)",
            raw(app).contains(DrawerSettings.KEY_SEARCH_BOTTOM));
        assertTrue(raw(app).getBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false));
        assertTrue(DrawerSettings.searchBottom(app));
    }

    @Test public void aFalseTheOldRowWroteIsForgottenOnce() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        raw(app).edit().putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false).commit();
        assertFalse(DrawerSettings.searchBottom(app));
        preferences.forgetDrawerSearchBottom(false);
        assertTrue(DrawerSettings.searchBottom(app));
        // A choice made after the step is kept by every later run, start-up or migration.
        raw(app).edit().putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false).commit();
        preferences.forgetDrawerSearchBottom(false);
        preferences.migrateLookGrid(java.util.Collections.emptyList(), false);
        assertFalse(DrawerSettings.searchBottom(app));
    }

    @Test public void aFreshInstallGetsTheMarkerAndNothingElse() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        preferences.forgetDrawerSearchBottom(true);
        assertTrue(raw(app).getBoolean(TermuxPreferenceConstants.TERMUX_APP
            .KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM_FORGOTTEN, false));
        assertFalse(raw(app).contains(DrawerSettings.KEY_SEARCH_BOTTOM));
        assertTrue(DrawerSettings.searchBottom(app));
    }

    @Test public void aChoiceIsKeptEitherWay() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxStylePreferencesDataStore store = TermuxStylePreferencesDataStore.getInstance(app);
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false);
        assertFalse(DrawerSettings.searchBottom(app));
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, true);
        assertTrue(DrawerSettings.searchBottom(app));
    }

    @Test public void theRowSchedulesTheDrawerReloadAsTheViewTypeRowDoes() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxStylePreferencesDataStore store = TermuxStylePreferencesDataStore.getInstance(app);
        int before = Shadows.shadowOf(app).getBroadcastIntents().size();
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(141, TimeUnit.MILLISECONDS);
        List<Intent> broadcasts = Shadows.shadowOf(app).getBroadcastIntents();
        assertTrue(broadcasts.size() > before);
        assertEquals(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.ACTION_RELOAD_APP_DRAWER,
            broadcasts.get(broadcasts.size() - 1).getAction());
    }
}
