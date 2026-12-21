package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.app.tiling.desktop.PaneLook;

import org.junit.Test;

/**
 * The specs Trmx's glass wears carry the Trmx look's tint (hue, amount), Opacity and Blur: a
 * window and a sheet are built by the same tint reads.
 */
public class TrmxGlassSpecsTest {

    private final TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());

    @Test
    public void theTintColourAndCustomTintReachAWindowAndASheetAlike() {
        looks.setCustomTint(40);
        looks.pick(TrmxLookStore.CUSTOM, true);
        looks.setTint(TrmxLookStore.TINT_PRIMARY);
        for (TrmxSurface surface : new TrmxSurface[] {TrmxSurface.WINDOWS, TrmxSurface.SHEETS}) {
            TrmxGlass.Worn worn = looks.wear(surface == TrmxSurface.WINDOWS
                ? com.termux.app.look.Wearer.TILED_WINDOW : com.termux.app.look.Wearer.SHEET);
            GlassStack.Spec spec = surface == TrmxSurface.WINDOWS
                ? PaneLook.trmxGroundSpec(20f, null, worn.blurDp, worn.grainPercent,
                    worn.opacityPercent, worn.tintAmountPercent)
                : TrmxGlassSpecs.surface(20f, null, worn);
            assertEquals(40, spec.tintStrengthPercent);
            assertEquals(TrmxLookStore.TINT_PRIMARY, TrmxGlassSpecs.hueName(worn));
        }
    }

    @Test
    public void autoTintNamesNoHueAndTheRimIsAlwaysOn() {
        looks.pick(TrmxLooks.FROSTED, true);
        TrmxGlass.Worn worn = looks.wear(com.termux.app.look.Wearer.SHEET);
        assertEquals(TrmxLookStore.TINT_AUTO, TrmxGlassSpecs.hueName(worn));
        assertTrue(TrmxGlassSpecs.surface(20f, null, worn).rim);
    }

    /**
     * A Grain stop set in the look store is the grain every glass is built with, a sheet lifted to
     * its floor's Blur and a window's ground alike; cleared, the grain follows each Blur again.
     */
    @Test
    public void theSetGrainStopIsWhatEveryGlassIsBuiltWith() {
        TrmxGlass.Worn sheet = looks.wear(com.termux.app.look.Wearer.SHEET);
        TrmxGlass.Worn windows = looks.wear(com.termux.app.look.Wearer.TILED_WINDOW);
        int stop = (com.termux.app.look.TrmxBlurStops.stopOf(sheet.blurDp) + 3)
            % com.termux.app.look.TrmxBlurStops.COUNT;
        int set = com.termux.app.look.TrmxBlurStops.grainPercent(
            com.termux.app.look.TrmxBlurStops.blurDpOf(stop));
        assertTrue("the set stop's grain is not the sheet's own",
            set != com.termux.app.look.TrmxBlurStops.grainPercent(sheet.blurDp));

        looks.setGrainStop(stop);
        sheet = looks.wear(com.termux.app.look.Wearer.SHEET);
        windows = looks.wear(com.termux.app.look.Wearer.TILED_WINDOW);
        assertEquals(set, TrmxGlassSpecs.surface(20f, null, sheet).grainPercent);
        assertEquals(set, PaneLook.trmxGroundSpec(20f, null, windows.blurDp,
            windows.grainAt(windows.blurDp), windows.opacityPercent,
            windows.tintAmountPercent).grainPercent);
        assertEquals("a frame drawn at another Blur keeps the set stop", set, sheet.grainAt(0));

        looks.clearGrain();
        sheet = looks.wear(com.termux.app.look.Wearer.SHEET);
        assertEquals(com.termux.app.look.TrmxBlurStops.grainPercent(sheet.blurDp),
            TrmxGlassSpecs.surface(20f, null, sheet).grainPercent);
    }
}
