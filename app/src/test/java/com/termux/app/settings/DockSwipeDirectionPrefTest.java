package com.termux.app.settings;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** A swipe on the Dock follows the finger unless the stored choice is "directional". */
@RunWith(RobolectricTestRunner.class)
public class DockSwipeDirectionPrefTest {

    private TermuxAppSharedPreferences prefs;

    @Before public void setUp() {
        prefs = TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication(), false);
        assertNotNull(prefs);
        prefs.getSharedPreferences().edit().clear().commit();
    }

    private void store(String value) {
        prefs.getSharedPreferences().edit().putString(TERMUX_APP.KEY_TRMX_DOCK_SWIPE_DIRECTION, value).commit();
    }

    @Test public void absentEmptyNaturalOrUnknownFollowTheFinger() {
        assertTrue("absent", prefs.isTrmxDockSwipeFollows());
        store("");
        assertTrue("empty", prefs.isTrmxDockSwipeFollows());
        store(TERMUX_APP.TRMX_DOCK_SWIPE_NATURAL);
        assertTrue("natural", prefs.isTrmxDockSwipeFollows());
        store("sideways");
        assertTrue("unknown", prefs.isTrmxDockSwipeFollows());
    }

    @Test public void onlyDirectionalPointsTheWay() {
        store(TERMUX_APP.TRMX_DOCK_SWIPE_DIRECTIONAL);
        assertFalse(prefs.isTrmxDockSwipeFollows());
    }
}
