package com.termux.shared.termux.settings.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * Corners and Margin keep one number each (spec one-bar-geometry-2026-12-13): every reader of the
 * old Corners and Margin reads the Look's Corners and the one Margin, and the old keys go once.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class OneShapeStoreTest {

    private SharedPreferences raw;
    private TermuxAppSharedPreferences preferences;

    @Before public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        raw = context.getSharedPreferences("one-shape-store", Context.MODE_PRIVATE);
        raw.edit().clear().commit();
        preferences = new TermuxAppSharedPreferences(context, raw, null);
    }

    @Test public void theOldReadersReadTheOneCornersAndMargin() {
        raw.edit().putInt(TERMUX_APP.KEY_LOOK_CORNERS, 14).putInt(TERMUX_APP.KEY_TRMX_WINDOWS_GAP, 6).commit();
        assertEquals(14, preferences.getSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS, -1));
        assertEquals(6, preferences.getSurfaceGlobalValue(SurfaceProperty.SIDE_GAP, -1));
        // The grid's cells read the same two numbers, whatever element asks.
        LookGrid grid = preferences.lookGrid();
        assertEquals(14, grid.value(LookGrid.Property.CORNERS, LookGrid.Element.DOCK));
        assertEquals(14, grid.value(LookGrid.Property.CORNERS, null));
        assertEquals(6, grid.value(LookGrid.Property.MARGIN, null));
    }

    @Test public void theOldWritersWriteTheOneCornersAndMargin() {
        preferences.setSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS, 10);
        preferences.setSurfaceGlobalValue(SurfaceProperty.SIDE_GAP, 3);
        assertEquals(10, preferences.getLookCornersDp());
        assertEquals(3, preferences.getTrmxMarginDp());
        preferences.lookGrid().write(LookGrid.Property.CORNERS, LookGrid.Element.KEYBOARD, 20);
        assertEquals("an element's own corner is not kept", 10, preferences.getLookCornersDp());
        preferences.lookGrid().write(LookGrid.Property.CORNERS, null, 99);
        assertEquals("held to the Look's cap", TERMUX_APP.MAX_LOOK_CORNERS_DP, preferences.getLookCornersDp());
        preferences.setSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS, -1);
        assertEquals("no \"follow the style\" any more", 0, preferences.getLookCornersDp());
    }

    @Test public void theOldKeysGoOnceAndTheOneNumbersStay() {
        raw.edit()
            .putInt(TERMUX_APP.KEY_LOOK_CORNERS, 18)
            .putInt(TERMUX_APP.KEY_TRMX_WINDOWS_GAP, 5)
            .putInt(TERMUX_APP.KEY_SURFACE_GLOBAL_CORNER_RADIUS, 40)
            .putInt(TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP, 12)
            .putInt(TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET, 12)
            .putInt(LookGrid.PREFIX + "corners.dock", 30)
            .putInt(LookGrid.PREFIX + "margin", 16)
            .putInt(LookGrid.PREFIX + "opacity.dock", 40)
            .commit();
        preferences.dropOldShapeKeys();
        assertFalse(raw.contains(TERMUX_APP.KEY_SURFACE_GLOBAL_CORNER_RADIUS));
        assertFalse(raw.contains(TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP));
        assertFalse(raw.contains(TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET));
        assertFalse(raw.contains(LookGrid.PREFIX + "corners.dock"));
        assertFalse(raw.contains(LookGrid.PREFIX + "margin"));
        assertTrue("other cells stay", raw.contains(LookGrid.PREFIX + "opacity.dock"));
        assertEquals("the Dock's Corners stay", 18, preferences.getLookCornersDp());
        assertEquals("the one Margin stays", 5, preferences.getTrmxMarginDp());

        // Once: a later old key is not looked for again.
        raw.edit().putInt(TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP, 9).commit();
        preferences.dropOldShapeKeys();
        assertTrue(raw.contains(TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP));
    }
}
