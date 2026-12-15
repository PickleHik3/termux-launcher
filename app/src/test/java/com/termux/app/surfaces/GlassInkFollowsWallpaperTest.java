package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.chrome.GlassLook;
import com.termux.shared.termux.settings.preferences.PageLookKeys;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;

/**
 * Dark glass wears the scheme's ink, which follows the wallpaper; the fixed Obsidian navy that
 * pre.8 wrote for Frosted is replaced once and not written again by any Look on dark glass.
 * Light glass keeps Obsidian's white.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class GlassInkFollowsWallpaperTest {

    private static final int DARK_A = 0xCC141218;
    private static final int DARK_B = 0xCC10201A;
    /** The format a pre.8 install stored. */
    private static final int PRE_8_FORMAT = 5;

    private Context context;
    private SharedPreferences store;
    private TermuxAppSharedPreferences preferences;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication().getApplicationContext();
        store = context.getSharedPreferences("glass-ink-test", Context.MODE_PRIVATE);
        store.edit().clear().commit();
        preferences = new TermuxAppSharedPreferences(context, store, null);
    }

    private void startUp(boolean lookFresh) {
        store.edit().putInt(PageLookKeys.KEY_TERMINAL_PAGE_ID, 0).apply();
        preferences.migrateLookGrid(Collections.emptyList(), lookFresh);
        GlassControlsMigration.runAtStartUp(preferences, lookFresh);
    }

    private void assertFollowsTheWallpaper() {
        GlassLook look = GlassLook.of(preferences);
        assertNotEquals("a different wallpaper base gives a different ink",
            look.tintBase(DARK_A), look.tintBase(DARK_B));
        assertEquals("the ink is the base itself", DARK_A, look.tintBase(DARK_A));
    }

    /** A store pre.8 left behind: used, on Frosted's Obsidian ink, format 5. */
    private void storePre8() {
        store.edit().putString("current_session", "a-session").commit();
        preferences.setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_OBSIDIAN);
        store.edit().putInt(TERMUX_APP.KEY_SURFACE_GLASS_CONTROLS_FORMAT, PRE_8_FORMAT)
            .putBoolean(TERMUX_APP.KEY_SHIPPED_SURFACE_DEFAULTS_ADOPTED, true)
            .putBoolean("look_grid_migrated", true).commit();
    }

    @Test
    public void aFreshInstallInksFromTheWallpaper() {
        startUp(true);
        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME, preferences.getSurfaceGlassTint());
        assertFollowsTheWallpaper();
    }

    @Test
    public void aPostResetInstallInksFromTheWallpaper() {
        store.edit().putString("current_session", "a-session").commit();
        preferences.setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_OBSIDIAN);
        // AppearanceReset hands the look steps a fresh start; the ink it deleted is rewritten.
        store.edit().remove(TERMUX_APP.KEY_SURFACE_GLASS_TINT).commit();
        startUp(true);
        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME, preferences.getSurfaceGlassTint());
        assertFollowsTheWallpaper();
    }

    @Test
    public void anInstallHoldingPre8sObsidianIsRewrittenOnceAndNotAgain() {
        storePre8();
        assertFalse(GlassLook.of(preferences).tintBase(DARK_A) == DARK_A);

        startUp(false);
        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME, preferences.getSurfaceGlassTint());
        assertFollowsTheWallpaper();

        // A later deliberate write survives every later start.
        preferences.setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_OBSIDIAN);
        startUp(false);
        assertEquals(TERMUX_APP.GLASS_TINT_OBSIDIAN, preferences.getSurfaceGlassTint());
    }

    @Test
    public void lightGlassKeepsItsWhiteInk() {
        storePre8();
        store.edit().putBoolean(SurfacePresets.KEY_LOOKS_LIGHT_GLASS, true).commit();

        startUp(false);

        assertEquals(TERMUX_APP.GLASS_TINT_OBSIDIAN, preferences.getSurfaceGlassTint());
        assertEquals(0xCCFFFFFF, GlassLook.of(preferences).tintBase(0xCCFDF8FF));
    }

    @Test
    public void aSavedCustomHoldingObsidianIsRewrittenToo() {
        storePre8();
        SurfacePresets.saveCustom(preferences);
        assertEquals(TERMUX_APP.GLASS_TINT_OBSIDIAN,
            SurfacePresets.custom(preferences).values.get(TERMUX_APP.KEY_SURFACE_GLASS_TINT));

        startUp(false);

        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME,
            SurfacePresets.custom(preferences).values.get(TERMUX_APP.KEY_SURFACE_GLASS_TINT));
    }

    @Test
    public void noLookOnDarkGlassWritesObsidianAndLightFrostedAloneDoes() {
        for (SurfacePresets.Preset preset : SurfacePresets.presets(false))
            assertNotEquals(preset.id, TERMUX_APP.GLASS_TINT_OBSIDIAN,
                preset.values.get(TERMUX_APP.KEY_SURFACE_GLASS_TINT));
        for (SurfacePresets.Preset preset : SurfacePresets.presets(true)) {
            Object tint = preset.values.get(TERMUX_APP.KEY_SURFACE_GLASS_TINT);
            assertEquals(preset.id, "frost".equals(preset.id)
                ? TERMUX_APP.GLASS_TINT_OBSIDIAN : TERMUX_APP.DEFAULT_SURFACE_GLASS_TINT, tint);
        }
    }

    @Test
    public void frostedFollowsTheGlassThemeBetweenTheTwoInks() {
        startUp(true);
        SurfacePresets.Preset dark = SurfacePresets.presets(false).get(1);
        assertEquals("frost", dark.id);
        SurfacePresets.apply(preferences, dark);
        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME, preferences.getSurfaceGlassTint());

        assertTrue(SurfacePresets.followGlassTheme(preferences, true));
        assertEquals(TERMUX_APP.GLASS_TINT_OBSIDIAN, preferences.getSurfaceGlassTint());
        assertTrue(SurfacePresets.followGlassTheme(preferences, false));
        assertEquals(TERMUX_APP.GLASS_TINT_SCHEME, preferences.getSurfaceGlassTint());
    }
}
