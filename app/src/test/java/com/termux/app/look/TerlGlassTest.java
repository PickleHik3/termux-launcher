package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.chrome.SheetGlass;

import org.junit.Test;

public class TerlGlassTest {

    private static final String[] SHIPPED = {TerlLooks.CLEAR, TerlLooks.FROSTED, TerlLooks.TINTED,
        TerlLooks.SOLID, TerlLooks.LIQUID};

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());

    @Test
    public void everySurfaceWearsTheLooksNumbersWhereItHoldsNoOwnValue() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            for (TerlSurface surface : TerlSurface.values()) {
                TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
                int opacity = store.global(TerlProperty.OPACITY);
                opacity = TerlGlass.readableOpacityPercent(surface, opacity);
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                assertEquals(id + " " + surface, store.global(TerlProperty.BLUR), worn.blurDp);
                assertEquals(TerlBlurStops.grainPercent(worn.blurDp), worn.grainPercent);
                assertEquals(store.cornerRadiusDp(), worn.cornersDp);
                assertEquals(true, worn.rim);
            }
        }
    }

    @Test
    public void customWearsItsOwnOpacityAndBlur() {
        store.setCustomValue(TerlProperty.OPACITY, 33);
        store.setCustomValue(TerlProperty.BLUR, 20);
        store.pick(TerlLookStore.CUSTOM, true);
        for (TerlSurface surface : TerlSurface.values()) {
            TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
            assertEquals(surface == TerlSurface.SHEETS ? 60 : 33, worn.opacityPercent);
            assertEquals(store.global(TerlProperty.BLUR), worn.blurDp);
        }
    }

    @Test
    public void anOwnValueReachesOnlyTheSurfacesThatMayHoldOne() {
        store.pick(TerlLooks.FROSTED, true);
        for (TerlSurface surface : TerlSurface.values()) {
            store.setOwn(surface, TerlProperty.OPACITY, 80);
            store.setOwn(surface, TerlProperty.BLUR, 0);
        }
        for (TerlSurface surface : TerlSurface.values()) {
            TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
            if (surface.acceptsOwn) {
                assertEquals(surface.toString(), 80, worn.opacityPercent);
                assertEquals(surface.toString(), 0, worn.blurDp);
                assertEquals(0, worn.grainPercent);
            } else {
                assertEquals(surface.toString(), 60, worn.opacityPercent);
                assertEquals(surface.toString(), store.global(TerlProperty.BLUR), worn.blurDp);
            }
        }
    }

    @Test
    public void homeWidgetsIgnoreAnOwnValueAndHaveNoFloor() {
        store.pick(TerlLooks.CLEAR, true);
        assertEquals(10, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
        store.setOwn(TerlSurface.HOME_WIDGETS, TerlProperty.OPACITY, 90);
        assertEquals(10, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
    }

    @Test
    public void barAndKeyboardKeepClearAboveALowFloorSheetsKeepTheirOwn() {
        store.pick(TerlLooks.CLEAR, true);
        int look = store.global(TerlProperty.OPACITY);
        assertEquals(30, TerlGlass.READABLE_OPACITY_FLOOR_PERCENT);
        assertEquals(true, look < TerlGlass.READABLE_OPACITY_FLOOR_PERCENT);
        assertEquals(30, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).opacityPercent);
        assertEquals(30, TerlGlass.resolve(TerlSurface.KEYBOARD, store).opacityPercent);
        assertEquals(60, TerlGlass.resolve(TerlSurface.SHEETS, store).opacityPercent);
        assertEquals(look, TerlGlass.resolve(TerlSurface.WINDOWS, store).opacityPercent);
        assertEquals(look, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
        // Above the floor the Look's own number stands (Frosted is not touched).
        store.setCustomValue(TerlProperty.OPACITY, 45);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(45, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).opacityPercent);
    }

    @Test
    public void sheetsAreFlooredAtTheFloor() {
        int floor = SheetGlass.OPACITY_FLOOR_PERCENT;
        assertEquals(floor, TerlGlass.sheetOpacityPercent(floor - 1));
        assertEquals(floor, TerlGlass.sheetOpacityPercent(floor));
        assertEquals(floor + 1, TerlGlass.sheetOpacityPercent(floor + 1));
        assertEquals(floor, SheetGlass.terlSheetOpacityPercent(floor - 1));
        assertEquals(floor + 1, SheetGlass.terlSheetOpacityPercent(floor + 1));
    }

    @Test
    public void grainIsTheStopsGrain() {
        store.setCustomValue(TerlProperty.OPACITY, 50);
        store.pick(TerlLookStore.CUSTOM, true);
        for (int stop = 0; stop < TerlBlurStops.COUNT; stop++) {
            store.setCustomValue(TerlProperty.BLUR, TerlBlurStops.blurDpOf(stop));
            TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.CONTROL_BAR, store);
            assertEquals(TerlBlurStops.grainPercent(TerlBlurStops.blurDpOf(stop)), worn.grainPercent);
        }
    }

    @Test
    public void tintAutoMixesTheLooksAndNoHue() {
        store.pick(TerlLooks.TINTED, true);
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.SHEETS, store);
        assertNull(worn.tintHue);
        assertEquals(TerlLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        store.pick(TerlLooks.FROSTED, true);
        worn = TerlGlass.resolve(TerlSurface.WINDOWS, store);
        assertNull(worn.tintHue);
        assertEquals(0, worn.tintAmountPercent);
    }

    @Test
    public void aTintColourReachesEverySurface() {
        store.pick(TerlLooks.FROSTED, true);
        store.setTint(TerlLookStore.TINT_SECONDARY);
        for (TerlSurface surface : TerlSurface.values()) {
            TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
            assertEquals(TerlLookStore.TINT_SECONDARY, worn.tintHue);
            assertEquals(TerlLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        }
    }

    @Test
    public void customTintSetsTheAmountWhateverTheColour() {
        store.setCustomTint(37);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(37, TerlGlass.resolve(TerlSurface.WINDOWS, store).tintAmountPercent);
        assertNull(TerlGlass.resolve(TerlSurface.WINDOWS, store).tintHue);
        store.setTint(TerlLookStore.TINT_PRIMARY);
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.SHEETS, store);
        assertEquals(37, worn.tintAmountPercent);
        assertEquals(TerlLookStore.TINT_PRIMARY, worn.tintHue);
    }

    @Test
    public void flooredSheetsKeepTheSheetsFloorAndAFrostInEveryLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            TerlGlass.Worn sheet = TerlGlass.resolve(TerlSurface.SHEETS, store);
            TerlGlass.Worn edit = TerlGlass.resolveFloored(store);
            assertEquals(id, Math.max(60, sheet.opacityPercent), edit.opacityPercent);
            assertEquals(id, Math.max(sheet.blurDp, TerlGlass.FLOOR_BLUR_DP), edit.blurDp);
            assertEquals(id, TerlBlurStops.grainPercent(edit.blurDp), edit.grainPercent);
            assertEquals(id, true, SheetGlass.samplesBackdrop(edit.blurDp, edit.opacityPercent));
        }
    }

    @Test
    public void liquidFlooredSheetsWearTheFloorAndTheFrost() {
        store.pick(TerlLooks.LIQUID, true);
        TerlGlass.Worn edit = TerlGlass.resolveFloored(store);
        assertEquals(60, edit.opacityPercent);
        assertEquals(TerlGlass.FLOOR_BLUR_DP, edit.blurDp);
    }

    @Test
    public void aLookAboveTheFloorIsUnchanged() {
        store.pick(TerlLooks.FROSTED, true);
        TerlGlass.Worn sheet = TerlGlass.resolve(TerlSurface.SHEETS, store);
        TerlGlass.Worn edit = TerlGlass.resolveFloored(store);
        assertEquals(sheet.opacityPercent, edit.opacityPercent);
        assertEquals(sheet.blurDp, edit.blurDp);
    }

    @Test
    public void aFlooredSheetOverTheWallpaperFrameWearsTheLooksFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int worn = TerlGlass.resolveFloored(store).opacityPercent;
            assertEquals(id, worn, TerlGlass.coverOpacityPercent(worn, true));
        }
    }

    @Test
    public void aFlooredSheetWithNoFrameCoversWithItsFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int worn = TerlGlass.resolveFloored(store).opacityPercent;
            int bare = TerlGlass.coverOpacityPercent(worn, false);
            assertEquals(id, Math.max(TerlGlass.BARE_COVER_OPACITY_PERCENT, worn), bare);
            assertEquals(id, true, bare >= 90);
        }
        assertEquals(100, TerlGlass.coverOpacityPercent(100, false));
    }

    @Test
    public void aFlooredSheetNeverWearsLive() {
        assertEquals(false, TerlGlass.flooredWearsLive());
    }
}
