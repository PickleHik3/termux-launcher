package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.x11.X11AppSettingsStore;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WindowLookSettingsTest {

    private Context context;
    private TermuxAppSharedPreferences prefs;
    private X11AppSettingsStore apps;
    private WindowLookSettings look;
    private StoredTerlLookStore looks;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        prefs = TermuxAppSharedPreferences.build(context);
        apps = new X11AppSettingsStore(context);
        looks = new StoredTerlLookStore(new MemoryLookStore());
        look = new WindowLookSettings(prefs, looks, apps, id -> "app");
    }

    @Test public void theDefaultsAreTheTicketsOwn() {
        assertEquals(4, look.gapDp());
        assertEquals("tiles are nearly square", 4, look.cornerDp());
        assertFalse(look.titleBarAtBottom());
        assertTrue(look.rimOn());
        assertEquals("the primary role", "primary", look.rimColour());
        assertEquals(0, look.unfocusedDimPercent());
        assertEquals(100, look.linuxOpacity("firefox"));
    }

    /**
     * 2026-12-11: a Float stands over tiles, widgets and other Floats, so it wears the raised Blur;
     * a tile, which stands on the wallpaper, wears the Look's (Prism: its least frost).
     */
    @Test public void aFloatsGlassIsBuiltAtTheRaisedBlurATilesAtTheLooks() {
        looks.pick(com.termux.app.look.TerlLooks.PRISM, true);
        java.util.List<Integer> asked = new java.util.ArrayList<>();
        look.setGlass((radiusPx, anchor, blurDp, tintPercent, windowId, floating) -> {
            asked.add(blurDp);
            return null;
        });
        android.view.View anchor = new android.view.View(context);
        int prismBlur = com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(com.termux.shared.termux.settings.preferences.FrostStops.PRISM);
        assertEquals(prismBlur, look.glassBlurDp());
        assertEquals(com.termux.app.look.TerlGlass.RAISED_BLUR_DP, look.floatGlassBlurDp());
        look.glass(10f, anchor, 0, 1L, false);
        look.glass(10f, anchor, 0, 2L, true);
        assertEquals(java.util.Arrays.asList(prismBlur, com.termux.app.look.TerlGlass.RAISED_BLUR_DP), asked);
        // An own Windows Blur of 0 takes both down: the tiles' from Prism's and the Float's from 12.
        String raised = WindowLook.fingerprint(look);
        looks.setOwn(com.termux.app.look.TerlSurface.WINDOWS, com.termux.app.look.TerlProperty.BLUR, 0);
        assertEquals(0, look.glassBlurDp());
        assertEquals(0, look.floatGlassBlurDp());
        assertFalse("a Float's Blur restyles the windows", raised.equals(WindowLook.fingerprint(look)));
    }

    @Test public void anAppsOwnOpacityBeatsTheGlobalOne() {
        prefs.setTerlLinuxOpacity(70);
        assertEquals(70, look.linuxOpacity("firefox"));
        apps.setOpacity("firefox", 40);
        assertEquals(40, look.linuxOpacity("firefox"));
        assertEquals(70, look.linuxOpacity("gimp"));
    }

    @Test public void aWindowWithNoKnownAppFollowsTheGlobalOpacity() {
        prefs.setTerlLinuxOpacity(55);
        apps.setOpacity("firefox", 40);
        assertEquals(55, look.linuxOpacity(""));
    }

    /** Edit mode's Workspaces toggle writes the one word Settings reads; anything else is Below. */
    @Test public void theWorkspacesPlaceKeepsOnlyItsTwoWords() {
        prefs.setTerlWorkspacesPlace("beside");
        assertEquals("beside", prefs.getTerlWorkspacesPlace());
        prefs.setTerlWorkspacesPlace("sideways");
        assertEquals("below", prefs.getTerlWorkspacesPlace());
    }

    @Test public void theNumbersAreClamped() {
        prefs.setTerlLinuxOpacity(1);
        assertEquals(20, prefs.getTerlLinuxOpacity());
        prefs.setTerlWindowsUnfocusedDim(99);
        assertEquals(60, prefs.getTerlWindowsUnfocusedDim());
        prefs.setTerlMarginDp(99);
        assertEquals(24, prefs.getTerlMarginDp());
    }

    /**
     * #499: one Margin for the edge gap and the gap between windows. An install that had the
     * dock's own margin and the windows' Gap set differently keeps its Gap as the one Margin, so
     * nothing moves between its windows; the dock's old margin is no longer read.
     */
    @Test public void anUpgradeKeepsTheGapAsTheOneMargin() {
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit()
            .putInt(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERL_WINDOWS_GAP, 8)
            .putInt(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERL_BAR_MARGIN, 14)
            .commit();
        assertEquals(8, prefs.getTerlMarginDp());
        assertEquals("the dock keeps the Margin; the windows' gap is its own", 4, look.gapDp());
        assertEquals("the dock's gap from the screen's edge",
            8, com.termux.app.controlbar.ControlBarPlacement.marginDp(prefs));
    }

    /** The Margin is the dock's edge air only; the windows' gap is a key of its own. */
    @Test public void theMarginIsTheEdgeGapOnly() {
        prefs.setTerlMarginDp(3);
        assertEquals(4, look.gapDp());
        prefs.setTerlWindowsTileGapDp(6);
        assertEquals(6, look.gapDp());
        assertEquals(3, prefs.getTerlMarginDp());
        prefs.setTerlWindowsTileGapDp(99);
        assertEquals(24, look.gapDp());
        assertEquals(3, com.termux.app.controlbar.ControlBarPlacement.marginDp(prefs));
        assertEquals("a fresh install's Margin is the Gap's default",
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TERL_WINDOWS_GAP,
            com.termux.app.controlbar.ControlBarPlacement.marginDp(null));
    }

    @Test public void theWindowsOwnCornersIgnoreGlobalsAndTheTitleBarSideIsStored() {
        look = new WindowLookSettings(prefs, new StoredTerlLookStore(new MemoryLookStore()), apps, id -> "app");
        prefs.setTerlWindowsCornersDp(9);
        assertEquals(9, look.cornerDp());
        prefs.setTerlWindowsCornersDp(-3);
        assertEquals("no negative radius", 0, look.cornerDp());
        prefs.setTerlWindowsCornersDp(99);
        assertEquals(48, look.cornerDp());
        prefs.setTerlWindowsTitleBar("bottom");
        assertTrue(look.titleBarAtBottom());
        prefs.setTerlWindowsTitleBar("junk");
        assertFalse(look.titleBarAtBottom());
        assertTrue(WindowLook.fingerprint(look).contains("/false/"));
    }

    @Test public void aFreshInstallWearsTheTilesAndAnUpgradeKeepsWhatItSaw() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        WindowLookPin.run(raw, true);
        assertEquals(4, look.gapDp());
        assertEquals(4, look.cornerDp());
        assertFalse(look.titleBarAtBottom());
        assertEquals("the dock does not move", 8, prefs.getTerlMarginDp());

        raw.edit().clear().putInt("terl.look.corners", 20).putBoolean("used", true).commit();
        WindowLookPin.run(raw, false);
        assertEquals("the stored Global corners", 20, look.cornerDp());
        assertEquals("the old Gap", 8, look.gapDp());
        assertEquals(8, prefs.getTerlMarginDp());
        prefs.setTerlWindowsCornersDp(6);
        WindowLookPin.run(raw, false);
        assertEquals("the pin runs once", 6, look.cornerDp());
    }

    @Test public void anUpgradeKeepsAStoredGapAndTheGlobalDefaultCorners() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        raw.edit().clear().putInt("terl_windows_gap", 12).putBoolean("used", true).commit();
        WindowLookPin.run(raw, false);
        assertEquals("the tile gap takes the stored Margin", 12, look.gapDp());
        assertEquals(12, prefs.getTerlMarginDp());
        assertEquals(StoredTerlLookStore.DEFAULT_CORNER_DP, look.cornerDp());
    }

    @Test public void onlyTheWindowsKeysAreRead() {
        assertTrue(WindowLookSettings.readsKey("terl_windows_corners"));
        assertTrue(WindowLookSettings.readsKey("terl_windows_tile_gap"));
        assertTrue(WindowLookSettings.readsKey("terl_windows_title_bar"));
        assertTrue(WindowLookSettings.readsKey("terl_windows_rim"));
        assertTrue(WindowLookSettings.readsKey("terl_linux_opacity"));
        assertTrue(WindowLookSettings.readsKey("x11_app_opacity_firefox"));
        assertFalse(WindowLookSettings.readsKey("terl_bar_margin"));
        assertFalse(WindowLookSettings.readsKey(null));
    }
}
