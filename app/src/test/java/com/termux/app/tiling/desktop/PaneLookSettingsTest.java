package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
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
public class PaneLookSettingsTest {

    private Context context;
    private TermuxAppSharedPreferences prefs;
    private X11AppSettingsStore apps;
    private PaneLookSettings look;
    private StoredTrmxLookStore looks;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        prefs = TermuxAppSharedPreferences.build(context);
        apps = new X11AppSettingsStore(context);
        looks = new StoredTrmxLookStore(new MemoryLookStore());
        // A Float's raised Blur is pinned here; Thicker glass behind text turns it on.
        looks.setReadableGlass(true);
        look = new PaneLookSettings(prefs, looks, apps, id -> "app");
    }

    @Test public void theDefaultsAreTheTicketsOwn() {
        assertEquals(4, look.gapDp());
        assertEquals("the panes follow Global's Corners", StoredTrmxLookStore.DEFAULT_CORNER_DP, look.cornerDp());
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
        looks.pick(com.termux.app.look.TrmxLooks.CLEAR, true);
        java.util.List<Integer> asked = new java.util.ArrayList<>();
        look.setGlass((radiusPx, anchor, blurDp, tintPercent, paneId, floating) -> {
            asked.add(blurDp);
            return null;
        });
        android.view.View anchor = new android.view.View(context);
        int lookBlur = com.termux.app.look.TrmxLooks.shipped().find(com.termux.app.look.TrmxLooks.CLEAR).blur;
        assertEquals(lookBlur, look.glassBlurDp());
        assertEquals(com.termux.app.look.TrmxGlass.RAISED_BLUR_DP, look.floatGlassBlurDp());
        look.glass(10f, anchor, 0, 1L, false);
        look.glass(10f, anchor, 0, 2L, true);
        assertEquals(java.util.Arrays.asList(lookBlur, com.termux.app.look.TrmxGlass.RAISED_BLUR_DP), asked);
        // An own Windows Blur of 0 takes both down: the tiles' from Clear's and the Float's from 12.
        String raised = PaneLook.fingerprint(look);
        looks.setOwn(com.termux.app.look.TrmxSurface.WINDOWS, com.termux.app.look.TrmxProperty.BLUR, 0);
        assertEquals(0, look.glassBlurDp());
        assertEquals(0, look.floatGlassBlurDp());
        assertFalse("a Float's Blur restyles the windows", raised.equals(PaneLook.fingerprint(look)));
    }

    /** Open panes are restyled only when the fingerprint moved, so all their glass is built with is in it. */
    @Test public void theGrainAndTheRefractionReachOpenPanes() {
        com.termux.app.chrome.GlassRefraction.Look[] glass = {com.termux.app.chrome.GlassRefraction.Look.of(prefs)};
        look.setRefraction(() -> glass[0]);
        looks.setGrainStop(0);
        String base = PaneLook.fingerprint(look);
        assertEquals("nothing moved", base, PaneLook.fingerprint(look));
        looks.setGrainStop(2);
        String grained = PaneLook.fingerprint(look);
        assertNotEquals("Grain", base, grained);
        glass[0] = glass[0].withShine(glass[0].shine + 10);
        String bright = PaneLook.fingerprint(look);
        assertNotEquals("Edge brightness", grained, bright);
        glass[0] = glass[0].withEdgeShare(glass[0].edgeSharePercent - 10);
        assertNotEquals("Edge width", bright, PaneLook.fingerprint(look));
    }

    @Test public void anAppsOwnOpacityBeatsTheGlobalOne() {
        prefs.setTrmxLinuxOpacity(70);
        assertEquals(70, look.linuxOpacity("firefox"));
        apps.setOpacity("firefox", 40);
        assertEquals(40, look.linuxOpacity("firefox"));
        assertEquals(70, look.linuxOpacity("gimp"));
    }

    @Test public void aPaneWithNoKnownAppFollowsTheGlobalOpacity() {
        prefs.setTrmxLinuxOpacity(55);
        apps.setOpacity("firefox", 40);
        assertEquals(55, look.linuxOpacity(""));
    }

    /** Edit mode's Workspaces toggle writes the one word Settings reads; anything else is Below. */
    @Test public void theWorkspacesPlaceKeepsOnlyItsTwoWords() {
        prefs.setTrmxWorkspacesPlace("beside");
        assertEquals("beside", prefs.getTrmxWorkspacesPlace());
        prefs.setTrmxWorkspacesPlace("sideways");
        assertEquals("below", prefs.getTrmxWorkspacesPlace());
    }

    @Test public void theNumbersAreClamped() {
        prefs.setTrmxLinuxOpacity(1);
        assertEquals(20, prefs.getTrmxLinuxOpacity());
        prefs.setTrmxWindowsUnfocusedDim(99);
        assertEquals(60, prefs.getTrmxWindowsUnfocusedDim());
        prefs.setTrmxMarginDp(99);
        assertEquals(24, prefs.getTrmxMarginDp());
    }

    /**
     * #499: one Margin for the edge gap and the gap between panes. An install that had the
     * dock's own margin and the panes' Gap set differently keeps its Gap as the one Margin, so
     * nothing moves between its panes; the dock's old margin is no longer read.
     */
    @Test public void anUpgradeKeepsTheGapAsTheOneMargin() {
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit()
            .putInt(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_GAP, 8)
            .putInt(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_MARGIN, 14)
            .commit();
        assertEquals(8, prefs.getTrmxMarginDp());
        assertEquals("the dock keeps the Margin; the windows' gap is its own", 4, look.gapDp());
        assertEquals("the dock's gap from the screen's edge",
            8, com.termux.app.controlbar.ControlBarPlacement.marginDp(prefs));
    }

    /** The Margin is the dock's edge air only; the panes' gap is a key of its own. */
    @Test public void theMarginIsTheEdgeGapOnly() {
        prefs.setTrmxMarginDp(3);
        assertEquals(4, look.gapDp());
        prefs.setTrmxWindowsTileGapDp(6);
        assertEquals(6, look.gapDp());
        assertEquals(3, prefs.getTrmxMarginDp());
        prefs.setTrmxWindowsTileGapDp(99);
        assertEquals(24, look.gapDp());
        assertEquals(3, com.termux.app.controlbar.ControlBarPlacement.marginDp(prefs));
        assertEquals("a fresh install's Margin is the Gap's default",
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP,
            com.termux.app.controlbar.ControlBarPlacement.marginDp(null));
    }

    @Test public void thePanesFollowGlobalsCornersUntilTheyHoldTheirOwnAndTheTitleBarSideIsStored() {
        looks.setCornerRadiusDp(10);
        assertEquals("following Global", 10, look.cornerDp());
        prefs.setTrmxWindowsCornersDp(9);
        looks.setCornerRadiusDp(16);
        assertEquals("their own, whatever Global's", 9, look.cornerDp());
        prefs.setTrmxWindowsCornersDp(-3);
        assertEquals("a negative value follows Global again", 16, look.cornerDp());
        assertEquals(-1, prefs.getTrmxWindowsCornersDp());
        prefs.setTrmxWindowsCornersDp(99);
        assertEquals("Global's most", StoredTrmxLookStore.MAX_CORNER_DP, look.cornerDp());
        prefs.setTrmxWindowsTitleBar("bottom");
        assertTrue(look.titleBarAtBottom());
        prefs.setTrmxWindowsTitleBar("junk");
        assertFalse(look.titleBarAtBottom());
        assertTrue(PaneLook.fingerprint(look).contains("/false/"));
    }

    @Test public void aFreshInstallWearsTheTilesAndAnUpgradeKeepsWhatItSaw() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        PaneLookPin.run(raw, true);
        assertEquals(4, look.gapDp());
        assertEquals("following Global", StoredTrmxLookStore.DEFAULT_CORNER_DP, look.cornerDp());
        assertFalse(look.titleBarAtBottom());
        assertEquals("the dock does not move", 8, prefs.getTrmxMarginDp());

        raw.edit().clear().putInt("terl.look.corners", 20).putBoolean("used", true).commit();
        PaneLookPin.run(raw, false);
        assertEquals("an upgrade pins no corners: the panes follow Global as before", -1,
            prefs.getTrmxWindowsCornersDp());
        assertEquals("the old Gap", 8, look.gapDp());
        assertEquals(8, prefs.getTrmxMarginDp());
        prefs.setTrmxWindowsTileGapDp(6);
        PaneLookPin.run(raw, false);
        assertEquals("the pin runs once", 6, look.gapDp());
    }

    /** 2026-12-16: a new install's single windows go bare; an upgrade keeps them framed, once. */
    @Test public void aFreshInstallBaresASinglePaneAndAnUpgradeKeepsItFramed() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        PaneLookPin.run(raw, true);
        assertFalse("a new install: bare", look.frameSinglePane());
        assertFalse(raw.contains("terl_windows_frame_single_pane"));

        raw.edit().clear().putBoolean("used", true).commit();
        PaneLookPin.run(raw, false);
        assertTrue("an upgrade: framed, as it looked", look.frameSinglePane());
        prefs.setTrmxWindowsFrameSinglePane(false);
        PaneLookPin.run(raw, false);
        assertFalse("the pin runs once", look.frameSinglePane());

        raw.edit().clear().putBoolean("terl_windows_frame_single_pane", false).commit();
        PaneLookPin.run(raw, false);
        assertFalse("an upgrade that already chose keeps its choice", look.frameSinglePane());
    }

    /** 2026-12-23: Displays got a switch of their own, which an upgrade starts as the shared one stood. */
    @Test public void aSingleDisplayStaysFramedOrBareAcrossTheUpgradeThatGaveItASwitch() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        raw.edit().clear().putBoolean("terl_windows_frame_single_pane", true)
            .putBoolean("terl_frame_single_pane_pinned", true).commit();
        PaneLookPin.run(raw, false);
        assertTrue("framed, as it looked", look.frameSingleDisplay());
        prefs.setTrmxWindowsFrameSingleDisplay(false);
        PaneLookPin.run(raw, false);
        assertFalse("the pin runs once", look.frameSingleDisplay());
        assertTrue("the terminals keep theirs", look.frameSinglePane());

        raw.edit().clear().putBoolean("terl_windows_frame_single_pane", false)
            .putBoolean("terl_frame_single_pane_pinned", true).commit();
        PaneLookPin.run(raw, false);
        prefs.setTrmxWindowsFrameSinglePane(true);
        PaneLookPin.run(raw, false);
        assertFalse("bare, as it looked, whatever the terminals do after", look.frameSingleDisplay());
    }

    @Test public void theTitleBarCanBeOff() {
        prefs.setTrmxWindowsTitleBar("off");
        assertTrue(look.titleBarOff());
        assertFalse(look.titleBarAtBottom());
        String off = PaneLook.fingerprint(look);
        prefs.setTrmxWindowsTitleBar("top");
        assertFalse(look.titleBarOff());
        assertFalse("turning it off restyles the panes", off.equals(PaneLook.fingerprint(look)));
        assertTrue(PaneLookSettings.readsKey("terl_windows_frame_single_pane"));
    }

    @Test public void anUpgradeKeepsAStoredGapAndTheGlobalDefaultCorners() {
        android.content.SharedPreferences raw = prefs.getSharedPreferences();
        raw.edit().clear().putInt("terl_windows_gap", 12).putBoolean("used", true).commit();
        PaneLookPin.run(raw, false);
        assertEquals("the tile gap takes the stored Margin", 12, look.gapDp());
        assertEquals(12, prefs.getTrmxMarginDp());
        assertEquals(StoredTrmxLookStore.DEFAULT_CORNER_DP, look.cornerDp());
    }

    @Test public void onlyThePanesKeysAreRead() {
        assertTrue(PaneLookSettings.readsKey("terl_windows_corners"));
        assertTrue(PaneLookSettings.readsKey("terl_windows_tile_gap"));
        assertTrue(PaneLookSettings.readsKey("terl_windows_title_bar"));
        assertTrue(PaneLookSettings.readsKey("terl_windows_rim"));
        assertTrue(PaneLookSettings.readsKey("terl_linux_opacity"));
        assertTrue(PaneLookSettings.readsKey("x11_app_opacity_firefox"));
        assertFalse(PaneLookSettings.readsKey("terl_bar_margin"));
        assertFalse(PaneLookSettings.readsKey(null));
    }
}
