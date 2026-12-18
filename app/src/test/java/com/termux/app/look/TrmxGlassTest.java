package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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

    /** The wearer that reads {@code surface} where it stands unless told: the sheets over, the rest beside. */
    private static Wearer at(TrmxSurface surface) {
        TrmxGlass.Stand stand = surface == TrmxSurface.SHEETS ? TrmxGlass.Stand.OVER : TrmxGlass.Stand.BESIDE;
        for (Wearer w : Wearer.values()) {
            if (w.surface == surface && w.stand == stand && !w.standsOnFrame()) return w;
        }
        throw new AssertionError("no wearer reads " + surface + " " + stand);
    }

    /**
     * The tiers (the developer, 2026-12-17): beside the content a glass wears the Look as it is;
     * over it, at least the raised Blur in every Look, switch or none; Thicker glass moves only
     * Opacity. On pong the Dock read thicker than the panes beside it under Prism.
     */
    @Test
    public void theTiersInPrismAndFrostedWithTheSwitchOffAndOn() {
        // {wearer, Prism off: opacity, blur, Prism on: opacity, blur,
        //  Frosted off: opacity, blur, Frosted on: opacity, blur}
        int raised = TrmxGlass.RAISED_BLUR_DP;
        int mist = FrostedNumbers.BLUR;
        int sheets = TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT;
        Object[][] table = {
            {Wearer.TILED_WINDOW, 0, 0, 0, 0, 60, mist, 60, mist},
            {Wearer.HOME_WIDGET, 0, 0, 0, 0, 60, mist, 60, mist},
            {Wearer.DOCK, 0, 0, 0, 0, 60, mist, 60, mist},
            {Wearer.DOCKED_KEYBOARD, 0, 0, 0, 0, 60, mist, 60, mist},
            {Wearer.FLOAT, 0, raised, 0, raised, 60, mist, 60, mist},
            {Wearer.FLOATING_KEYBOARD, 0, raised, 0, raised, 60, mist, 60, mist},
            {Wearer.SHEET, 0, raised, 0, raised, 60, mist, 60, mist},
            // Prism owns its floors, so its drawer is a raised sheet; edit mode's are whole.
            {Wearer.DRAWER, 0, raised, 0, raised, 60, mist, 60, mist},
            {Wearer.EDIT_MODE, sheets, TrmxGlass.FLOOR_BLUR_DP, sheets, TrmxGlass.FLOOR_BLUR_DP,
                60, mist, 60, mist},
        };
        assertEquals("every wearer has a row", Wearer.values().length, table.length);
        String[] looks = {TrmxLooks.PRISM, TrmxLooks.FROSTED};
        for (Object[] row : table) {
            Wearer wearer = (Wearer) row[0];
            int at = 1;
            for (String id : looks) {
                for (boolean thicker : new boolean[] {false, true}) {
                    TrmxLookStore looks1 = new StoredTrmxLookStore(new MemoryLookStore());
                    looks1.setReadableGlass(thicker);
                    looks1.pick(id, true);
                    TrmxGlass.Worn worn = looks1.wear(wearer);
                    String what = id + " " + wearer + (thicker ? " thicker" : "");
                    assertEquals(what, row[at], worn.opacityPercent);
                    assertEquals(what, row[at + 1], worn.blurDp);
                    at += 2;
                }
            }
        }
        // Prism owns its floor, so even with the switch on its Opacity stays; a Look that wears its
        // floors lifts the glass that carries text, beside or over, and never its Blur.
        TrmxLookStore custom = new StoredTrmxLookStore(new MemoryLookStore());
        custom.setCustomValue(TrmxProperty.OPACITY, 8);
        custom.setCustomValue(TrmxProperty.BLUR, 0);
        custom.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(8, custom.wear(at(TrmxSurface.CONTROL_BAR)).opacityPercent);
        assertEquals(raised, custom.wear(at(TrmxSurface.SHEETS)).blurDp);
        custom.setReadableGlass(true);
        assertEquals(30, custom.wear(at(TrmxSurface.CONTROL_BAR)).opacityPercent);
        assertEquals(0, custom.wear(at(TrmxSurface.CONTROL_BAR)).blurDp);
        assertEquals(60, custom.wear(at(TrmxSurface.SHEETS)).opacityPercent);
        assertEquals(8, custom.wear(at(TrmxSurface.WINDOWS)).opacityPercent);
    }

    /** Frosted's shipped Blur, the Mist stop. */
    private static final class FrostedNumbers {
        static final int BLUR = TrmxLooks.shipped().find(TrmxLooks.FROSTED).blur;
    }

    @Test
    public void theSwitchLiftsTheBarAndSheetsAndAPickKeepsIt() {
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        looks.pick(TrmxLooks.TINTED, true);
        assertEquals(46, looks.wear(at(TrmxSurface.SHEETS)).opacityPercent);
        looks.setReadableGlass(true);
        assertEquals(TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT,
            looks.wear(at(TrmxSurface.SHEETS)).opacityPercent);
        looks.pick(TrmxLooks.CLEAR, true);
        assertEquals("a pick leaves the switch alone", true, looks.readableGlass());
        assertEquals(TrmxGlass.RAISED_BLUR_DP, looks.wear(at(TrmxSurface.SHEETS)).blurDp);
    }

    /** Edit mode's own bar and cards read over anything, whatever the switch says. */
    @Test
    public void theEditorsOwnGlassStaysFlooredWithTheSwitchOff() {
        TrmxLookStore plain = new StoredTrmxLookStore(new MemoryLookStore());
        plain.pick(TrmxLooks.CLEAR, true);
        assertEquals(TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT,
            plain.wear(Wearer.EDIT_MODE).opacityPercent);
    }

    @Test
    public void everySurfaceWearsTheLooksNumbersWhereItHoldsNoOwnValue() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            for (Wearer wearer : Wearer.values()) {
                if (wearer.standsOnFrame()) continue;
                TrmxGlass.Worn worn = store.wear(wearer);
                // The floors: the sheets' 60, the Dock's and the keyboard's readable 30, as far
                // as the Look lets them lift; the content none.
                int floor = wearer.surface == TrmxSurface.SHEETS ? TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT
                    : wearer.surface == TrmxSurface.CONTROL_BAR || wearer.surface == TrmxSurface.KEYBOARD
                    ? TrmxGlass.READABLE_OPACITY_FLOOR_PERCENT : 0;
                int opacity = TrmxGlass.lift(store.global(TrmxProperty.OPACITY), floor, store.floorShare());
                assertEquals(id + " " + wearer, opacity, worn.opacityPercent);
                int blur = store.global(TrmxProperty.BLUR);
                if (wearer.stand == TrmxGlass.Stand.OVER && opacity < 100) {
                    blur = Math.max(blur, TrmxGlass.RAISED_BLUR_DP);
                }
                assertEquals(id + " " + wearer, blur, worn.blurDp);
                assertEquals(TrmxBlurStops.grainPercent(blur), worn.grainPercent);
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
            TrmxGlass.Worn worn = store.wear(at(surface));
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
            TrmxGlass.Worn worn = store.wear(at(surface));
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
        assertEquals(8, store.wear(at(TrmxSurface.HOME_WIDGETS)).opacityPercent);
        store.setOwn(TrmxSurface.HOME_WIDGETS, TrmxProperty.OPACITY, 90);
        assertEquals(8, store.wear(at(TrmxSurface.HOME_WIDGETS)).opacityPercent);
    }

    @Test
    public void aLookThatWearsItsFloorsHoldsBarAndKeyboardToTheReadableFloorAndSheetsToTheirOwn() {
        store.setCustomValue(TrmxProperty.OPACITY, 8);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(TrmxGlass.FULL_FLOOR, store.floorShare());
        assertEquals(30, TrmxGlass.READABLE_OPACITY_FLOOR_PERCENT);
        assertEquals(30, store.wear(at(TrmxSurface.CONTROL_BAR)).opacityPercent);
        assertEquals(30, store.wear(at(TrmxSurface.KEYBOARD)).opacityPercent);
        assertEquals(60, store.wear(at(TrmxSurface.SHEETS)).opacityPercent);
        assertEquals(8, store.wear(at(TrmxSurface.WINDOWS)).opacityPercent);
        assertEquals(8, store.wear(at(TrmxSurface.HOME_WIDGETS)).opacityPercent);
        // Above the floor the Look's own number stands.
        store.setCustomValue(TrmxProperty.OPACITY, 45);
        assertEquals(45, store.wear(at(TrmxSurface.CONTROL_BAR)).opacityPercent);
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
                TrmxGlass.Worn worn = store.wear(at(surface));
                assertEquals(id + " " + surface, opacity, worn.opacityPercent);
                // The raised ones blur what is beneath them; opacity is the Look's on every one.
                assertEquals(id + " " + surface, surface == TrmxSurface.SHEETS
                    ? TrmxGlass.RAISED_BLUR_DP : blur, worn.blurDp);
            }
            TrmxGlass.Worn drawer = store.wear(Wearer.DRAWER);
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
    public void grainIsTheStopsGrain() {
        store.setCustomValue(TrmxProperty.OPACITY, 50);
        store.pick(TrmxLookStore.CUSTOM, true);
        for (int stop = 0; stop < TrmxBlurStops.COUNT; stop++) {
            store.setCustomValue(TrmxProperty.BLUR, TrmxBlurStops.blurDpOf(stop));
            TrmxGlass.Worn worn = store.wear(at(TrmxSurface.CONTROL_BAR));
            assertEquals(TrmxBlurStops.grainPercent(TrmxBlurStops.blurDpOf(stop)), worn.grainPercent);
        }
    }

    @Test
    public void tintAutoMixesTheLooksAndNoHue() {
        store.pick(TrmxLooks.TINTED, true);
        TrmxGlass.Worn worn = store.wear(at(TrmxSurface.SHEETS));
        assertNull(worn.tintHue);
        assertEquals(TrmxLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        store.pick(TrmxLooks.FROSTED, true);
        worn = store.wear(at(TrmxSurface.WINDOWS));
        assertNull(worn.tintHue);
        assertEquals(0, worn.tintAmountPercent);
    }

    @Test
    public void aTintColourReachesEverySurface() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setTint(TrmxLookStore.TINT_SECONDARY);
        for (TrmxSurface surface : TrmxSurface.values()) {
            TrmxGlass.Worn worn = store.wear(at(surface));
            assertEquals(TrmxLookStore.TINT_SECONDARY, worn.tintHue);
            assertEquals(TrmxLookStore.TINT_AMOUNT_PERCENT, worn.tintAmountPercent);
        }
    }

    @Test
    public void customTintSetsTheAmountWhateverTheColour() {
        store.setCustomTint(37);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(37, store.wear(at(TrmxSurface.WINDOWS)).tintAmountPercent);
        assertNull(store.wear(at(TrmxSurface.WINDOWS)).tintHue);
        store.setTint(TrmxLookStore.TINT_PRIMARY);
        TrmxGlass.Worn worn = store.wear(at(TrmxSurface.SHEETS));
        assertEquals(37, worn.tintAmountPercent);
        assertEquals(TrmxLookStore.TINT_PRIMARY, worn.tintHue);
    }

    @Test
    public void theEditorsGlassKeepsTheSheetsFloorAndAFrostInEveryLook() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            int opacity = store.global(TrmxProperty.OPACITY);
            int blur = store.global(TrmxProperty.BLUR);
            TrmxGlass.Worn edit = store.wear(Wearer.EDIT_MODE);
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
            TrmxGlass.Worn sheet = store.wear(at(TrmxSurface.SHEETS));
            TrmxGlass.Worn drawer = store.wear(Wearer.DRAWER);
            assertEquals(id, Math.max(60, sheet.opacityPercent), drawer.opacityPercent);
            assertEquals(id, drawer.opacityPercent >= 100 ? sheet.blurDp
                : Math.max(sheet.blurDp, TrmxGlass.FLOOR_BLUR_DP), drawer.blurDp);
        }
    }

    @Test
    public void prismsEditorGlassWearsTheFloorAndTheFrostItsDrawerDoesNot() {
        store.pick(TrmxLooks.PRISM, true);
        TrmxGlass.Worn edit = store.wear(Wearer.EDIT_MODE);
        assertEquals(60, edit.opacityPercent);
        assertEquals(TrmxGlass.FLOOR_BLUR_DP, edit.blurDp);
        TrmxGlass.Worn drawer = store.wear(Wearer.DRAWER);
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
        TrmxLookStore plain = new StoredTrmxLookStore(new MemoryLookStore());
        for (TrmxLookStore looks : new TrmxLookStore[] {store, plain})
        for (String id : SHIPPED) {
            TrmxLookStore store = looks;
            store.pick(id, true);
            int lookBlur = store.global(TrmxProperty.BLUR);
            for (Wearer wearer : Wearer.values()) {
                if (wearer.stand != TrmxGlass.Stand.OVER || wearer.standsOnFrame()) continue;
                TrmxGlass.Worn worn = store.wear(wearer);
                // An opaque Look (Solid) hides what is beneath without a picture: it keeps its Blur.
                boolean opaque = worn.opacityPercent >= 100;
                assertEquals(id + " " + wearer,
                    opaque ? lookBlur : Math.max(lookBlur, TrmxGlass.RAISED_BLUR_DP), worn.blurDp);
                assertEquals(id + " " + wearer + " samples what is beneath", !opaque,
                    SheetGlass.samplesBackdrop(worn.blurDp, worn.opacityPercent));
            }
            TrmxGlass.Worn drawer = store.wear(Wearer.DRAWER);
            assertEquals(id + " drawer", drawer.opacityPercent < 100,
                drawer.blurDp >= TrmxGlass.RAISED_BLUR_DP);
            TrmxGlass.Worn floating = store.wear(Wearer.FLOAT);
            assertEquals(id + " Float", floating.opacityPercent >= 100 ? lookBlur
                : Math.max(lookBlur, TrmxGlass.RAISED_BLUR_DP), floating.blurDp);
            assertEquals(id + " Float", store.wear(at(TrmxSurface.WINDOWS)).opacityPercent,
                floating.opacityPercent);
        }
    }

    @Test
    public void theContentLayerWearsTheLookAsItIs() {
        store.pick(TrmxLooks.PRISM, true);
        int prismBlur = TrmxBlurStops.blurDpOf(TrmxLooks.PRISM_BLUR_STOP);
        assertEquals(prismBlur, store.wear(at(TrmxSurface.HOME_WIDGETS)).blurDp);
        assertEquals(prismBlur, store.wear(at(TrmxSurface.WINDOWS)).blurDp);
        store.pick(TrmxLooks.CLEAR, true);
        int clearBlur = TrmxBlurStops.blurDpOf(TrmxLooks.CLEAR_BLUR_STOP);
        assertEquals(clearBlur, store.wear(at(TrmxSurface.HOME_WIDGETS)).blurDp);
        assertEquals(clearBlur, store.wear(at(TrmxSurface.WINDOWS)).blurDp);
    }

    @Test
    public void theDrawerGrainsAtItsRaisedBlurEvenUnderPrism() {
        // The developer, 2026-12-18: Prism's raised glass carries a little grain, the raised
        // Blur's; the drawer, floored by share, stands at that Blur under Prism too.
        store.pick(TrmxLooks.PRISM, true);
        int raised = TrmxBlurStops.grainPercent(TrmxGlass.RAISED_BLUR_DP);
        assertTrue(raised > 0);
        assertEquals(raised, store.wear(Wearer.DRAWER).grainPercent);
        store.pick(TrmxLooks.CLEAR, true);
        assertEquals(TrmxBlurStops.grainPercent(TrmxBlurStops.blurDpOf(TrmxLooks.CLEAR_BLUR_STOP)),
            store.wear(at(TrmxSurface.CONTROL_BAR)).grainPercent);
    }

    @Test
    public void anOwnBlurIsWornAsSetEvenOnARaisedSurface() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 0);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 0);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR, 0);
        assertEquals(0, store.wear(Wearer.FLOATING_KEYBOARD).blurDp);
        assertEquals(0, store.wear(Wearer.FLOAT).blurDp);
        // An own Blur of 0 carries no grain, raised or not.
        assertEquals(0, store.wear(Wearer.FLOATING_KEYBOARD).grainPercent);
        assertEquals(0, store.wear(Wearer.FLOAT).grainPercent);
    }

    @Test
    public void anOpaqueRaisedSurfaceNeedsNoPicture() {
        store.setCustomValue(TrmxProperty.OPACITY, 100);
        store.setCustomValue(TrmxProperty.BLUR, 0);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(0, store.wear(at(TrmxSurface.SHEETS)).blurDp);
        assertEquals(0, store.wear(Wearer.FLOATING_KEYBOARD).blurDp);
        assertEquals(0, store.wear(Wearer.FLOAT).blurDp);
        store.setCustomValue(TrmxProperty.OPACITY, 99);
        assertEquals(TrmxGlass.RAISED_BLUR_DP, store.wear(Wearer.FLOAT).blurDp);
    }

    /** On the emulator (Live off, a system wallpaper Android would not hand over) the palette was a bare 60% tint. */
    @Test
    public void aGlassThatCarriesTextWithNoPictureCoversWithItsFill() {
        // With no still possible, the glass that carries text covers; the content does not.
        for (Wearer wearer : Wearer.values()) {
            boolean text = wearer.surface == TrmxSurface.CONTROL_BAR
                || wearer.surface == TrmxSurface.KEYBOARD || wearer.surface == TrmxSurface.SHEETS;
            assertEquals(wearer.toString(), text, store.wear(wearer).coversWithoutLive(false, false));
        }
        store.pick(TrmxLooks.PRISM, true);
        TrmxGlass.Worn bar = store.wear(Wearer.DOCK);
        assertEquals(TrmxGlass.BARE_COVER_OPACITY_PERCENT, bar.coverOpacityPercent(false));
        assertEquals(bar.opacityPercent, bar.coverOpacityPercent(true));
    }

    /** The review of 2026-12-11: the cover decision, pulled out of the activity, by case. */
    @Test
    public void aGlassCoversWithoutLiveOnlyWhereNoStillCanBeMade() {
        // Prism's sheet wears a thin fill at the raised Blur.
        store.pick(TrmxLooks.PRISM, true);
        TrmxGlass.Worn sheet = store.wear(Wearer.SHEET);
        int own = sheet.opacityPercent;
        // A raised glass whose frame only bakes keeps its fill: nothing turns solid and clears.
        assertEquals(false, store.wear(Wearer.DOCK).coversWithoutLive(false, true));
        assertEquals(own, sheet.fillWithoutLivePercent(false, false));
        // Android refused the wallpaper, or there is none to sample: it covers.
        assertEquals(true, sheet.coversWithoutLive(false, false));
        assertEquals(TrmxGlass.BARE_COVER_OPACITY_PERCENT, sheet.fillWithoutLivePercent(true, false));
        // Over the scene's frame it stands on that picture at its own fill.
        assertEquals(own, sheet.fillWithoutLivePercent(true, true));
        // A glass that samples nothing on purpose keeps its fill: an own Blur of 0, or opaque.
        assertEquals(30, TrmxGlass.fillWithoutLivePercent(true, false, 0, 30));
        assertEquals(100, sheet.fillWithoutLivePercent(true, false, 100));
        // The content layer never covers; a floored sheet, or one on the frame, always does.
        assertEquals(false, store.wear(Wearer.HOME_WIDGET).coversWithoutLive(false, false));
        assertEquals(false, store.wear(Wearer.TILED_WINDOW).coversWithoutLive(false, false));
        assertEquals(true, sheet.coversWithoutLive(true, true));
        assertEquals(true, store.wear(Wearer.DRAWER).coversWithoutLive(false, true));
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
        TrmxGlass.Worn drawer = store.wear(Wearer.DRAWER);
        assertEquals(100, drawer.opacityPercent);
        assertEquals(0, drawer.blurDp);
        TrmxGlass.Worn edit = store.wear(Wearer.EDIT_MODE);
        assertEquals(0, edit.blurDp);
    }

    @Test
    public void aFlatElementOverTextIsAFill() {
        store.setCustomValue(TrmxProperty.OPACITY, 4);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(85f, store.wear(Wearer.DOCK).elementFillPercent(), 0f);
        assertEquals(85f, TrmxGlass.elementFillPercent(60f), 0f);
        store.setCustomValue(TrmxProperty.OPACITY, 92);
        assertEquals(92f, store.wear(Wearer.SHEET).elementFillPercent(), 0f);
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
    public void aLookAboveTheFloorIsUnchanged() {
        store.pick(TrmxLooks.FROSTED, true);
        TrmxGlass.Worn sheet = store.wear(at(TrmxSurface.SHEETS));
        TrmxGlass.Worn edit = store.wear(Wearer.DRAWER);
        assertEquals(sheet.opacityPercent, edit.opacityPercent);
        assertEquals(sheet.blurDp, edit.blurDp);
    }

    @Test
    public void aFlooredSheetOverTheWallpaperFrameWearsTheLooksFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            TrmxGlass.Worn worn = store.wear(Wearer.DRAWER);
            assertEquals(id, worn.opacityPercent, worn.coverOpacityPercent(true));
        }
    }

    @Test
    public void aFlooredSheetWithNoFrameCoversWithItsFill() {
        for (String id : SHIPPED) {
            store.pick(id, true);
            TrmxGlass.Worn worn = store.wear(Wearer.DRAWER);
            int bare = worn.coverOpacityPercent(false);
            assertEquals(id, Math.max(TrmxGlass.BARE_COVER_OPACITY_PERCENT, worn.opacityPercent), bare);
            assertEquals(id, true, bare >= 90);
        }
    }

    @Test
    public void aFlooredSheetNeverWearsLive() {
        assertEquals(true, Wearer.DRAWER.standsOnFrame());
        assertEquals(true, Wearer.EDIT_MODE.standsOnFrame());
        assertEquals(false, Wearer.SHEET.standsOnFrame());
    }

    /**
     * A glass sits in the Glass service by its surface, not its tier: the Floating keyboard is raised
     * but stays with the Dock in the chrome and its budget place, and the drawer and edit mode sit
     * with the sheets. Only a window's tier picks its seat (a Float over the tiles).
     */
    @Test
    public void everyWearerSitsWithItsSurface() {
        java.util.Map<Wearer, com.termux.app.glass.GlassSeat> seats = new java.util.EnumMap<>(Wearer.class);
        for (Wearer wearer : Wearer.values()) seats.put(wearer, wearer.seat());
        java.util.Map<Wearer, com.termux.app.glass.GlassSeat> expected = new java.util.EnumMap<>(Wearer.class);
        expected.put(Wearer.TILED_WINDOW, com.termux.app.glass.GlassSeat.TILE);
        expected.put(Wearer.FLOAT, com.termux.app.glass.GlassSeat.FLOAT);
        expected.put(Wearer.HOME_WIDGET, com.termux.app.glass.GlassSeat.WIDGET);
        expected.put(Wearer.DOCK, com.termux.app.glass.GlassSeat.CHROME);
        expected.put(Wearer.DOCKED_KEYBOARD, com.termux.app.glass.GlassSeat.CHROME);
        expected.put(Wearer.FLOATING_KEYBOARD, com.termux.app.glass.GlassSeat.CHROME);
        expected.put(Wearer.SHEET, com.termux.app.glass.GlassSeat.SHEETS);
        expected.put(Wearer.DRAWER, com.termux.app.glass.GlassSeat.SHEETS);
        expected.put(Wearer.EDIT_MODE, com.termux.app.glass.GlassSeat.SHEETS);
        assertEquals(expected, seats);
    }
}
