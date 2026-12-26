package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Which display the Linux apps card installs for when none was ever chosen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class DisplayCardDisplayTest {

    private final Context context = RuntimeEnvironment.getApplication();

    @After
    public void tearDown() {
        GuiAppsSetupGuide.markerPresent = GuiAppsSetupGuide.MARKER_ON_DISK;
    }

    @Test
    public void aFirstSetUpIsForWaylandDisplayAndLinuxAppsThenOpenThere() {
        GuiAppsSetupGuide.markerPresent = () -> false;
        assertEquals(LinuxDisplayBackend.WAYLAND, DisplayCardLogic.settleDisplay(context));
        assertEquals(LinuxDisplayBackend.WAYLAND, LinuxDisplayBackend.current(context));
    }

    @Test
    public void linuxAppsAlreadySetUpStayOnX11Display() {
        GuiAppsSetupGuide.markerPresent = () -> true;
        // As the app's start-up leaves an install from before Wayland Display was the default.
        TermuxAppSharedPreferences.build(context).pinLinuxDisplayBackend(true);
        assertEquals(LinuxDisplayBackend.X11, DisplayCardLogic.settleDisplay(context));
        assertEquals(LinuxDisplayBackend.X11, LinuxDisplayBackend.current(context));
    }
}
