package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

/** Trmx on or off for the sheets and the widgets: the Trmx look, or the v1 answer as it was. */
public class SheetLookTest {

    private final TrmxLookStore trmx = new StoredTrmxLookStore(new MemoryLookStore());

    {
        // These pin the floors, which Thicker glass behind text turns on (off by default).
        trmx.setReadableGlass(true);
    }
    private final ElementGlass v1 = SheetGlass.of(new LookGrid(new LookGrid.MemoryStore()));
    private final LookGlassSpec v1Widgets = LookGlassSpec.of(true, 7, 31, 9, 22, 18);

    @Test
    public void trmxOffKeepsTheV1Answers() {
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
    public void sheetsUnderTrmxWearTheLooksNumbersAtTheFloor() {
        trmx.setCustomValue(TrmxProperty.OPACITY, 20);
        trmx.setCustomValue(TrmxProperty.BLUR, 20);
        trmx.pick(TrmxLookStore.CUSTOM, true);
        trmx.setCornerRadiusDp(33);
        SheetLook.Look sheets = SheetLook.sheets(trmx, v1);
        assertEquals("floored", SheetGlass.OPACITY_FLOOR_PERCENT, sheets.opacityPercent);
        assertEquals(trmx.global(TrmxProperty.BLUR), sheets.blurDp);
        assertEquals(33, sheets.cornersDp(20));
        assertEquals(trmx.tintAmountPercent(), sheets.tintPercent);

        trmx.setCustomValue(TrmxProperty.OPACITY, 85);
        assertEquals(85, SheetLook.sheets(trmx, v1).opacityPercent);
    }

    @Test
    public void theDrawerUnderTrmxWearsTheFloorAndTheFrostInEveryLookThatWearsItsFloors() {
        for (String id : new String[] {TrmxLooks.FROSTED, TrmxLooks.TINTED, TrmxLooks.SOLID}) {
            trmx.pick(id, true);
            SheetLook.Look sheets = SheetLook.sheets(trmx, v1);
            SheetLook.Look drawer = SheetLook.drawer(trmx, v1);
            assertEquals(id, Math.max(SheetGlass.OPACITY_FLOOR_PERCENT, sheets.opacityPercent),
                drawer.opacityPercent);
            // An opaque drawer (Solid) takes no frost: nothing would show it.
            assertEquals(id, drawer.opacityPercent >= 100 ? sheets.blurDp
                : Math.max(sheets.blurDp, com.termux.app.look.TrmxGlass.FLOOR_BLUR_DP), drawer.blurDp);
            assertEquals(id, sheets.cornersDp, drawer.cornersDp);
            assertEquals(id, sheets.tintPercent, drawer.tintPercent);
        }
    }

    @Test
    public void theDrawerUnderClearAndPrismWearsTheirTransparency() {
        for (String id : new String[] {TrmxLooks.CLEAR, TrmxLooks.PRISM}) {
            trmx.pick(id, true);
            SheetLook.Look drawer = SheetLook.drawer(trmx, v1);
            assertEquals(id, trmx.global(TrmxProperty.OPACITY), drawer.opacityPercent);
            // Their tint, at a raised surface's Blur: Home's widgets never read through its labels.
            assertEquals(id, com.termux.app.look.TrmxGlass.RAISED_BLUR_DP, drawer.blurDp);
            assertEquals(id, com.termux.app.look.TrmxGlass.RAISED_BLUR_DP, SheetLook.sheets(trmx, v1).blurDp);
            assertEquals(id, trmx.global(TrmxProperty.OPACITY), SheetLook.sheets(trmx, v1).opacityPercent);
        }
    }

    @Test
    public void theDrawerWithTrmxOffKeepsTheSheetsAnswers() {
        SheetLook.Look drawer = SheetLook.drawer(null, v1);
        assertEquals(v1.opacityPercent, drawer.opacityPercent);
        assertEquals(v1.blurDp, drawer.blurDp);
        assertNull(drawer.cornersDp);
    }

    @Test
    public void shippedLooksMoveTheSheets() {
        trmx.pick(TrmxLooks.SOLID, true);
        assertEquals(trmx.global(TrmxProperty.OPACITY), SheetLook.sheets(trmx, v1).opacityPercent);
        trmx.pick(TrmxLooks.TINTED, true);
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetLook.sheets(trmx, v1).opacityPercent);
        // Clear owns its floor: the sheets wear its own Opacity.
        trmx.pick(TrmxLooks.CLEAR, true);
        assertEquals(trmx.global(TrmxProperty.OPACITY), SheetLook.sheets(trmx, v1).opacityPercent);
    }

    @Test
    public void widgetsUnderTrmxWearHomeWidgetsWithNoFloor() {
        trmx.setCustomValue(TrmxProperty.OPACITY, 20);
        trmx.setCustomValue(TrmxProperty.BLUR, 12);
        trmx.pick(TrmxLookStore.CUSTOM, true);
        trmx.setCornerRadiusDp(40);
        LookGlassSpec spec = SheetLook.widgets(trmx, v1Widgets);
        assertEquals("no floor", 20, spec.opacityPercent);
        assertEquals(trmx.global(TrmxProperty.BLUR), spec.blurDp);
        assertEquals(40, spec.cornerRadiusDp);
        assertEquals(trmx.tintAmountPercent(), spec.tintPercent);
        assertEquals("the wallpaper fact is v1's", v1Widgets.wallpaper, spec.wallpaper);
    }

    @Test
    public void autoTintLeavesTheBaseHueAndCustomTintSetsTheAmount() {
        GlassLook base = GlassLook.SCHEME;
        assertNull("Auto names no hue", SheetLook.sheets(trmx, v1).tintHue);
        assertSame("Trmx off keeps the base look", base,
            SheetLook.sheets(null, v1).glassLook(base));

        trmx.setCustomValue(TrmxProperty.OPACITY, 50);
        trmx.pick(TrmxLookStore.CUSTOM, true);
        trmx.setCustomTint(40);
        SheetLook.Look custom = SheetLook.sheets(trmx, v1);
        assertNull(custom.tintHue);
        assertEquals(0.4f, custom.glassLook(base).amount(), 0.001f);
        assertSame(GlassLook.Hue.PRIMARY, custom.glassLook(base).hue);
    }

    @Test
    public void aTintColourReachesTheSheetsAndTheWidgets() {
        trmx.setTint(TrmxLookStore.TINT_TERTIARY);
        SheetLook.Look sheets = SheetLook.sheets(trmx, v1);
        assertEquals(TrmxLookStore.TINT_TERTIARY, sheets.tintHue);
        assertSame(GlassLook.Hue.TERTIARY, sheets.glassLook(GlassLook.SCHEME).hue);
        assertSame(GlassLook.Hue.TERTIARY, SheetLook.widgetLook(trmx, GlassLook.SCHEME).hue);
        assertSame(GlassLook.SCHEME, SheetLook.widgetLook(null, GlassLook.SCHEME));
        trmx.setTint(TrmxLookStore.TINT_AUTO);
        assertSame(GlassLook.SCHEME, SheetLook.widgetLook(trmx, GlassLook.SCHEME));
    }
}
