package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.wall.UseAs;
import com.termux.app.wall.WallPagesStore;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Home screen, then Terminal, then Home screen again: the wall's pages come back as they were. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class UseAsSettingTest {

    @Test
    public void homeScreenTerminalHomeScreenRestoresTheWallPages() {
        Context context = RuntimeEnvironment.getApplication();
        UseAsSetting.write(context, UseAs.HOME);
        int before = WallPagesStore.open(context).current().pages().size();

        UseAsSetting.write(context, UseAs.TERMINAL);
        assertEquals(UseAs.TERMINAL, UseAsSetting.read(context));

        UseAsSetting.write(context, UseAs.HOME);
        assertEquals(UseAs.HOME, UseAsSetting.read(context));
        assertEquals(before, WallPagesStore.open(context).current().pages().size());
        assertTrue(WallPagesStore.open(context).current().detached().isEmpty());
    }

    /** Terminal Home screen opens on Workspace 1; going back to Home screen opens on Home again. */
    @Test
    public void terminalHomeScreenSetsStartInAndHomeScreenTakesItBack() {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        UseAsSetting.write(context, UseAs.HOME);
        int before = WallPagesStore.open(context).current().pages().size();

        UseAsSetting.write(context, UseAs.TERMINAL_HOME);
        assertEquals(UseAs.TERMINAL_HOME, UseAsSetting.read(context));
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_TERMINAL, prefs.getLauncherStartIn());
        assertEquals("Home's pages stay", before, WallPagesStore.open(context).current().pages().size());

        UseAsSetting.write(context, UseAs.HOME);
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_HOME, prefs.getLauncherStartIn());

        // By way of Terminal only (Settings' Change line goes straight to Home screen): Home again.
        UseAsSetting.write(context, UseAs.TERMINAL_HOME);
        UseAsSetting.write(context, UseAs.TERMINAL);
        UseAsSetting.write(context, UseAs.HOME);
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_HOME, prefs.getLauncherStartIn());
    }

    @Test
    public void explicitWorkspaceSurvivesSettingsRoundTrip() {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        prefs.getSharedPreferences().edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, true).commit();
        UseAsSetting.write(context, UseAs.HOME);
        // The user's own choice in Settings › Home › Start in.
        prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_TERMINAL);

        UseAsSetting.write(context, UseAs.TERMINAL);
        UseAsSetting.write(context, UseAs.HOME);

        assertEquals(UseAs.HOME, UseAsSetting.read(context));
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_TERMINAL,
            TermuxAppSharedPreferences.build(context).getLauncherStartIn());
    }
}
