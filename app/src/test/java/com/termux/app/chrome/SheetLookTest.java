package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.app.look.TerlProperty;
import com.termux.app.look.TerlSurface;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

/** Terl on or off for the sheets and the widgets: the Terl look, or the v1 answer as it was. */
public class SheetLookTest {

    private final TerlLookStore terl = new StoredTerlLookStore(new MemoryLookStore());
    private final ElementGlass v1 = SheetGlass.of(new LookGrid(new LookGrid.MemoryStore()));
    private final LookGlassSpec v1Widgets = LookGlassSpec.of(true, 7, 31, 9, 22, 18);

    @Test
    public void terlOffKeepsTheV1Answers() {
        SheetLook.Look sheets = SheetLook.sheets(null, v1);
        assertEquals(v1.opacityPercent, sheets.opacityPercent);
        assertEquals(v1.blurDp, sheets.blurDp);
        assertEquals(v1.grainPercent, sheets.grainPercent);
        assertEquals(v1.tintPercent, sheets.tintPercent);
        assertNull(sheets.cornersDp);
        assertEquals("the surface's own corners stand", 20, sheets.cornersDp(20));
        assertSame(v1Widgets, SheetLook.widgets(null, v1Widgets));
    }

    @Test
    public void sheetsWithNeitherStoreDoNotThrowAndWearTheFloor() {
        SheetLook.Look sheets = SheetLook.sheets(null, null);
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, sheets.opacityPercent);
        assertNull(sheets.cornersDp);
    }

    @Test
    public void sheetsUnderTerlWearTheLooksNumbersAtTheFloor() {
        terl.setCustomValue(TerlProperty.OPACITY, 20);
        terl.setCustomValue(TerlProperty.BLUR, 20);
        terl.pick(TerlLookStore.CUSTOM, true);
        terl.setCornerRadiusDp(33);
        SheetLook.Look sheets = SheetLook.sheets(terl, v1);
        assertEquals("floored", SheetGlass.OPACITY_FLOOR_PERCENT, sheets.opacityPercent);
        assertEquals(terl.global(TerlProperty.BLUR), sheets.blurDp);
        assertEquals(33, sheets.cornersDp(20));
        assertEquals(terl.tintAmountPercent(), sheets.tintPercent);

        terl.setCustomValue(TerlProperty.OPACITY, 85);
        assertEquals(85, SheetLook.sheets(terl, v1).opacityPercent);
    }

    @Test
    public void theDrawerUnderTerlWearsTheFloorAndTheFrostInEveryLookThatWearsItsFloors() {
        for (String id : new String[] {TerlLooks.FROSTED, TerlLooks.TINTED, TerlLooks.SOLID}) {
            terl.pick(id, true);
            SheetLook.Look sheets = SheetLook.sheets(terl, v1);
            SheetLook.Look drawer = SheetLook.drawer(terl, v1);
            assertEquals(id, Math.max(SheetGlass.OPACITY_FLOOR_PERCENT, sheets.opacityPercent),
                drawer.opacityPercent);
            // An opaque drawer (Solid) takes no frost: nothing would show it.
            assertEquals(id, drawer.opacityPercent >= 100 ? sheets.blurDp
                : Math.max(sheets.blurDp, com.termux.app.look.TerlGlass.FLOOR_BLUR_DP), drawer.blurDp);
            assertEquals(id, sheets.cornersDp, drawer.cornersDp);
            assertEquals(id, sheets.tintPercent, drawer.tintPercent);
        }
    }

    @Test
    public void theDrawerUnderClearAndPrismWearsTheirTransparency() {
        for (String id : new String[] {TerlLooks.CLEAR, TerlLooks.PRISM}) {
            terl.pick(id, true);
            SheetLook.Look drawer = SheetLook.drawer(terl, v1);
            assertEquals(id, terl.global(TerlProperty.OPACITY), drawer.opacityPercent);
            // Their tint, at a raised surface's Blur: Home's widgets never read through its labels.
            assertEquals(id, com.termux.app.look.TerlGlass.RAISED_BLUR_DP, drawer.blurDp);
            assertEquals(id, com.termux.app.look.TerlGlass.RAISED_BLUR_DP, SheetLook.sheets(terl, v1).blurDp);
            assertEquals(id, terl.global(TerlProperty.OPACITY), SheetLook.sheets(terl, v1).opacityPercent);
        }
    }

    @Test
    public void theDrawerWithTerlOffKeepsTheSheetsAnswers() {
        SheetLook.Look drawer = SheetLook.drawer(null, v1);
        assertEquals(v1.opacityPercent, drawer.opacityPercent);
        assertEquals(v1.blurDp, drawer.blurDp);
        assertNull(drawer.cornersDp);
    }

    @Test
    public void shippedLooksMoveTheSheets() {
        terl.pick(TerlLooks.SOLID, true);
        assertEquals(terl.global(TerlProperty.OPACITY), SheetLook.sheets(terl, v1).opacityPercent);
        terl.pick(TerlLooks.TINTED, true);
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetLook.sheets(terl, v1).opacityPercent);
        // Clear owns its floor: the sheets wear its own Opacity.
        terl.pick(TerlLooks.CLEAR, true);
        assertEquals(terl.global(TerlProperty.OPACITY), SheetLook.sheets(terl, v1).opacityPercent);
    }

    @Test
    public void widgetsUnderTerlWearHomeWidgetsWithNoFloor() {
        terl.setCustomValue(TerlProperty.OPACITY, 20);
        terl.setCustomValue(TerlProperty.BLUR, 12);
        terl.pick(TerlLookStore.CUSTOM, true);
        terl.setCornerRadiusDp(40);
        LookGlassSpec spec = SheetLook.widgets(terl, v1Widgets);
        assertEquals("no floor", 20, spec.opacityPercent);
        assertEquals(terl.global(TerlProperty.BLUR), spec.blurDp);
        assertEquals(40, spec.cornerRadiusDp);
        assertEquals(terl.tintAmountPercent(), spec.tintPercent);
        assertEquals("the wallpaper fact is v1's", v1Widgets.wallpaper, spec.wallpaper);
    }

    @Test
    public void autoTintLeavesTheBaseHueAndCustomTintSetsTheAmount() {
        GlassLook base = GlassLook.SCHEME;
        assertNull("Auto names no hue", SheetLook.sheets(terl, v1).tintHue);
        assertSame("Terl off keeps the base look", base,
            SheetLook.sheets(null, v1).glassLook(base));

        terl.setCustomValue(TerlProperty.OPACITY, 50);
        terl.pick(TerlLookStore.CUSTOM, true);
        terl.setCustomTint(40);
        SheetLook.Look custom = SheetLook.sheets(terl, v1);
        assertNull(custom.tintHue);
        assertEquals(0.4f, custom.glassLook(base).amount(), 0.001f);
        assertSame(GlassLook.Hue.PRIMARY, custom.glassLook(base).hue);
    }

    @Test
    public void aTintColourReachesTheSheetsAndTheWidgets() {
        terl.setTint(TerlLookStore.TINT_TERTIARY);
        SheetLook.Look sheets = SheetLook.sheets(terl, v1);
        assertEquals(TerlLookStore.TINT_TERTIARY, sheets.tintHue);
        assertSame(GlassLook.Hue.TERTIARY, sheets.glassLook(GlassLook.SCHEME).hue);
        assertSame(GlassLook.Hue.TERTIARY, SheetLook.widgetLook(terl, GlassLook.SCHEME).hue);
        assertSame(GlassLook.SCHEME, SheetLook.widgetLook(null, GlassLook.SCHEME));
        terl.setTint(TerlLookStore.TINT_AUTO);
        assertSame(GlassLook.SCHEME, SheetLook.widgetLook(terl, GlassLook.SCHEME));
    }
}
