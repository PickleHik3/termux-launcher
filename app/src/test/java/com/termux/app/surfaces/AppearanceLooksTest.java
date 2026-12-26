package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.dock.DockLayoutPolicy;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;

/**
 * What the Looks' controls write, held as arithmetic: Icon size, Soft wallpaper's dim, and the
 * Corners and Margin ranges.
 */
public class AppearanceLooksTest {

    // ------------------------------------------------------------------------------ the slider

    /** The editor labels a stop by its Look's own name, so no shipped Look reads as Custom. */
    @Test
    public void everyLookStopHasItsOwnNameNotCustoms() {
        java.util.Set<Integer> names = new java.util.HashSet<>();
        for (SurfacePresets.Preset preset : SurfacePresets.presets()) {
            assertTrue(preset.id, preset.nameRes != com.termux.R.string.termux_surface_preset_custom);
            assertTrue(preset.id, names.add(preset.nameRes));
        }
    }

    // ------------------------------------------------------------------------------ the targets

    /**
     * Icon size is the pinned icon in dp, stored as the dock height scale that draws it. Its ends
     * are the smallest and largest icon the dock gives under each Style, for a row standing alone
     * and for one sharing its container, so no stretch of the slider is dead, and every value
     * comes back as itself (a lone row's within a dp).
     */
    @Test
    public void iconSizeIsTheIconTheDockDrawsUnderEachStyle() {
        for (boolean floating : new boolean[] {false, true}) {
            for (boolean alone : new boolean[] {false, true}) {
                for (float density : new float[] {2f, 2.625f, 2.75f, 3f, 3.5f}) {
                    assertIconSizeRange(floating, alone, density);
                }
            }
        }
    }

    private static void assertIconSizeRange(boolean floating, boolean alone, float density) {
        String at = (floating ? "Floating" : "Docked") + (alone ? " alone" : " shared")
            + " at " + density;
        int[] range = AppearanceLooks.iconSizeRangeDp(floating, alone, density);
        assertTrue(at, range[0] < range[1]);
        // The ends are the stretch's ends, and anything stored past them reads as them.
        assertEquals(at, range[0], AppearanceLooks.iconSizeValueFor(floating, alone,
            DockLayoutPolicy.minUsefulScale(), density));
        assertEquals(at, range[1], AppearanceLooks.iconSizeValueFor(floating, alone,
            DockLayoutPolicy.maxUsefulScale(floating), density));
        assertEquals(at, range[0], AppearanceLooks.iconSizeValueFor(floating, alone,
            TERMUX_APP.MIN_APP_LAUNCHER_BAR_HEIGHT, density));
        assertEquals(at, range[1], AppearanceLooks.iconSizeValueFor(floating, alone,
            TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT, density));
    }

    // --------------------------------------------------------------- Layout's Corners, Margin

    @Test
    public void cornersRunToFortyAndMarginToFortyEight() {
        assertEquals(40, AppearanceLooks.CORNERS_MAX_DP);
        assertEquals(0, AppearanceLooks.cornersDp(-1));
        assertEquals(40, AppearanceLooks.cornersDp(55));
        assertEquals(48, AppearanceLooks.MARGIN_MAX_DP);
        assertEquals(0, AppearanceLooks.marginDp(-1));
        assertEquals(48, AppearanceLooks.marginDp(90));
    }

    // --------------------------------------------------------------------------- Soft and Dim

    @Test
    public void softAddsItsDimUnderWhateverDimAdds() {
        assertEquals(0, AppearanceLooks.storedDim(false, 0));
        assertEquals(40, AppearanceLooks.storedDim(false, 40));
        assertEquals(AppearanceLooks.SOFT_DIM, AppearanceLooks.storedDim(true, 0));
        assertEquals(AppearanceLooks.SOFT_DIM + 30, AppearanceLooks.storedDim(true, 30));
        assertEquals(100, AppearanceLooks.storedDim(true, 90));
        assertEquals(100, AppearanceLooks.storedDim(false, 130));
    }

    @Test
    public void withSoftOnDimShowsOnlyTheDimAboveSoftsOwn() {
        assertEquals(0, AppearanceLooks.dimSliderValue(true, AppearanceLooks.SOFT_DIM));
        assertEquals(30, AppearanceLooks.dimSliderValue(true, AppearanceLooks.SOFT_DIM + 30));
        assertEquals(0, AppearanceLooks.dimSliderValue(true, 10));
        assertEquals(10, AppearanceLooks.dimSliderValue(false, 10));
        assertEquals(100 - AppearanceLooks.SOFT_DIM, AppearanceLooks.dimSliderMax(true));
        assertEquals(100, AppearanceLooks.dimSliderMax(false));
    }

    /** Switching Soft keeps the extra dim the user asked for, and the slider reads it back. */
    @Test
    public void softAndDimComposeAndRoundTrip() {
        for (int extra = 0; extra <= AppearanceLooks.dimSliderMax(true); extra += 5) {
            int stored = AppearanceLooks.storedDim(true, extra);
            assertEquals(extra, AppearanceLooks.dimSliderValue(true, stored));
            int off = AppearanceLooks.storedDim(false,
                AppearanceLooks.dimSliderValue(true, stored));
            assertEquals(extra, off);
        }
        for (int dim = 0; dim <= 100; dim += 5)
            assertEquals(dim, AppearanceLooks.dimSliderValue(false,
                AppearanceLooks.storedDim(false, dim)));
    }
}
