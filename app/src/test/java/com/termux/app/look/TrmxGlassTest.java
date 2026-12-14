package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.chrome.SheetGlass;

import org.junit.Test;

public class TrmxGlassTest {

    private static final String[] SHIPPED = {TrmxLooks.CLEAR, TrmxLooks.FROSTED, TrmxLooks.TINTED,
        TrmxLooks.SOLID, TrmxLooks.PRISM};

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());

    {
        // Most of this file pins the floors and the raised Blur, which the switch turns on.
        store.setReadableGlass(true);
    }

    /** Off by default (developer, 2026-12-12): a shipped Look wears its own numbers on every surface. */
    @Test
    public void withTheSwitchOffEveryShippedLookIsTheSameOnEverySurface() {
        TrmxLookStore plain = new StoredTrmxLookStore(new MemoryLookStore());
        assertEquals(false, plain.readableGlass());
        for (String id : SHIPPED) {
            plain.pick(id, true);
            assertEquals(id, 0, plain.floorShare());
            int opacity = plain.global(TrmxProperty.OPACITY);
            int blur = plain.global(TrmxProperty.BLUR);
            for (TrmxSurface surface : TrmxSurface.values()) {
                TrmxGlass.Worn worn = TrmxGlass.resolve(surface, plain);
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                assertEquals(id + " " + surface, blur, worn.blurDp);
                assertEquals(id + " " + surface, plain.tintAmountPercent(), worn.tintAmountPercent);
            }
            assertEquals(id + " float", blur, TrmxGlass.resolveFloat(plain).blurDp);
            assertEquals(id + " drawer", opacity, TrmxGlass.resolveFloored(plain).opacityPercent);
            assertEquals(id + " drawer", blur, TrmxGlass.resolveFloored(plain).blurDp);
        }
    }

    @Test
    public void theSwitchLiftsTheBarAndSheetsAndAPickKeepsIt() {
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        looks.pick(TrmxLooks.TINTED, true);
        assertEquals(46, TrmxGlass.resolve(TrmxSurface.SHEETS, looks).opacityPercent);
        looks.setReadableGlass(true);
        assertEquals(TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT,
            TrmxGlass.resolve(TrmxSurface.SHEETS, looks).opacityPercent);
        looks.pick(TrmxLooks.CLEAR, true);
        assertEquals("a pick leaves the switch alone", true, looks.readableGlass());
        assertEquals(TrmxGlass.RAISED_BLUR_DP, TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, looks).blurDp);
    }

    /** Edit mode's own bar and cards read over anything, whatever the switch says. */
    @Test
    public void theEditorsOwnGlassStaysFlooredWithTheSwitchOff() {
        TrmxLookStore plain = new StoredTrmxLookStore(new MemoryLookStore());
        plain.pick(TrmxLooks.CLEAR, true);
        assertEquals(TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT,
            TrmxGlass.resolveEditFloored(plain).opacityPercent);
    }

    @Test
    public void everySurfaceWearsTheLooksNumbersWhereItHoldsNoOwnValue() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            for (TrmxSurface surface : TrmxSurface.values()) {
                TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
                int opacity = store.global(TrmxProperty.OPACITY);
                opacity = TrmxGlass.readableOpacityPercent(surface, opacity, store.floorShare());
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                int blur = store.global(TrmxProperty.BLUR);
                if (TrmxGlass.isRaised(surface)) blur = TrmxGlass.raisedBlurDp(blur, opacity);
                assertEquals(id + " " + surface, blur, worn.blurDp);
                assertEquals(TrmxBlurStops.grainPercent(store.global(TrmxProperty.BLUR)), worn.grainPercent);
                assertEquals(store.cornerRadiusDp(), worn.cornersDp);
                assertEquals(true, worn.rim);
            }
        }
    }

    @Test
    public void customWearsItsOwnOpacityAndBlur() {
        store.setCustomValue(TrmxProperty.OPACITY, 33);
        store.setCustomValue(TrmxProperty.BLUR, 20);
        store.pick(TrmxLookStore.CUSTOM, true);
        for (TrmxSurface surface : TrmxSurface.values()) {
            TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
            assertEquals(surface == TrmxSurface.SHEETS ? 60 : 33, worn.opacityPercent);
            assertEquals(store.global(TrmxProperty.BLUR), worn.blurDp);
        }
    }

    @Test
    public void anOwnValueReachesOnlyTheSurfacesThatMayHoldOne() {
        store.pick(TrmxLooks.FROSTED, true);
        for (TrmxSurface surface : TrmxSurface.values()) {
            store.setOwn(surface, TrmxProperty.OPACITY, 80);
            store.setOwn(surface, TrmxProperty.BLUR, 0);
        }
        for (TrmxSurface surface : TrmxSurface.values()) {
            TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
            if (surface.acceptsOwn) {
                assertEquals(surface.toString(), 80, worn.opacityPercent);
                assertEquals(surface.toString(), 0, worn.blurDp);
                assertEquals(0, worn.grainPercent);
            } else {
                assertEquals(surface.toString(), 60, worn.opacityPercent);
                assertEquals(surface.toString(), store.global(TrmxProperty.BLUR), worn.blurDp);
            }
        }
    }

    @Test
    public void homeWidgetsIgnoreAnOwnValueAndHaveNoFloor() {
        store.pick(TrmxLooks.CLEAR, true);
        assertEquals(8, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, store).opacityPercent);
        store.setOwn(TrmxSurface.HOME_WIDGETS, TrmxProperty.OPACITY, 90);
        assertEquals(8, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, store).opacityPercent);
    }

    @Test
    public void aLookThatWearsItsFloorsHoldsBarAndKeyboardToTheReadableFloorAndSheetsToTheirOwn() {
        store.setCustomValue(TrmxProperty.OPACITY, 8);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(TrmxGlass.FULL_FLOOR, store.floorShare());
        assertEquals(30, TrmxGlass.READABLE_OPACITY_FLOOR_PERCENT);
        assertEquals(30, TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).opacityPercent);
        assertEquals(30, TrmxGlass.resolve(TrmxSurface.KEYBOARD, store).opacityPercent);
        assertEquals(60, TrmxGlass.resolve(TrmxSurface.SHEETS, store).opacityPercent);
        assertEquals(8, TrmxGlass.resolve(TrmxSurface.WINDOWS, store).opacityPercent);
        assertEquals(8, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, store).opacityPercent);
        // Above the floor the Look's own number stands.
        store.setCustomValue(TrmxProperty.OPACITY, 45);
        assertEquals(45, TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).opacityPercent);
    }

    /** 2026-12-11: Prism showed only on the Home widgets; the floors had lifted every other surface. */
    @Test
    public void clearAndPrismOwnTheirFloorSoEverySurfaceWearsTheirTransparency() {
        for (String id : new String[] {TrmxLooks.CLEAR, TrmxLooks.PRISM}) {
            store.pick(id, true);
            assertEquals(id, 0, store.floorShare());
            int opacity = store.global(TrmxProperty.OPACITY);
            int blur = store.global(TrmxProperty.BLUR);
            for (TrmxSurface surface : TrmxSurface.values()) {
                TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                // The raised ones blur what is beneath them; opacity is the Look's on every one.
                assertEquals(id + " " + surface, TrmxGlass.isRaised(surface)
                    ? TrmxGlass.RAISED_BLUR_DP : blur, worn.blurDp);
            }
            TrmxGlass.Worn drawer = TrmxGlass.resolveFloored(store);
            assertEquals(id + " drawer", opacity, drawer.opacityPercent);
            assertEquals(id + " drawer", TrmxGlass.RAISED_BLUR_DP, drawer.blurDp);
        }
    }

    @Test
    public void frostedTintedAndSolidWearTheFloorsWhole() {
        for (String id : new String[] {TrmxLooks.FROSTED, TrmxLooks.TINTED, TrmxLooks.SOLID}) {
            store.pick(id, true);
            assertEquals(id, TrmxGlass.FULL_FLOOR, store.floorShare());
        }
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(TrmxGlass.FULL_FLOOR, store.floorShare());
    }

    @Test
    public void aFloorLiftsTheShareOfTheWayItIsGiven() {
        assertEquals(30, TrmxGlass.lift(10, 30, 100));
        assertEquals(20, TrmxGlass.lift(10, 30, 50));
        assertEquals(10, TrmxGlass.lift(10, 30, 0));
        assertEquals(45, TrmxGlass.lift(45, 30, 100));
        assertEquals(30, TrmxGlass.lift(10, 30, 250));
        assertEquals(10, TrmxGlass.lift(10, 30, -5));
    }

    @Test
    public void sheetsAreFlooredAtTheFloor() {
        int floor = SheetGlass.OPACITY_FLOOR_PERCENT;
        assertEquals(floor, TrmxGlass.sheetOpacityPercent(floor - 1));
        assertEquals(floor, TrmxGlass.sheetOpacityPercent(floor));
        assertEquals(floor + 1, TrmxGlass.sheetOpacityPercent(floor + 1));
        assertEquals(floor, SheetGlass.trmxSheetOpacityPercent(floor - 1));
        assertEquals(floor + 1, SheetGlass.trmxSheetOpacityPercent(floor + 1));
    }

    @Test
    public void grainIsTheStopsGrain() {
        store.setCustomValue(TrmxProperty.OPACITY, 50);
        store.pick(TrmxLookStore.CUSTOM, true);
        for (int stop = 0; stop < TrmxBlurStops.COUNT; stop++) {
            store.setCustomValue(TrmxProperty.BLUR, TrmxBlurStops.blurDpOf(stop));
            TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store);
            assertEquals(TrmxBlurStops.grainPercent(TrmxBlurStops.blurDpOf(stop)), worn.grainPercent);
        }
    }

    @Test
    public void tintAutoMixesTheLooksAndNoHue() {
        store.pick(TrmxLooks.TINTED, true);
        TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.SHEETS, store);
        assertNull(worn.tintHue);
        assertEquals(TrmxLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        store.pick(TrmxLooks.FROSTED, true);
        worn = TrmxGlass.resolve(TrmxSurface.WINDOWS, store);
        assertNull(worn.tintHue);
        assertEquals(0, worn.tintAmountPercent);
    }

    @Test
    public void aTintColourReachesEverySurface() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setTint(TrmxLookStore.TINT_SECONDARY);
        for (TrmxSurface surface : TrmxSurface.values()) {
            TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
            assertEquals(TrmxLookStore.TINT_SECONDARY, worn.tintHue);
            assertEquals(TrmxLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        }
    }

    @Test
    public void customTintSetsTheAmountWhateverTheColour() {
        store.setCustomTint(37);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(37, TrmxGlass.resolve(TrmxSurface.WINDOWS, store).tintAmountPercent);
        assertNull(TrmxGlass.resolve(TrmxSurface.WINDOWS, store).tintHue);
        store.setTint(TrmxLookStore.TINT_PRIMARY);
        TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.SHEETS, store);
        assertEquals(37, worn.tintAmountPercent);
        assertEquals(TrmxLookStore.TINT_PRIMARY, worn.tintHue);
    }

    @Test
    public void editSurfacesKeepTheSheetsFloorAndAFrostInEveryLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int opacity = store.global(TrmxProperty.OPACITY);
            int blur = store.global(TrmxProperty.BLUR);
            TrmxGlass.Worn edit = TrmxGlass.resolveEditFloored(store);
            assertEquals(id, Math.max(60, opacity), edit.opacityPercent);
            assertEquals(id, edit.opacityPercent >= 100 ? blur
                : Math.max(blur, TrmxGlass.FLOOR_BLUR_DP), edit.blurDp);
            assertEquals(id, TrmxBlurStops.grainPercent(edit.blurDp), edit.grainPercent);
            // A frost to stand on in every Look that lets anything through; opaque Solid is a plain card.
            assertEquals(id, opacity < 100, SheetGlass.samplesBackdrop(edit.blurDp, edit.opacityPercent));
        }
    }

    @Test
    public void theDrawerWearsTheFloorAndTheFrostWhereTheLookWearsItsFloors() {
        for (String id : new String[] {TrmxLooks.FROSTED, TrmxLooks.TINTED, TrmxLooks.SOLID}) {
            store.pick(id, true);
            TrmxGlass.Worn sheet = TrmxGlass.resolve(TrmxSurface.SHEETS, store);
            TrmxGlass.Worn drawer = TrmxGlass.resolveFloored(store);
            assertEquals(id, Math.max(60, sheet.opacityPercent), drawer.opacityPercent);
            assertEquals(id, drawer.opacityPercent >= 100 ? sheet.blurDp
                : Math.max(sheet.blurDp, TrmxGlass.FLOOR_BLUR_DP), drawer.blurDp);
        }
    }

    @Test
    public void prismsEditSurfacesWearTheFloorAndTheFrostItsDrawerDoesNot() {
        store.pick(TrmxLooks.PRISM, true);
        TrmxGlass.Worn edit = TrmxGlass.resolveEditFloored(store);
        assertEquals(60, edit.opacityPercent);
        assertEquals(TrmxGlass.FLOOR_BLUR_DP, edit.blurDp);
        TrmxGlass.Worn drawer = TrmxGlass.resolveFloored(store);
        assertEquals(TrmxLooks.PRISM_OPACITY, drawer.opacityPercent);
        assertEquals(TrmxGlass.RAISED_BLUR_DP, drawer.blurDp);
    }

    // ---- raised surfaces: nothing beneath reads into what stands over it (2026-12-11) --------

    @Test
    public void theRaisedBlurIsTheTintStop() {
        assertEquals(12, TrmxGlass.RAISED_BLUR_DP);
        assertEquals(TrmxGlass.RAISED_BLUR_DP, TrmxBlurStops.snap(TrmxGlass.RAISED_BLUR_DP));
    }

    /** The palette grew in Prism's bar glass, 4% and no blur, over the Home widgets' text. */
    @Test
    public void everyRaisedSurfaceBlursWhatIsBeneathItInEveryShippedLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int lookBlur = store.global(TrmxProperty.BLUR);
            for (TrmxSurface surface : new TrmxSurface[] {TrmxSurface.CONTROL_BAR, TrmxSurface.KEYBOARD,
                    TrmxSurface.SHEETS}) {
                TrmxGlass.Worn worn = TrmxGlass.resolve(surface, store);
                // An opaque Look (Solid) hides what is beneath without a picture: it keeps its Blur.
                boolean opaque = worn.opacityPercent >= 100;
                assertEquals(id + " " + surface,
                    opaque ? lookBlur : Math.max(lookBlur, TrmxGlass.RAISED_BLUR_DP), worn.blurDp);
                assertEquals(id + " " + surface + " samples what is beneath", !opaque,
                    SheetGlass.samplesBackdrop(worn.blurDp, worn.opacityPercent));
            }
            TrmxGlass.Worn drawer = TrmxGlass.resolveFloored(store);
            assertEquals(id + " drawer", drawer.opacityPercent < 100,
                drawer.blurDp >= TrmxGlass.RAISED_BLUR_DP);
            TrmxGlass.Worn floating = TrmxGlass.resolveFloat(store);
            assertEquals(id + " Float", floating.opacityPercent >= 100 ? lookBlur
                : Math.max(lookBlur, TrmxGlass.RAISED_BLUR_DP), floating.blurDp);
            assertEquals(id + " Float", TrmxGlass.resolve(TrmxSurface.WINDOWS, store).opacityPercent,
                floating.opacityPercent);
        }
    }

    @Test
    public void theContentLayerWearsTheLookAsItIs() {
        store.pick(TrmxLooks.PRISM, true);
        int prismBlur = TrmxBlurStops.blurDpOf(TrmxLooks.PRISM_BLUR_STOP);
        assertEquals(prismBlur, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, store).blurDp);
        assertEquals(prismBlur, TrmxGlass.resolve(TrmxSurface.WINDOWS, store).blurDp);
        assertEquals(prismBlur, TrmxGlass.global(store).blurDp);
        store.pick(TrmxLooks.CLEAR, true);
        int clearBlur = TrmxBlurStops.blurDpOf(TrmxLooks.CLEAR_BLUR_STOP);
        assertEquals(clearBlur, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, store).blurDp);
        assertEquals(clearBlur, TrmxGlass.resolve(TrmxSurface.WINDOWS, store).blurDp);
    }

    @Test
    public void aRaisedBlurKeepsTheLooksGrain() {
        store.pick(TrmxLooks.PRISM, true);
        int prismGrain = TrmxBlurStops.grainPercent(TrmxBlurStops.blurDpOf(TrmxLooks.PRISM_BLUR_STOP));
        assertEquals(prismGrain, TrmxGlass.resolve(TrmxSurface.SHEETS, store).grainPercent);
        assertEquals(prismGrain, TrmxGlass.resolveFloat(store).grainPercent);
        assertEquals(prismGrain, TrmxGlass.resolveFloored(store).grainPercent);
        store.pick(TrmxLooks.CLEAR, true);
        assertEquals(TrmxBlurStops.grainPercent(TrmxBlurStops.blurDpOf(TrmxLooks.CLEAR_BLUR_STOP)),
            TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).grainPercent);
    }

    @Test
    public void anOwnBlurIsWornAsSetEvenOnARaisedSurface() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 0);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 0);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR, 0);
        assertEquals(0, TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).blurDp);
        assertEquals(0, TrmxGlass.resolve(TrmxSurface.KEYBOARD, store).blurDp);
        assertEquals(0, TrmxGlass.resolveFloat(store).blurDp);
    }

    @Test
    public void anOpaqueRaisedSurfaceNeedsNoPicture() {
        store.setCustomValue(TrmxProperty.OPACITY, 100);
        store.setCustomValue(TrmxProperty.BLUR, 0);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(0, TrmxGlass.resolve(TrmxSurface.SHEETS, store).blurDp);
        assertEquals(0, TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).blurDp);
        assertEquals(0, TrmxGlass.resolveFloat(store).blurDp);
        assertEquals(0, TrmxGlass.raisedBlurDp(0, 100));
        assertEquals(TrmxGlass.RAISED_BLUR_DP, TrmxGlass.raisedBlurDp(0, 99));
        assertEquals(25, TrmxGlass.raisedBlurDp(25, 10));
    }

    /** On the emulator (Live off, a system wallpaper Android would not hand over) the palette was a bare 60% tint. */
    @Test
    public void aRaisedSurfaceWithNoPictureCoversWithItsFill() {
        for (TrmxSurface surface : TrmxSurface.values()) {
            assertEquals(surface.toString(), TrmxGlass.isRaised(surface), TrmxGlass.coversWithoutPicture(surface));
        }
        store.pick(TrmxLooks.PRISM, true);
        int bar = TrmxGlass.resolve(TrmxSurface.CONTROL_BAR, store).opacityPercent;
        assertEquals(TrmxGlass.BARE_COVER_OPACITY_PERCENT, TrmxGlass.coverOpacityPercent(bar, false));
        assertEquals(bar, TrmxGlass.coverOpacityPercent(bar, true));
    }

    /** The review of 2026-12-11: the cover decision, pulled out of the activity, by case. */
    @Test
    public void aGlassCoversWithoutLiveOnlyWhereNoStillCanBeMade() {
        // A raised glass whose frame only bakes keeps its fill: nothing turns solid and clears.
        assertEquals(false, TrmxGlass.coversWithoutLive(TrmxSurface.CONTROL_BAR, false, true));
        assertEquals(4, TrmxGlass.fillWithoutLivePercent(false, false, 12, 4));
        // Android refused the wallpaper, or there is none to sample: it covers.
        assertEquals(true, TrmxGlass.coversWithoutLive(TrmxSurface.SHEETS, false, false));
        assertEquals(TrmxGlass.BARE_COVER_OPACITY_PERCENT, TrmxGlass.fillWithoutLivePercent(true, false, 12, 4));
        // Over the scene's frame it stands on that picture at its own fill.
        assertEquals(4, TrmxGlass.fillWithoutLivePercent(true, true, 12, 4));
        // A glass that samples nothing on purpose keeps its fill: an own Blur of 0, or opaque.
        assertEquals(30, TrmxGlass.fillWithoutLivePercent(true, false, 0, 30));
        assertEquals(100, TrmxGlass.fillWithoutLivePercent(true, false, 12, 100));
        // The content layer never covers; a floored sheet always may.
        assertEquals(false, TrmxGlass.coversWithoutLive(TrmxSurface.HOME_WIDGETS, false, false));
        assertEquals(false, TrmxGlass.coversWithoutLive(TrmxSurface.WINDOWS, false, false));
        assertEquals(true, TrmxGlass.coversWithoutLive(TrmxSurface.SHEETS, true, true));
    }

    /** The A-Z pull tab and its letters' sheet stand over text: their floor is the element fill. */
    @Test
    public void theAzTabsFloorIsTheElementFill() {
        assertEquals(TrmxGlass.ELEMENT_FILL_PERCENT,
            Math.round(com.termux.app.launcher.az.AzTabPolicy.MIN_GLASS_OPACITY * 100f));
    }

    /** An opaque Look (Solid) holds no frost under its sheets: nothing would show it. */
    @Test
    public void anOpaqueDrawerTakesNoFrost() {
        store.pick(TrmxLooks.SOLID, true);
        TrmxGlass.Worn drawer = TrmxGlass.resolveFloored(store);
        assertEquals(100, drawer.opacityPercent);
        assertEquals(0, drawer.blurDp);
        TrmxGlass.Worn edit = TrmxGlass.resolveEditFloored(store);
        assertEquals(0, edit.blurDp);
    }

    @Test
    public void aFlatElementOverTextIsAFill() {
        assertEquals(85f, TrmxGlass.elementFillPercent(4f), 0f);
        assertEquals(85f, TrmxGlass.elementFillPercent(60f), 0f);
        assertEquals(92f, TrmxGlass.elementFillPercent(92f), 0f);
    }

    /**
     * The shipped presets as the developer set them on 2026-12-13: Clear at 8% Opacity, Blur and
     * Grain 2 of 8, Depth 60, Edge brightness 60, Edge width 25; Prism at no Opacity, Blur and
     * Grain 1 of 8 (none), Depth 100, Edge brightness 80, Edge width 40. Neither tints.
     */
    @Test
    public void clearAndPrismWearTheDevelopersNumbers() {
        TrmxLookSource.Look clear = TrmxLooks.shipped().find(TrmxLooks.CLEAR);
        assertEquals(8, clear.opacity);
        assertEquals(TrmxBlurStops.blurDpOf(1), clear.blur);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.bendForDepth(60), clear.bendDp);
        assertEquals(60, clear.shine);
        assertEquals(25, clear.edgeWidth);
        TrmxLookSource.Look prism = TrmxLooks.shipped().find(TrmxLooks.PRISM);
        assertEquals(0, prism.opacity);
        assertEquals(0, prism.blur);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.bendForDepth(100), prism.bendDp);
        assertEquals(80, prism.shine);
        assertEquals(40, prism.edgeWidth);
        assertEquals(0, TrmxLooks.PRISM_FLOOR_SHARE);
    }

    @Test
    public void globalIsTheLooksOwnGlassWithNoFloor() {
        store.pick(TrmxLooks.PRISM, true);
        TrmxGlass.Worn global = TrmxGlass.global(store);
        assertEquals(TrmxLooks.PRISM_OPACITY, global.opacityPercent);
        assertEquals(TrmxBlurStops.blurDpOf(TrmxLooks.PRISM_BLUR_STOP), global.blurDp);
        store.setCustomValue(TrmxProperty.OPACITY, 12);
        store.pick(TrmxLookStore.CUSTOM, true);
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 90);
        assertEquals(12, TrmxGlass.global(store).opacityPercent);
    }

    @Test
    public void aLookAboveTheFloorIsUnchanged() {
        store.pick(TrmxLooks.FROSTED, true);
        TrmxGlass.Worn sheet = TrmxGlass.resolve(TrmxSurface.SHEETS, store);
        TrmxGlass.Worn edit = TrmxGlass.resolveFloored(store);
        assertEquals(sheet.opacityPercent, edit.opacityPercent);
        assertEquals(sheet.blurDp, edit.blurDp);
    }

    @Test
    public void aFlooredSheetOverTheWallpaperFrameWearsTheLooksFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int worn = TrmxGlass.resolveFloored(store).opacityPercent;
            assertEquals(id, worn, TrmxGlass.coverOpacityPercent(worn, true));
        }
    }

    @Test
    public void aFlooredSheetWithNoFrameCoversWithItsFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int worn = TrmxGlass.resolveFloored(store).opacityPercent;
            int bare = TrmxGlass.coverOpacityPercent(worn, false);
            assertEquals(id, Math.max(TrmxGlass.BARE_COVER_OPACITY_PERCENT, worn), bare);
            assertEquals(id, true, bare >= 90);
        }
        assertEquals(100, TrmxGlass.coverOpacityPercent(100, false));
    }

    @Test
    public void aFlooredSheetNeverWearsLive() {
        assertEquals(false, TrmxGlass.flooredWearsLive());
    }
}
