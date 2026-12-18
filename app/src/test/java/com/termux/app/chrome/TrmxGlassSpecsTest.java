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
    private final ElementGlass global = ElementGlass.of(null, null, -1);

    @Test
    public void theTintColourAndCustomTintReachAWindowAndASheetAlike() {
        looks.setCustomTint(40);
        looks.pick(TrmxLookStore.CUSTOM, true);
        looks.setTint(TrmxLookStore.TINT_PRIMARY);
        for (TrmxSurface surface : new TrmxSurface[] {TrmxSurface.WINDOWS, TrmxSurface.SHEETS}) {
            TrmxGlass.Worn worn = looks.wear(surface == TrmxSurface.WINDOWS
                ? com.termux.app.look.Wearer.TILED_WINDOW : com.termux.app.look.Wearer.SHEET);
            GlassStack.Spec spec = surface == TrmxSurface.WINDOWS
                ? PaneLook.trmxGroundSpec(global, 20f, null, worn.blurDp, worn.opacityPercent,
                    worn.tintAmountPercent)
                : TrmxGlassSpecs.surface(global, 20f, null, worn);
            assertEquals(40, spec.tintStrengthPercent);
            assertEquals(TrmxLookStore.TINT_PRIMARY, TrmxGlassSpecs.hueName(worn));
        }
    }

    @Test
    public void autoTintNamesNoHueAndTheRimIsAlwaysOn() {
        looks.pick(TrmxLooks.FROSTED, true);
        TrmxGlass.Worn worn = looks.wear(com.termux.app.look.Wearer.SHEET);
        assertEquals(TrmxLookStore.TINT_AUTO, TrmxGlassSpecs.hueName(worn));
        assertTrue(TrmxGlassSpecs.surface(global, 20f, null, worn).rim);
    }
}
