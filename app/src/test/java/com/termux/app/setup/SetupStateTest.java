package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.settings.UseAsSetting;
import com.termux.app.wall.UseAs;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The welcome sheet's Terminal only and Start in: written with Terl off, left alone under Terl. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupStateTest {

    @Test
    public void terminalOnlyUnderTerlLeavesStartInAsItWas() {
        TermuxAppSharedPreferences prefs = prefs(true);
        prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        SetupState state = new SetupState(RuntimeEnvironment.getApplication(), true);

        state.setUseAs(UseAs.TERMINAL);
        assertFalse("the review shows Start in unchanged", state.startInChanges());
        state.apply();

        assertEquals(UseAs.TERMINAL, UseAsSetting.read(RuntimeEnvironment.getApplication()));
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_HOME, prefs.getLauncherStartIn());
    }

    @Test
    public void terminalOnlyWithTerlOffStartsInTheTerminal() {
        TermuxAppSharedPreferences prefs = prefs(false);
        prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        SetupState state = new SetupState(RuntimeEnvironment.getApplication(), true);

        state.setUseAs(UseAs.TERMINAL);
        assertTrue(state.startInChanges());
        state.apply();

        assertEquals(TERMUX_APP.LAUNCHER_START_IN_TERMINAL, prefs.getLauncherStartIn());
    }

    private static TermuxAppSharedPreferences prefs(boolean terl) {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        prefs.getSharedPreferences().edit().putBoolean(TERMUX_APP.KEY_TERL_DESKTOP, terl).commit();
        return prefs;
    }
}
