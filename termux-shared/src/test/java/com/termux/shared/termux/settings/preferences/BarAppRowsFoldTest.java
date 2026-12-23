package com.termux.shared.termux.settings.preferences;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The retired Rows of apps: its bigger icons become the Icon size, once. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BarAppRowsFoldTest {

    private static final String ROWS = "terl_bar_app_rows";
    private SharedPreferences prefs;
    private TermuxAppSharedPreferences preferences;

    @Before public void setUp() {
        Application context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences("rows", Application.MODE_PRIVATE);
        preferences = new TermuxAppSharedPreferences(context, prefs, null);
    }

    @Test public void oneRowOfBiggerIconsKeepsItsSizeAndOnlyOnce() {
        prefs.edit().putBoolean(ROWS, false).commit();
        preferences.setTrmxBarAppIconSize(110);
        preferences.foldBarAppRows();
        assertEquals(138, preferences.getTrmxBarAppIconSize());
        preferences.foldBarAppRows();
        assertEquals("not at the next start", 138, preferences.getTrmxBarAppIconSize());
    }

    @Test public void rowsOfAppsLeavesTheSizeAlone() {
        prefs.edit().putBoolean(ROWS, true).commit();
        preferences.foldBarAppRows();
        assertEquals(100, preferences.getTrmxBarAppIconSize());
    }
}
