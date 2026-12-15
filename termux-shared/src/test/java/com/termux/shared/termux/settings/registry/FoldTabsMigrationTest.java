package com.termux.shared.termux.settings.registry;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The Fold windows into tabs switch reads a legacy "stay" as off, whoever reads first. */
@RunWith(RobolectricTestRunner.class)
public class FoldTabsMigrationTest {

    private static SettingsRegistry registryOver(SharedPreferences prefs) {
        SettingStore store = new SharedPreferencesSettingStore(prefs);
        return new SettingsRegistry(which -> store,
            java.util.Collections.singletonList(SettingDeclarations.WINDOWS_KEYBOARD));
    }

    private static SharedPreferences prefs(String name) {
        return RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    @Test
    public void aRegistryFirstReadOfALegacyStayIsOff() {
        SharedPreferences prefs = prefs("fold-legacy");
        prefs.edit().putString("terl_windows_keyboard", "stay").commit();
        assertEquals("false", registryOver(prefs).get("windows.keyboard"));
    }

    @Test
    public void anExplicitlySavedTrueBeatsALegacyStay() {
        SharedPreferences prefs = prefs("fold-saved");
        prefs.edit().putString("terl_windows_keyboard", "stay").putBoolean("terl_windows_fold_tabs", true).commit();
        assertEquals("true", registryOver(prefs).get("windows.keyboard"));
    }

    @Test
    public void foldOrNothingStoredReadsAsOn() {
        SharedPreferences prefs = prefs("fold-default");
        assertEquals("true", registryOver(prefs).get("windows.keyboard"));
        prefs.edit().putString("terl_windows_keyboard", "fold").commit();
        assertEquals("true", registryOver(prefs).get("windows.keyboard"));
    }
}
