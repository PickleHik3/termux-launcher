package com.termux.shared.termux.settings.registry;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/**
 * Fold panes into tabs is off for everyone: an install that kept the keyboard-only switch on
 * under its old key does not wake up folded (spec dock-folders-workspace-view-2026-12-16).
 */
@RunWith(RobolectricTestRunner.class)
public class FoldPanesSwitchTest {

    private static SettingsRegistry registryOver(SharedPreferences prefs) {
        SettingStore store = new SharedPreferencesSettingStore(prefs);
        return new SettingsRegistry(which -> store,
            java.util.Collections.singletonList(SettingDeclarations.WINDOWS_KEYBOARD));
    }

    private static SharedPreferences prefs(String name) {
        return RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    @Test
    public void theOldKeyboardOnlySwitchOnReadsAsOff() {
        SharedPreferences prefs = prefs("fold-old-on");
        prefs.edit().putBoolean("terl_windows_fold_tabs", true).commit();
        assertEquals("false", registryOver(prefs).get("windows.keyboard"));
    }

    @Test
    public void turnedOnItStaysOn() {
        SharedPreferences prefs = prefs("fold-on");
        prefs.edit().putBoolean("terl_windows_fold_mode", true).commit();
        assertEquals("true", registryOver(prefs).get("windows.keyboard"));
    }
}
