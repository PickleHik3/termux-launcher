package com.termux.app.surfaces;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Pins the preset round-trip: a Look applied to any state is its recipe, detaches nothing, never
 * touches Style, and the selection ring's match test agrees. Plus the fifth
 * card, which is the user's own saved look rather than one this build ships.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SurfacePresetsTest {

    private TermuxAppSharedPreferences preferences;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication().getApplicationContext();
        SharedPreferences store =
            context.getSharedPreferences("surface-presets-test", Context.MODE_PRIVATE);
        store.edit().clear().commit();
        preferences = new TermuxAppSharedPreferences(context, store, null);
        com.termux.app.look.TerminalPageIdFixture.give(preferences);
    }

    private static SurfacePresets.Preset preset(String id) {
        for (SurfacePresets.Preset preset : SurfacePresets.presets())
            if (preset.id.equals(id)) return preset;
        throw new AssertionError(id);
    }

    @Test
    public void theLooksAreOrderedClearFrostedTintedSolidLiquid() {
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (SurfacePresets.Preset preset : SurfacePresets.presets())
            ids.add(preset.id);
        assertEquals(java.util.Arrays.asList("minimal", "frost", "stock", "solid", "liquid"), ids);
    }

    @Test
    public void applyingTintWritesItsRecipeDetachesNothingAndLeavesStyleAlone() {
        preferences.setSurfaceGlobalValue(SurfaceProperty.BLUR, 25);
        preferences.detachSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.GRAIN, 77);
        preferences.setAppLauncherDockStyle(TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_ROUNDED);

        SurfacePresets.Preset tint = preset("stock");
        SurfacePresets.apply(preferences, tint);

        // Glass 40.
        assertEquals(12, preferences.getSurfaceGlobalValue(SurfaceProperty.BLUR));
        assertEquals(46, preferences.getSurfaceGlobalValue(SurfaceProperty.OPACITY));
        assertEquals(4, preferences.getSurfaceGlobalValue(SurfaceProperty.GRAIN));
        // A Look never detaches a surface and never touches Style.
        for (SurfaceEditorRows.Row row : SurfaceEditorRows.rows())
            assertTrue(row.slot + "/" + row.property,
                preferences.isSurfaceInheriting(row.slot, row.property));
        assertEquals(TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_ROUNDED,
            preferences.getAppLauncherDockStyle());

        assertTrue(SurfacePresets.matches(preferences, tint));
        assertFalse(SurfacePresets.matches(preferences, preset("frost")));

        // The match ignores Style.
        preferences.setAppLauncherDockStyle(TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_DEFAULT);
        assertTrue(SurfacePresets.matches(preferences, tint));
    }

    /** A Look leaves the Custom-only values where they are; it names none of them. */
    @Test
    public void aLookNamesNoneOfTheCustomOnlyValues() {
        for (SurfacePresets.Preset preset : SurfacePresets.presets()) {
            assertFalse(preset.values.containsKey(TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_OPACITY));
            assertFalse(preset.values.containsKey(TERMUX_APP.KEY_WALLPAPER_BACKDROP_DIM));
            assertFalse(preset.values.containsKey(SoftWallpaper.KEY_WALLPAPER_SOFT));
        }
    }

    // ------------------------------------------------------------- corners and margins (Layout)

    @Test
    public void theLayoutOwnedKeysAreCornersSideGapsAndTheTerminalsMargin() {
        assertTrue(SurfacePresets.isLayoutOwned(TERMUX_APP.KEY_SURFACE_GLOBAL_CORNER_RADIUS));
        assertTrue(SurfacePresets.isLayoutOwned(TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP));
        assertTrue(SurfacePresets.isLayoutOwned(TERMUX_APP.KEY_TERMINAL_CORNER_RADIUS));
        assertTrue(SurfacePresets.isLayoutOwned(TERMUX_APP.KEY_TERMINAL_PANE_GAP));
        assertTrue(SurfacePresets.isLayoutOwned(TermuxAppSharedPreferences.surfaceOverrideKey(
            SurfaceSlot.DOCK, SurfaceProperty.CORNER_RADIUS)));
        assertTrue(SurfacePresets.isLayoutOwned(TermuxAppSharedPreferences.surfaceOverrideKey(
            SurfaceSlot.DOCK, SurfaceProperty.SIDE_GAP)));
        assertFalse(SurfacePresets.isLayoutOwned(TERMUX_APP.KEY_SURFACE_GLOBAL_BLUR));
        assertFalse(SurfacePresets.isLayoutOwned(TermuxAppSharedPreferences.surfaceOverrideKey(
            SurfaceSlot.DOCK, SurfaceProperty.GRAIN)));
        // The key caps' radius is the keyboard's Key corners, not the global shape.
        assertFalse(SurfacePresets.isLayoutOwned(
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP));
    }

    /** Switching Looks keeps the user's Layout corners and margin, one value each. */
    @Test
    public void switchingLooksKeepsCornersAndMargins() {
        preferences.setSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS, 20);
        preferences.setTerminalCornerRadius(33);
        preferences.setSurfaceGlobalValue(SurfaceProperty.SIDE_GAP, 21);
        preferences.setTerminalPaneGap(9);

        for (SurfacePresets.Preset preset : SurfacePresets.presets()) {
            SurfacePresets.apply(preferences, preset);
            assertEquals(preset.id, 20,
                preferences.getSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS));
            assertEquals(preset.id, 33, preferences.getTerminalCornerRadius());
            assertEquals(preset.id, 21, preferences.getSurfaceGlobalValue(SurfaceProperty.SIDE_GAP));
            assertEquals(preset.id, 9, preferences.getTerminalPaneGap());
            // The Look still reads as applied: its ring does not care about the shape.
            assertTrue(preset.id, SurfacePresets.matches(preferences, preset));
        }
    }

    @Test
    public void everyLookResetsTheTintToItsOwnAmount() {
        for (SurfacePresets.Preset preset : SurfacePresets.presets()) {
            int amount = "stock".equals(preset.id) ? 35 : 0;
            assertEquals(preset.id, amount, preset.values.get(SurfacePresets.cellKey(null, SurfaceProperty.TINT)));
            preferences.setSurfaceGlobalValue(SurfaceProperty.TINT, 20);
            preferences.detachSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.TINT, 10);
            SurfacePresets.apply(preferences, preset);
            assertEquals(preset.id, amount, preferences.getSurfaceGlobalValue(SurfaceProperty.TINT));
            assertTrue(preset.id,
                preferences.isSurfaceInheriting(SurfaceSlot.STATUS, SurfaceProperty.TINT));
            assertTrue(preset.id, SurfacePresets.matches(preferences, preset));
        }
    }

    /** A saved look stores its cells under grid keys and reads them back as the look names them. */
    @Test
    public void aSavedLookStoresGridKeysAndReadsThemBack() throws Exception {
        java.util.Map<String, Object> look = new java.util.LinkedHashMap<>();
        look.put(SurfacePresets.cellKey(null, SurfaceProperty.BLUR),
            com.termux.shared.termux.settings.preferences.FrostStops.TINT);
        look.put(SurfacePresets.cellKey(SurfaceSlot.DOCK, SurfaceProperty.OPACITY), 70);
        look.put(TERMUX_APP.KEY_SURFACE_GLASS_RIM, TERMUX_APP.GLASS_RIM_HAIRLINE);
        org.json.JSONObject json = new org.json.JSONObject(SurfacePresets.serialize(look));
        assertEquals(com.termux.shared.termux.settings.preferences.FrostStops.TINT,
            json.getInt("look.frost"));
        assertEquals(70, json.getInt("look.opacity.dock"));
        assertFalse(json.has(TERMUX_APP.KEY_SURFACE_GLOBAL_BLUR));
        assertFalse(json.has(TERMUX_APP.KEY_APP_BAR_OPACITY));
        java.util.Map<String, Object> back = SurfacePresets.deserialize(json.toString());
        assertEquals(com.termux.shared.termux.settings.preferences.FrostStops.TINT,
            back.get(SurfacePresets.cellKey(null, SurfaceProperty.BLUR)));
        assertEquals(70, back.get(SurfacePresets.cellKey(SurfaceSlot.DOCK, SurfaceProperty.OPACITY)));
    }

    /**
     * Nothing visible moved with the grid keys: every element resolves, through the grid, to the
     * numbers the shipped table has always written (blur as the dp of its stop), over a store that
     * held detached cells the Look must clear.
     */
    @Test
    public void everyShippedLookResolvesTheNumbersItAlwaysDid() {
        String[] ids = {"minimal", "frost", "stock", "solid"};
        int[][] want = {{7, 10, 0, 0}, {25, 60, 7, 0}, {12, 46, 4, 35}, {0, 100, 0, 0}};
        for (int i = 0; i < ids.length; i++) {
            preferences.detachSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.OPACITY, 99);
            preferences.detachSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.BLUR, 36);
            SurfacePresets.apply(preferences, preset(ids[i]));
            com.termux.shared.termux.settings.preferences.LookGrid grid = preferences.lookGrid();
            for (com.termux.shared.termux.settings.preferences.LookGrid.Element element
                    : com.termux.shared.termux.settings.preferences.LookGrid.Element.values()) {
                String at = ids[i] + " on " + element;
                assertEquals(at, want[i][0], com.termux.shared.termux.settings.preferences.FrostStops
                    .blurDpFor(grid.value(com.termux.shared.termux.settings.preferences
                        .LookGrid.Property.FROST, element)));
                assertEquals(at, want[i][1], grid.value(com.termux.shared.termux.settings.preferences
                    .LookGrid.Property.OPACITY, element));
                assertEquals(at, want[i][2], grid.value(com.termux.shared.termux.settings.preferences
                    .LookGrid.Property.GRAIN, element));
                assertEquals(at, want[i][3], grid.value(com.termux.shared.termux.settings.preferences
                    .LookGrid.Property.TINT, element));
            }
            assertTrue(ids[i], SurfacePresets.matches(preferences, preset(ids[i])));
        }
    }

    /** A Custom look saved before the grid is rewritten under grid keys, once. */
    @Test
    public void anOldSavedCustomIsRewrittenUnderGridKeys() throws Exception {
        org.json.JSONObject old = new org.json.JSONObject();
        old.put("format_version", 5);
        old.put(TERMUX_APP.KEY_SURFACE_GLOBAL_OPACITY, 30);
        preferences.setSurfaceCustomPreset(old.toString());
        SurfacePresets.rewriteStoredCustom(preferences);
        org.json.JSONObject now = new org.json.JSONObject(preferences.getSurfaceCustomPreset());
        assertEquals(30, now.getInt("look.opacity"));
        assertFalse(now.has(TERMUX_APP.KEY_SURFACE_GLOBAL_OPACITY));
    }
}
