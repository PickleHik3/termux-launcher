package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.app.x11.LinuxAppsMissingOffer;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WaylandSupportTest {

    private final Context context = ApplicationProvider.getApplicationContext();
    private final TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);

    @Test
    public void androidNineAndOlderStayOnX11Display() {
        assertFalse(WaylandSupport.available(true, 26));
        assertFalse(WaylandSupport.available(true, 28));
        assertTrue(WaylandSupport.available(true, 29));
        assertFalse(WaylandSupport.available(false, 36));
    }

    @Test
    public void aChoiceOfWaylandFromAnEarlierVersionIsForgottenWhereItCannotRun() {
        preferences.setLinuxDisplayBackend("wayland");
        WaylandSupport.clearLeftovers(context);
        assertFalse(GuiAppsSetupGuide.displayStored(context));
        assertEquals("x11", preferences.getLinuxDisplayBackend());

        preferences.setLinuxDisplayBackend("x11");
        WaylandSupport.clearLeftovers(context);
        assertTrue("a choice that still holds stays", GuiAppsSetupGuide.displayStored(context));
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.Q)
    public void whereWaylandRunsTheChoiceStays() {
        preferences.setLinuxDisplayBackend("wayland");
        WaylandSupport.clearLeftovers(context);
        assertEquals("wayland", preferences.getLinuxDisplayBackend());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aNewInstallOpensWaylandAndAnOlderOneStaysOnX11WithoutHavingChosenIt() {
        preferences.pinLinuxDisplayBackend(false);
        assertEquals("wayland", preferences.getLinuxDisplayBackend());
        // The next start is no first one any more.
        preferences.pinLinuxDisplayBackend(true);
        assertEquals("wayland", preferences.getLinuxDisplayBackend());

        preferences.getSharedPreferences().edit().clear().commit();
        preferences.pinLinuxDisplayBackend(true);
        assertEquals("x11", preferences.getLinuxDisplayBackend());
        assertFalse("set-up still recommends Wayland Display", GuiAppsSetupGuide.displayStored(context));

        preferences.setLinuxDisplayBackend("x11");
        assertTrue("X11 Display chosen in set-up is a choice", GuiAppsSetupGuide.displayStored(context));
    }

    /** Settings and {@code launcherctl} write the value itself, so the choice is noted where the change is heard. */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aChoiceMadeInSettingsIsOneOnTheWayBackToX11Too() {
        LinuxAppsMissingOffer.watchDisplayChoice(context);
        preferences.pinLinuxDisplayBackend(true);
        assertFalse(GuiAppsSetupGuide.displayStored(context));
        for (String value : new String[] {"wayland", "x11"}) {
            preferences.getSharedPreferences().edit()
                .putString(TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND, value).commit();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(value, GuiAppsSetupGuide.displayStored(context));
            assertEquals("shells started from now on get it", value.equals("wayland"),
                (boolean) org.robolectric.util.ReflectionHelpers.getField(WaylandAppRunner.shared(context), "waylandChosen"));
        }
    }
}
