package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #500: Contrast (Softer, Default, Harder) on the Global card is the one reading control for every
 * surface: the stored choice sets the chrome bands' targets as well as the terminal's palette
 * (ADR 0014, "Contrast still sets the floors").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ContrastReachesEveryBandTest {

    private TermuxAppSharedPreferences prefs;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        prefs = TermuxAppSharedPreferences.build(context);
    }

    @Test
    public void theBandsFollowTheStoredContrast() {
        assertSame("a fresh install reads Default", LegibilityLevel.DEFAULT, LegibilityLevel.of(prefs));
        prefs.setTerminalContrastLevel("harder");
        assertSame(LegibilityLevel.HARDER, LegibilityLevel.of(prefs));
        assertEquals("body text on every band is held to 7:1", 7.0d,
            LegibilityLevel.of(prefs).target(OnGlass.TARGET_BODY_TEXT), 1e-9);
        prefs.setTerminalContrastLevel("softer");
        assertSame(LegibilityLevel.SOFTER, LegibilityLevel.of(prefs));
        assertSame("the terminal's palette reads the same choice",
            LegibilityLevel.SOFTER.terminalContrast, LegibilityLevel.terminalContrast(prefs));
    }
}
