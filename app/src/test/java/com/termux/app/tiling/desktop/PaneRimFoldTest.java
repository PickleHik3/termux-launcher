package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/** The one-time fold of the rim's switch and colour into one colour. */
@RunWith(RobolectricTestRunner.class)
public class PaneRimFoldTest {

    private SharedPreferences prefs;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences("rim-fold-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
    }

    private String colour() {
        return prefs.getString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, null);
    }

    @Test public void aRimThatWasOffKeepsItsColourAtZeroOpacity() {
        prefs.edit().putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, false)
            .putString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, "red").commit();
        PaneRimFold.run(prefs, false);
        assertEquals("#EF535000", colour());
        assertTrue(prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_FOLDED, false));
    }

    @Test public void aRimThatWasOffOnTheAccentHasNoVisibleRimEither() {
        prefs.edit().putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, false).commit();
        PaneRimFold.run(prefs, false);
        assertEquals(0f, RimColour.opacity(RimColour.parseHex(colour())), 0f);
    }

    @Test public void aNamedColourBecomesTheSameCustomColour() {
        prefs.edit().putString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, "blue").commit();
        PaneRimFold.run(prefs, false);
        assertEquals("#42A5F5FF", colour());
    }

    @Test public void theAccentBecomesThePrimaryRole() {
        prefs.edit().putString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, "accent").commit();
        PaneRimFold.run(prefs, false);
        assertEquals("primary", colour());
    }

    @Test public void aDefaultInstallIsLeftAsItIs() {
        PaneRimFold.run(prefs, false);
        assertNull("nothing stored, the default reads", colour());
        assertTrue(prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_FOLDED, false));
    }

    @Test public void aNewInstallStoresNoColour() {
        prefs.edit().putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, false).commit();
        PaneRimFold.run(prefs, true);
        assertNull(colour());
        assertTrue(prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_FOLDED, false));
    }

    @Test public void itRunsOnceAColourPickedLaterIsNeverFoldedAgain() {
        prefs.edit().putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, false)
            .putString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, "green").commit();
        PaneRimFold.run(prefs, false);
        prefs.edit().putString(TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, "#12345678").commit();
        PaneRimFold.run(prefs, false);
        assertEquals("#12345678", colour());
    }

    @Test public void theSwitchsOwnStoredValueIsLeftWhereItIs() {
        prefs.edit().putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, false).commit();
        PaneRimFold.run(prefs, false);
        assertFalse(prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_RIM, true));
    }
}
