package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.app.launcher.home.HomeSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/** The old Dock screen's "Search apps from the terminal" row reaches the one stored value. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SearchPrefixSwitchStoreTest {

    private static final String KEY = "app_launcher_input_char_enabled";

    /**
     * The style store is a process-wide singleton: one an earlier test built writes to that test's
     * application while the preferences here read this one's. Build it afresh for this application.
     */
    @Before public void freshStore() {
        ReflectionHelpers.setStaticField(TermuxStylePreferencesDataStore.class, "mInstance", null);
    }

    @Test public void theOldScreensStoreWritesAndReadsTheSwitch() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxStylePreferencesDataStore store = TermuxStylePreferencesDataStore.getInstance(app);
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);

        assertTrue(store.getBoolean(KEY, false));
        store.putBoolean(KEY, false);
        assertFalse(store.getBoolean(KEY, true));
        assertFalse(preferences.isAppLauncherInputCharEnabled());
        assertEquals(' ', preferences.getAppLauncherSearchPrefix());

        store.putBoolean(KEY, true);
        assertTrue(store.getBoolean(KEY, false));
        assertEquals('%', preferences.getAppLauncherSearchPrefix());
    }

    @Test public void theReaderUsesTheDeclarationsKey() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        assertEquals(KEY, SettingDeclarations.SEARCH_PREFIX_ENABLED.key);

        HomeSettings.putBoolean(app, SettingDeclarations.SEARCH_PREFIX_ENABLED.key, false);

        assertEquals(' ', preferences.getAppLauncherSearchPrefix());
    }
}
