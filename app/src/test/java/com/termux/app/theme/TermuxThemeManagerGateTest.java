package com.termux.app.theme;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A wallpaper-colour recreate waits while an edit-mode visit holds the gate (a tried photo moves
 * the app-only colours, and a recreate then would end the visit and put the photo back), and runs
 * once the gate lets go: held back, never dropped.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TermuxThemeManagerGateTest {

    @Test public void aColourRecreateWaitsForTheGateAndThenRuns() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        // Themed with an app-only seed; the launcher now wears the system's colours: a move.
        TermuxThemeManager.markThemed(activity, 0xFF336699);
        boolean[] held = {true};
        TermuxThemeManager.setRecreateGate(activity, () -> held[0]);

        assertFalse("no recreate while edit mode is open", TermuxThemeManager.recreateIfWallpaperColorsMoved(activity));
        assertTrue("the recreate is owed", TermuxThemeManager.recreateOwed(activity));
        // A second check while held still waits.
        assertFalse(TermuxThemeManager.recreateIfWallpaperColorsMoved(activity));

        held[0] = false;
        assertTrue("the gate letting go runs the owed recreate", TermuxThemeManager.gateOpened(activity));
        assertFalse(TermuxThemeManager.recreateOwed(activity));
    }

    @Test public void aGateWithNothingOwedRecreatesNothing() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TermuxThemeManager.markThemed(activity, null);
        TermuxThemeManager.setRecreateGate(activity, () -> false);
        assertFalse(TermuxThemeManager.gateOpened(activity));
        assertFalse(TermuxThemeManager.recreateIfWallpaperColorsMoved(activity));
    }
}
