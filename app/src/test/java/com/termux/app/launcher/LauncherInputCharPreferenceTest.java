package com.termux.app.launcher;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LauncherInputCharPreferenceTest {

    @Test
    public void blankInputCharFallsBackToDefault() {
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR,
            TermuxAppSharedPreferences.normalizeAppLauncherInputChar(""));
    }

    @Test
    public void nullInputCharFallsBackToDefault() {
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR,
            TermuxAppSharedPreferences.normalizeAppLauncherInputChar(null));
    }

    @Test
    public void whitespaceOnlyInputCharFallsBackToDefault() {
        assertEquals(TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR,
            TermuxAppSharedPreferences.normalizeAppLauncherInputChar("   "));
    }

    @Test
    public void thePrefixIsTheStoredFirstCharacterWhileTheSwitchIsOn() {
        assertEquals('%', TermuxAppSharedPreferences.searchPrefixChar(
            TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR_ENABLED, TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR));
        assertEquals(';', TermuxAppSharedPreferences.searchPrefixChar(true, ";x"));
    }

    @Test
    public void theSwitchIsOnByDefaultSoAnExistingStoreKeepsItsPrefix() {
        assertEquals(true, TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR_ENABLED);
    }

    @Test
    public void switchedOffOrBlankThereIsNoPrefix() {
        assertEquals(' ', TermuxAppSharedPreferences.searchPrefixChar(false, "%"));
        assertEquals(' ', TermuxAppSharedPreferences.searchPrefixChar(true, "  "));
        assertEquals(' ', TermuxAppSharedPreferences.searchPrefixChar(true, null));
    }

    @Test
    public void nonBlankInputCharIsPreserved() {
        assertEquals(";", TermuxAppSharedPreferences.normalizeAppLauncherInputChar(";"));
    }
}
