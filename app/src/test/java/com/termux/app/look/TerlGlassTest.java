package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.chrome.SheetGlass;

import org.junit.Test;

public class TerlGlassTest {

    private static final String[] SHIPPED = {TerlLooks.CLEAR, TerlLooks.FROSTED, TerlLooks.TINTED,
        TerlLooks.SOLID, TerlLooks.PRISM};

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());

    @Test
    public void everySurfaceWearsTheLooksNumbersWhereItHoldsNoOwnValue() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            for (TerlSurface surface : TerlSurface.values()) {
                TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
                int opacity = store.global(TerlProperty.OPACITY);
                opacity = TerlGlass.readableOpacityPercent(surface, opacity, store.floorShare());
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                int blur = store.global(TerlProperty.BLUR);
                if (TerlGlass.isRaised(surface)) blur = TerlGlass.raisedBlurDp(blur, opacity);
                assertEquals(id + " " + surface, blur, worn.blurDp);
                assertEquals(TerlBlurStops.grainPercent(store.global(TerlProperty.BLUR)), worn.grainPercent);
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
        assertEquals(8, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
        store.setOwn(TerlSurface.HOME_WIDGETS, TerlProperty.OPACITY, 90);
        assertEquals(8, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
    }

    @Test
    public void aLookThatWearsItsFloorsHoldsBarAndKeyboardToTheReadableFloorAndSheetsToTheirOwn() {
        store.setCustomValue(TerlProperty.OPACITY, 8);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(TerlGlass.FULL_FLOOR, store.floorShare());
        assertEquals(30, TerlGlass.READABLE_OPACITY_FLOOR_PERCENT);
        assertEquals(30, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).opacityPercent);
        assertEquals(30, TerlGlass.resolve(TerlSurface.KEYBOARD, store).opacityPercent);
        assertEquals(60, TerlGlass.resolve(TerlSurface.SHEETS, store).opacityPercent);
        assertEquals(8, TerlGlass.resolve(TerlSurface.WINDOWS, store).opacityPercent);
        assertEquals(8, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).opacityPercent);
        // Above the floor the Look's own number stands.
        store.setCustomValue(TerlProperty.OPACITY, 45);
        assertEquals(45, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).opacityPercent);
    }

    /** 2026-12-11: Prism showed only on the Home widgets; the floors had lifted every other surface. */
    @Test
    public void clearAndPrismOwnTheirFloorSoEverySurfaceWearsTheirTransparency() {
        for (String id : new String[] {TerlLooks.CLEAR, TerlLooks.PRISM}) {
            store.pick(id, true);
            assertEquals(id, 0, store.floorShare());
            int opacity = store.global(TerlProperty.OPACITY);
            int blur = store.global(TerlProperty.BLUR);
            for (TerlSurface surface : TerlSurface.values()) {
                TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                // The raised ones blur what is beneath them; opacity is the Look's on every one.
                assertEquals(id + " " + surface, TerlGlass.isRaised(surface)
                    ? TerlGlass.RAISED_BLUR_DP : blur, worn.blurDp);
            }
            TerlGlass.Worn drawer = TerlGlass.resolveFloored(store);
            assertEquals(id + " drawer", opacity, drawer.opacityPercent);
            assertEquals(id + " drawer", TerlGlass.RAISED_BLUR_DP, drawer.blurDp);
        }
    }

    @Test
    public void frostedTintedAndSolidWearTheFloorsWhole() {
        for (String id : new String[] {TerlLooks.FROSTED, TerlLooks.TINTED, TerlLooks.SOLID}) {
            store.pick(id, true);
            assertEquals(id, TerlGlass.FULL_FLOOR, store.floorShare());
        }
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(TerlGlass.FULL_FLOOR, store.floorShare());
    }

    @Test
    public void aFloorLiftsTheShareOfTheWayItIsGiven() {
        assertEquals(30, TerlGlass.lift(10, 30, 100));
        assertEquals(20, TerlGlass.lift(10, 30, 50));
        assertEquals(10, TerlGlass.lift(10, 30, 0));
        assertEquals(45, TerlGlass.lift(45, 30, 100));
        assertEquals(30, TerlGlass.lift(10, 30, 250));
        assertEquals(10, TerlGlass.lift(10, 30, -5));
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
    public void editSurfacesKeepTheSheetsFloorAndAFrostInEveryLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int opacity = store.global(TerlProperty.OPACITY);
            int blur = store.global(TerlProperty.BLUR);
            TerlGlass.Worn edit = TerlGlass.resolveEditFloored(store);
            assertEquals(id, Math.max(60, opacity), edit.opacityPercent);
            assertEquals(id, edit.opacityPercent >= 100 ? blur
                : Math.max(blur, TerlGlass.FLOOR_BLUR_DP), edit.blurDp);
            assertEquals(id, TerlBlurStops.grainPercent(edit.blurDp), edit.grainPercent);
            // A frost to stand on in every Look that lets anything through; opaque Solid is a plain card.
            assertEquals(id, opacity < 100, SheetGlass.samplesBackdrop(edit.blurDp, edit.opacityPercent));
        }
    }

    @Test
    public void theDrawerWearsTheFloorAndTheFrostWhereTheLookWearsItsFloors() {
        for (String id : new String[] {TerlLooks.FROSTED, TerlLooks.TINTED, TerlLooks.SOLID}) {
            store.pick(id, true);
            TerlGlass.Worn sheet = TerlGlass.resolve(TerlSurface.SHEETS, store);
            TerlGlass.Worn drawer = TerlGlass.resolveFloored(store);
            assertEquals(id, Math.max(60, sheet.opacityPercent), drawer.opacityPercent);
            assertEquals(id, drawer.opacityPercent >= 100 ? sheet.blurDp
                : Math.max(sheet.blurDp, TerlGlass.FLOOR_BLUR_DP), drawer.blurDp);
        }
    }

    @Test
    public void prismsEditSurfacesWearTheFloorAndTheFrostItsDrawerDoesNot() {
        store.pick(TerlLooks.PRISM, true);
        TerlGlass.Worn edit = TerlGlass.resolveEditFloored(store);
        assertEquals(60, edit.opacityPercent);
        assertEquals(TerlGlass.FLOOR_BLUR_DP, edit.blurDp);
        TerlGlass.Worn drawer = TerlGlass.resolveFloored(store);
        assertEquals(TerlLooks.PRISM_OPACITY, drawer.opacityPercent);
        assertEquals(TerlGlass.RAISED_BLUR_DP, drawer.blurDp);
    }

    // ---- raised surfaces: nothing beneath reads into what stands over it (2026-12-11) --------

    @Test
    public void theRaisedBlurIsTheTintStop() {
        assertEquals(12, TerlGlass.RAISED_BLUR_DP);
        assertEquals(TerlGlass.RAISED_BLUR_DP, TerlBlurStops.snap(TerlGlass.RAISED_BLUR_DP));
    }

    /** The palette grew in Prism's bar glass, 4% and no blur, over the Home widgets' text. */
    @Test
    public void everyRaisedSurfaceBlursWhatIsBeneathItInEveryShippedLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int lookBlur = store.global(TerlProperty.BLUR);
            for (TerlSurface surface : new TerlSurface[] {TerlSurface.CONTROL_BAR, TerlSurface.KEYBOARD,
                    TerlSurface.SHEETS}) {
                TerlGlass.Worn worn = TerlGlass.resolve(surface, store);
                // An opaque Look (Solid) hides what is beneath without a picture: it keeps its Blur.
                boolean opaque = worn.opacityPercent >= 100;
                assertEquals(id + " " + surface,
                    opaque ? lookBlur : Math.max(lookBlur, TerlGlass.RAISED_BLUR_DP), worn.blurDp);
                assertEquals(id + " " + surface + " samples what is beneath", !opaque,
                    SheetGlass.samplesBackdrop(worn.blurDp, worn.opacityPercent));
            }
            TerlGlass.Worn drawer = TerlGlass.resolveFloored(store);
            assertEquals(id + " drawer", drawer.opacityPercent < 100,
                drawer.blurDp >= TerlGlass.RAISED_BLUR_DP);
            TerlGlass.Worn floating = TerlGlass.resolveFloat(store);
            assertEquals(id + " Float", floating.opacityPercent >= 100 ? lookBlur
                : Math.max(lookBlur, TerlGlass.RAISED_BLUR_DP), floating.blurDp);
            assertEquals(id + " Float", TerlGlass.resolve(TerlSurface.WINDOWS, store).opacityPercent,
                floating.opacityPercent);
        }
    }

    @Test
    public void theContentLayerWearsTheLookAsItIs() {
        store.pick(TerlLooks.PRISM, true);
        int prismBlur = com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(com.termux.shared.termux.settings.preferences.FrostStops.PRISM);
        assertEquals(prismBlur, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).blurDp);
        assertEquals(prismBlur, TerlGlass.resolve(TerlSurface.WINDOWS, store).blurDp);
        assertEquals(prismBlur, TerlGlass.global(store).blurDp);
        store.pick(TerlLooks.CLEAR, true);
        assertEquals(7, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, store).blurDp);
        assertEquals(7, TerlGlass.resolve(TerlSurface.WINDOWS, store).blurDp);
    }

    @Test
    public void aRaisedBlurKeepsTheLooksGrain() {
        store.pick(TerlLooks.PRISM, true);
        int prismGrain = TerlBlurStops.grainPercent(com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(com.termux.shared.termux.settings.preferences.FrostStops.PRISM));
        assertEquals(prismGrain, TerlGlass.resolve(TerlSurface.SHEETS, store).grainPercent);
        assertEquals(prismGrain, TerlGlass.resolveFloat(store).grainPercent);
        assertEquals(prismGrain, TerlGlass.resolveFloored(store).grainPercent);
        store.pick(TerlLooks.CLEAR, true);
        assertEquals(TerlBlurStops.grainPercent(7), TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).grainPercent);
    }

    @Test
    public void anOwnBlurIsWornAsSetEvenOnARaisedSurface() {
        store.pick(TerlLooks.FROSTED, true);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR, 0);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 0);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.BLUR, 0);
        assertEquals(0, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).blurDp);
        assertEquals(0, TerlGlass.resolve(TerlSurface.KEYBOARD, store).blurDp);
        assertEquals(0, TerlGlass.resolveFloat(store).blurDp);
    }

    @Test
    public void anOpaqueRaisedSurfaceNeedsNoPicture() {
        store.setCustomValue(TerlProperty.OPACITY, 100);
        store.setCustomValue(TerlProperty.BLUR, 0);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(0, TerlGlass.resolve(TerlSurface.SHEETS, store).blurDp);
        assertEquals(0, TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).blurDp);
        assertEquals(0, TerlGlass.resolveFloat(store).blurDp);
        assertEquals(0, TerlGlass.raisedBlurDp(0, 100));
        assertEquals(TerlGlass.RAISED_BLUR_DP, TerlGlass.raisedBlurDp(0, 99));
        assertEquals(25, TerlGlass.raisedBlurDp(25, 10));
    }

    /** On the emulator (Live off, a system wallpaper Android would not hand over) the palette was a bare 60% tint. */
    @Test
    public void aRaisedSurfaceWithNoPictureCoversWithItsFill() {
        for (TerlSurface surface : TerlSurface.values()) {
            assertEquals(surface.toString(), TerlGlass.isRaised(surface), TerlGlass.coversWithoutPicture(surface));
        }
        store.pick(TerlLooks.PRISM, true);
        int bar = TerlGlass.resolve(TerlSurface.CONTROL_BAR, store).opacityPercent;
        assertEquals(TerlGlass.BARE_COVER_OPACITY_PERCENT, TerlGlass.coverOpacityPercent(bar, false));
        assertEquals(bar, TerlGlass.coverOpacityPercent(bar, true));
    }

    /** The review of 2026-12-11: the cover decision, pulled out of the activity, by case. */
    @Test
    public void aGlassCoversWithoutLiveOnlyWhereNoStillCanBeMade() {
        // A raised glass whose frame only bakes keeps its fill: nothing turns solid and clears.
        assertEquals(false, TerlGlass.coversWithoutLive(TerlSurface.CONTROL_BAR, false, true));
        assertEquals(4, TerlGlass.fillWithoutLivePercent(false, false, 12, 4));
        // Android refused the wallpaper, or there is none to sample: it covers.
        assertEquals(true, TerlGlass.coversWithoutLive(TerlSurface.SHEETS, false, false));
        assertEquals(TerlGlass.BARE_COVER_OPACITY_PERCENT, TerlGlass.fillWithoutLivePercent(true, false, 12, 4));
        // Over the scene's frame it stands on that picture at its own fill.
        assertEquals(4, TerlGlass.fillWithoutLivePercent(true, true, 12, 4));
        // A glass that samples nothing on purpose keeps its fill: an own Blur of 0, or opaque.
        assertEquals(30, TerlGlass.fillWithoutLivePercent(true, false, 0, 30));
        assertEquals(100, TerlGlass.fillWithoutLivePercent(true, false, 12, 100));
        // The content layer never covers; a floored sheet always may.
        assertEquals(false, TerlGlass.coversWithoutLive(TerlSurface.HOME_WIDGETS, false, false));
        assertEquals(false, TerlGlass.coversWithoutLive(TerlSurface.WINDOWS, false, false));
        assertEquals(true, TerlGlass.coversWithoutLive(TerlSurface.SHEETS, true, true));
    }

    /** The A-Z pull tab and its letters' sheet stand over text: their floor is the element fill. */
    @Test
    public void theAzTabsFloorIsTheElementFill() {
        assertEquals(TerlGlass.ELEMENT_FILL_PERCENT,
            Math.round(com.termux.app.launcher.az.AzTabPolicy.MIN_GLASS_OPACITY * 100f));
    }

    /** An opaque Look (Solid) holds no frost under its sheets: nothing would show it. */
    @Test
    public void anOpaqueDrawerTakesNoFrost() {
        store.pick(TerlLooks.SOLID, true);
        TerlGlass.Worn drawer = TerlGlass.resolveFloored(store);
        assertEquals(100, drawer.opacityPercent);
        assertEquals(0, drawer.blurDp);
        TerlGlass.Worn edit = TerlGlass.resolveEditFloored(store);
        assertEquals(0, edit.blurDp);
    }

    @Test
    public void aFlatElementOverTextIsAFill() {
        assertEquals(85f, TerlGlass.elementFillPercent(4f), 0f);
        assertEquals(85f, TerlGlass.elementFillPercent(60f), 0f);
        assertEquals(92f, TerlGlass.elementFillPercent(92f), 0f);
    }

    /** Prism is clear glass with a little Opacity and the least Blur (the developer, 2026-12-11). */
    @Test
    public void prismIsTenPercentAndTheFirstFrostStop() {
        assertEquals(10, TerlLooks.PRISM_OPACITY);
        assertEquals(5, com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(
            com.termux.shared.termux.settings.preferences.FrostStops.PRISM));
        assertEquals(0, TerlLooks.PRISM_FLOOR_SHARE);
    }

    @Test
    public void globalIsTheLooksOwnGlassWithNoFloor() {
        store.pick(TerlLooks.PRISM, true);
        TerlGlass.Worn global = TerlGlass.global(store);
        assertEquals(TerlLooks.PRISM_OPACITY, global.opacityPercent);
        assertEquals(com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(com.termux.shared.termux.settings.preferences.FrostStops.PRISM), global.blurDp);
        store.setCustomValue(TerlProperty.OPACITY, 12);
        store.pick(TerlLookStore.CUSTOM, true);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY, 90);
        assertEquals(12, TerlGlass.global(store).opacityPercent);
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
