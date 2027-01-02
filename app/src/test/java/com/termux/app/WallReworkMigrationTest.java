package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.wall.StartInPolicy;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;
import android.app.Application;

/** An install from before the wall rework lands in the new model once, and only once. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WallReworkMigrationTest {

    private SharedPreferences store;

    @Before public void setUp() {
        store = RuntimeEnvironment.getApplication()
            .getSharedPreferences("wall_rework_migration_test", Context.MODE_PRIVATE);
        store.edit().clear().commit();
    }

    private String startInAfterMigrating(String usageMode) {
        store.edit().putString(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_MODE, usageMode).commit();
        assertTrue(WallReworkMigration.migrateIfNeeded(store));
        assertFalse(store.contains(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_MODE));
        return store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null);
    }

    @Test public void theTerminalAloneStartsInTheTerminal() {
        assertEquals(StartInPolicy.START_IN_TERMINAL,
            startInAfterMigrating(TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_TERMINAL));
    }

    @Test public void withHomeStartsOnHome() {
        assertEquals(StartInPolicy.START_IN_HOME,
            startInAfterMigrating(TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_HOME));
    }

    @Test public void theOlderSwitchAndUnknownValuesStartOnHome() {
        assertEquals(StartInPolicy.START_IN_HOME,
            startInAfterMigrating(TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_LAUNCHER));
        assertEquals(StartInPolicy.START_IN_HOME, WallReworkMigration.startInFor("something"));
        assertEquals(StartInPolicy.START_IN_HOME, WallReworkMigration.startInFor(null));
        assertEquals(StartInPolicy.START_IN_TERMINAL, WallReworkMigration.startInFor(" terminal "));
    }

    @Test public void aStartInAlreadyChosenStands() {
        store.edit().putString(TERMUX_APP.KEY_LAUNCHER_START_IN, StartInPolicy.START_IN_HOME).commit();
        assertEquals(StartInPolicy.START_IN_HOME,
            startInAfterMigrating(TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_TERMINAL));
    }

    @Test public void theRetiredKeysGo() {
        store.edit()
            .putString(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_SNAPSHOT, "dock=1")
            .putBoolean(TERMUX_APP.KEY_X11_DISPLAY_ENABLED, true)
            .putString(TERMUX_APP.KEY_WALL_LAST_PAGE, "DISPLAY")
            .commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertFalse(store.contains(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_SNAPSHOT));
        assertFalse(store.contains(TERMUX_APP.KEY_X11_DISPLAY_ENABLED));
        assertFalse(store.contains(TERMUX_APP.KEY_WALL_LAST_PAGE));
    }

    @Test public void autostartUnderADisplaySwitchThatWasOffStaysOff() {
        store.edit()
            .putBoolean(TERMUX_APP.KEY_X11_DISPLAY_ENABLED, false)
            .putBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, true)
            .commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertFalse(store.getBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, false));
    }

    @Test public void autostartWithNoDisplaySwitchStoredStaysOff() {
        store.edit().putBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, true).commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertFalse(store.getBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, false));
    }

    @Test public void autostartUnderADisplaySwitchThatWasOnStands() {
        store.edit()
            .putBoolean(TERMUX_APP.KEY_X11_DISPLAY_ENABLED, true)
            .putBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, true)
            .commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertTrue(store.getBoolean(TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, false));
    }

    @Test public void leftoverPlaceKeysGoOnceThePlaceStoreHasFoldedThem() {
        store.edit()
            .putInt(WallReworkMigration.KEY_PLACE_MIGRATED, 8)
            .putBoolean("place.minimal", true)
            .putBoolean("place.terminal.keyboard_open", true)
            .putBoolean("place.display.keyboard_open", true)
            .putFloat("place.terminal.look.app_launcher_dock_opacity", 0.5f)
            .putString("place.home.portrait.apps_row", "bottom")
            .putBoolean("place.display.minimal", true)
            .putBoolean("place.home.keyboard_open", true)
            .putString("layout.portrait.apps_row", "top")
            .commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertTrue(store.getBoolean("place.minimal", false));
        assertTrue(store.getBoolean("place.terminal.keyboard_open", false));
        assertTrue(store.getBoolean("place.display.keyboard_open", false));
        assertEquals(8, store.getInt(WallReworkMigration.KEY_PLACE_MIGRATED, 0));
        assertEquals("top", store.getString("layout.portrait.apps_row", null));
        assertFalse(store.contains("place.terminal.look.app_launcher_dock_opacity"));
        assertFalse(store.contains("place.home.portrait.apps_row"));
        assertFalse(store.contains("place.display.minimal"));
        assertFalse(store.contains("place.home.keyboard_open"));
    }

    @Test public void placeKeysThePlaceStoreHasNotFoldedYetAreLeftForIt() {
        store.edit()
            .putInt(WallReworkMigration.KEY_PLACE_MIGRATED, 5)
            .putFloat("place.terminal.look.app_launcher_dock_opacity", 0.5f)
            .putString("place.terminal.portrait.apps_row", "bottom")
            .commit();
        WallReworkMigration.migrateIfNeeded(store);
        assertTrue(store.contains("place.terminal.look.app_launcher_dock_opacity"));
        assertTrue(store.contains("place.terminal.portrait.apps_row"));
    }

    @Test public void aSecondRunChangesNothing() {
        store.edit().putString(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_MODE,
            TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_TERMINAL).commit();
        assertTrue(WallReworkMigration.migrateIfNeeded(store));
        Map<String, ?> after = new HashMap<>(store.getAll());
        assertFalse(WallReworkMigration.migrateIfNeeded(store));
        assertEquals(after, store.getAll());

        // Even an old key that reappears (a restored backup) is not read again.
        store.edit().putString(TERMUX_APP.KEY_APP_LAUNCHER_USE_CASE_MODE,
            TERMUX_APP.APP_LAUNCHER_USE_CASE_MODE_HOME).commit();
        assertFalse(WallReworkMigration.migrateIfNeeded(store));
        assertEquals(StartInPolicy.START_IN_TERMINAL,
            store.getString(TERMUX_APP.KEY_LAUNCHER_START_IN, null));
    }

    @Test public void aFreshInstallOnlyRecordsTheVersion() {
        assertTrue(WallReworkMigration.migrateIfNeeded(store));
        assertEquals(1, store.getAll().size());
        assertEquals(WallReworkMigration.VERSION,
            store.getInt(TERMUX_APP.KEY_WALL_MIGRATION_VERSION, 0));
        assertFalse(store.contains(TERMUX_APP.KEY_LAUNCHER_START_IN));
    }
}
