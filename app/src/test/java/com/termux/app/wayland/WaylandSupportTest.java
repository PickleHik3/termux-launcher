package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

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
}
