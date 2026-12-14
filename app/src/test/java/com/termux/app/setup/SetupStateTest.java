package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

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

/** The welcome sheet's Terminal only leaves Start in as it was. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupStateTest {

    @Test
    public void terminalOnlyLeavesStartInAsItWas() {
        TermuxAppSharedPreferences prefs = prefs();
        prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        SetupState state = new SetupState(RuntimeEnvironment.getApplication(), true);

        state.setUseAs(UseAs.TERMINAL);
        state.apply();

        assertEquals(UseAs.TERMINAL, UseAsSetting.read(RuntimeEnvironment.getApplication()));
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_HOME, prefs.getLauncherStartIn());
    }

    private static TermuxAppSharedPreferences prefs() {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs;
    }
}
