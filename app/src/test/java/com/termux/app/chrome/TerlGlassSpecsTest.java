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
 * window's stored-frame route and its Live route are built by one builder, so they cannot differ.
 */
public class TerlGlassSpecsTest {

    private final TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
    private final ElementGlass global = ElementGlass.of(null, null, -1);

    @Test
    public void aWindowsStoredAndLiveRoutesCarryTheSameTintOpacityAndBlur() {
        looks.pick(TerlLooks.FROSTED, true);
        looks.setTint(TerlLookStore.TINT_TERTIARY);
        looks.setOwn(TerlSurface.WINDOWS, TerlProperty.OPACITY, 44);
        looks.setOwn(TerlSurface.WINDOWS, TerlProperty.BLUR, 12);
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.WINDOWS, looks);
        // The activity's two Dress callbacks call the builder with the numbers WindowLook hands them.
        GlassStack.Spec stored = WindowLook.terlGroundSpec(global, 20f, null, worn.blurDp,
            worn.opacityPercent, worn.tintAmountPercent);
        GlassStack.Spec live = WindowLook.terlGroundSpec(global, 20f, null, worn.blurDp,
            worn.opacityPercent, worn.tintAmountPercent);
        for (GlassStack.Spec spec : new GlassStack.Spec[] {stored, live}) {
            assertEquals(TerlLookStore.TINT_AMOUNT_PERCENT, spec.tintStrengthPercent);
            assertEquals(44, Math.round(spec.tintAlpha * 100));
            assertEquals(worn.blurDp, spec.blurRadiusDp);
            assertEquals(TerlLookStore.TINT_TERTIARY, TerlGlassSpecs.hueName(worn));
        }
    }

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

    /** G6: a Live sheet and a Live window both refract, so their material draws no rim of its own. */
    @Test
    public void aLiveSheetAndALiveWindowCarryRefraction() {
        looks.pick(TerlLooks.FROSTED, true);
        for (TerlSurface surface : TerlSurface.values()) {
            assertTrue(surface.toString(), TerlGlass.resolve(surface, looks).refract);
        }
        TerlGlass.Worn sheet = TerlGlass.resolve(TerlSurface.SHEETS, looks);
        GlassStack.Spec sheetLive = TerlGlassWear.liveMaterialSpec(
            TerlGlassSpecs.surface(global, 20f, null, sheet), sheet.refract);
        TerlGlass.Worn window = TerlGlass.resolve(TerlSurface.WINDOWS, looks);
        GlassStack.Spec windowLive = TerlGlassWear.liveMaterialSpec(WindowLook.terlGroundSpec(global, 20f,
            null, window.blurDp, window.opacityPercent, window.tintAmountPercent), window.refract);
        assertEquals("the shader draws the sheet's rim", false, sheetLive.rim);
        assertTrue("a window's own rim is already off", !windowLive.rim);
    }
}
