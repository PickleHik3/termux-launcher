package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;

/** The sheets and the widgets wear the Trmx look; with no preferences, the shipped Looks. */
public class SheetLookTest {

    private final TrmxLookStore trmx = new StoredTrmxLookStore(new MemoryLookStore());

    {
        // These pin the floors, which Thicker glass behind text turns on (off by default).
        trmx.setReadableGlass(true);
    }
    private final LookGlassSpec readWidgets = LookGlassSpec.of(true, 7, 31, 9, 22, 18);

    @Test
    public void withNoPreferencesTheSheetsWearTheShippedLook() {
        TrmxLookStore shipped = new StoredTrmxLookStore(new MemoryLookStore());
        com.termux.app.look.TrmxGlass.Worn sheets = SheetLook.sheets((TermuxAppSharedPreferences) null);
        assertEquals(SheetLook.sheets(shipped).opacityPercent, sheets.opacityPercent);
        assertEquals(SheetLook.sheets(shipped).blurDp, sheets.blurDp);
        assertEquals(shipped.cornerRadiusDp(), sheets.cornersDp);
        assertEquals(SheetLook.drawer(shipped).opacityPercent,
            SheetLook.drawer((TermuxAppSharedPreferences) null).opacityPercent);
    }

    @Test
    public void widgetsUnderTrmxWearHomeWidgetsWithNoFloor() {
        trmx.setCustomValue(TrmxProperty.OPACITY, 20);
        trmx.setCustomValue(TrmxProperty.BLUR, 12);
        trmx.pick(TrmxLookStore.CUSTOM, true);
        trmx.setCornerRadiusDp(20);
        LookGlassSpec spec = SheetLook.widgets(trmx, readWidgets);
        assertEquals("no floor", 20, spec.opacityPercent);
        assertEquals(trmx.global(TrmxProperty.BLUR), spec.blurDp);
        assertEquals(20, spec.cornerRadiusDp);
        assertEquals(trmx.tintAmountPercent(), spec.tintPercent);
        assertEquals("the wallpaper fact is the read spec's", readWidgets.wallpaper, spec.wallpaper);
    }

    @Test
    public void autoTintLeavesTheBaseHueAndCustomTintSetsTheAmount() {
        GlassLook base = GlassLook.SCHEME;
        assertNull("Auto names no hue", SheetLook.sheets(trmx).tintHue);

        trmx.setCustomValue(TrmxProperty.OPACITY, 50);
        trmx.pick(TrmxLookStore.CUSTOM, true);
        trmx.setCustomTint(40);
        com.termux.app.look.TrmxGlass.Worn custom = SheetLook.sheets(trmx);
        assertNull(custom.tintHue);
        assertEquals(0.4f, SheetLook.glassLook(custom, base).amount(), 0.001f);
        assertSame(GlassLook.Hue.PRIMARY, SheetLook.glassLook(custom, base).hue);
    }

    @Test
    public void aTintColourReachesTheSheetsAndTheWidgets() {
        trmx.setTint(TrmxLookStore.TINT_TERTIARY);
        com.termux.app.look.TrmxGlass.Worn sheets = SheetLook.sheets(trmx);
        assertEquals(TrmxLookStore.TINT_TERTIARY, sheets.tintHue);
        assertSame(GlassLook.Hue.TERTIARY, SheetLook.glassLook(sheets, GlassLook.SCHEME).hue);
        assertSame(GlassLook.Hue.TERTIARY, SheetLook.widgetLook(trmx, GlassLook.SCHEME).hue);
        trmx.setTint(TrmxLookStore.TINT_AUTO);
        assertSame(GlassLook.SCHEME, SheetLook.widgetLook(trmx, GlassLook.SCHEME));
    }
}
