package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlGlass;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.app.look.TerlProperty;
import com.termux.app.look.TerlSurface;
import com.termux.app.tiling.desktop.WindowLook;

import org.junit.Test;

/**
 * The specs Terl's glass wears carry the Terl look's tint (hue, amount), Opacity and Blur: a
 * window and a sheet are built by the same tint reads.
 */
public class TerlGlassSpecsTest {

    private final TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
    private final ElementGlass global = ElementGlass.of(null, null, -1);

    @Test
    public void theTintColourAndCustomTintReachAWindowAndASheetAlike() {
        looks.setCustomTint(40);
        looks.pick(TerlLookStore.CUSTOM, true);
        looks.setTint(TerlLookStore.TINT_PRIMARY);
        for (TerlSurface surface : new TerlSurface[] {TerlSurface.WINDOWS, TerlSurface.SHEETS}) {
            TerlGlass.Worn worn = TerlGlass.resolve(surface, looks);
            GlassStack.Spec spec = surface == TerlSurface.WINDOWS
                ? WindowLook.terlGroundSpec(global, 20f, null, worn.blurDp, worn.opacityPercent,
                    worn.tintAmountPercent)
                : TerlGlassSpecs.surface(global, 20f, null, worn);
            assertEquals(40, spec.tintStrengthPercent);
            assertEquals(TerlLookStore.TINT_PRIMARY, TerlGlassSpecs.hueName(worn));
        }
    }

    @Test
    public void autoTintNamesNoHueAndTheRimIsAlwaysOn() {
        looks.pick(TerlLooks.FROSTED, true);
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.SHEETS, looks);
        assertEquals(TerlLookStore.TINT_AUTO, TerlGlassSpecs.hueName(worn));
        assertTrue(TerlGlassSpecs.surface(global, 20f, null, worn).rim);
    }
}
