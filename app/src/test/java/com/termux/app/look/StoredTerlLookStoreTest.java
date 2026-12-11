package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.surfaces.SurfacePresets;
import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

public class StoredTerlLookStoreTest {

    private final MemoryLookStore backing = new MemoryLookStore();
    private final TerlLookStore store = new StoredTerlLookStore(backing);

    @Test
    public void onlyBarKeyboardAndWindowsAcceptOwnValues() {
        for (TerlSurface surface : TerlSurface.values()) {
            for (TerlProperty property : TerlProperty.values()) {
                boolean accepted = store.setOwn(surface, property, 33);
                boolean should = surface == TerlSurface.CONTROL_BAR
                    || surface == TerlSurface.KEYBOARD || surface == TerlSurface.WINDOWS;
                assertEquals(surface + " " + property, should, accepted);
                assertEquals(should, store.holdsOwn(surface, property));
            }
        }
    }

    @Test
    public void sheetsAndHomeWidgetsAlwaysWearTheLook() {
        assertFalse(store.setOwn(TerlSurface.SHEETS, TerlProperty.OPACITY, 5));
        assertFalse(store.setOwn(TerlSurface.HOME_WIDGETS, TerlProperty.BLUR, 5));
        store.pick(TerlLooks.SOLID, true);
        assertEquals(100, store.value(TerlSurface.SHEETS, TerlProperty.OPACITY));
        assertEquals(100, store.value(TerlSurface.HOME_WIDGETS, TerlProperty.OPACITY));
        assertTrue(backing.keys().isEmpty() || !backing.keys().contains("terl.look.own.sheets.opacity"));
    }

    @Test
    public void aSurfaceWithoutAnOwnValueFollowsGlobal() {
        store.pick(TerlLooks.FROSTED, true);
        assertEquals(60, store.value(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY));
        store.pick(TerlLooks.CLEAR, true);
        assertEquals(8, store.value(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY));
    }

    @Test
    public void anOwnValueWinsAndFollowGlobalClearsIt() {
        store.pick(TerlLooks.FROSTED, true);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        assertEquals(80, store.value(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
        assertEquals(60, store.value(TerlSurface.WINDOWS, TerlProperty.OPACITY));
        store.followGlobal(TerlSurface.KEYBOARD, TerlProperty.OPACITY);
        assertFalse(store.holdsOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
        assertEquals(60, store.value(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
    }

    @Test
    public void ownValuesAreClamped() {
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.OPACITY, 250);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.BLUR, -3);
        assertEquals(100, store.value(TerlSurface.WINDOWS, TerlProperty.OPACITY));
        assertEquals(0, store.value(TerlSurface.WINDOWS, TerlProperty.BLUR));
        store.setCustomValue(TerlProperty.BLUR, 99);
        // Past the last stop: the last stop.
        assertEquals(TerlBlurStops.blurDpOf(TerlBlurStops.COUNT - 1), store.customValue(TerlProperty.BLUR));
    }

    @Test
    public void blurIsWrittenOnItsNearestStop() {
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR, 30);
        assertEquals(31, store.value(TerlSurface.CONTROL_BAR, TerlProperty.BLUR));
        store.setCustomValue(TerlProperty.BLUR, 13);
        assertEquals(12, store.customValue(TerlProperty.BLUR));
        // Opacity has no stops.
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY, 33);
        assertEquals(33, store.value(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY));
    }

    @Test
    public void aBlurStoredBeforeTheStopsReadsAsItsNearestStop() {
        // An install that kept any number of dp: it reads as the stop nearest it, no more than one
        // stop from what it showed, and the stored number is left as it is.
        for (int dp = TerlProperty.BLUR.min; dp <= TerlProperty.BLUR.max; dp++) {
            backing.putInt(StoredTerlLookStore.PREFIX + "own.keyboard.blur", dp);
            backing.putInt(StoredTerlLookStore.PREFIX + "custom.blur", dp);
            store.pick(TerlLookStore.CUSTOM, true);
            backing.putInt(StoredTerlLookStore.PREFIX + "own.keyboard.blur", dp);
            int seen = store.value(TerlSurface.KEYBOARD, TerlProperty.BLUR);
            assertEquals(TerlBlurStops.snap(dp), seen);
            assertEquals(TerlBlurStops.snap(dp), store.global(TerlProperty.BLUR));
            // Never more than one stop from what it showed (TerlBlurStopsTest holds the nearness).
            assertEquals(TerlBlurStops.stopOf(dp), TerlBlurStops.stopOf(seen));
            assertEquals(dp, backing.getInt(StoredTerlLookStore.PREFIX + "own.keyboard.blur", -1));
        }
    }

    @Test
    public void everyShippedLookSitsOnAStop() {
        for (TerlLookSource.Look look : TerlLooks.shipped().looks()) {
            assertEquals(look.id, TerlBlurStops.snap(look.blur), look.blur);
        }
    }

    @Test
    public void customValuesSurviveOtherLooksAndComeBack() {
        store.setCustomValue(TerlProperty.OPACITY, 71);
        store.setCustomValue(TerlProperty.BLUR, 17);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(71, store.global(TerlProperty.OPACITY));
        store.pick(TerlLooks.SOLID, true);
        assertEquals(100, store.global(TerlProperty.OPACITY));
        assertEquals(71, store.customValue(TerlProperty.OPACITY));
        store.pick(TerlLooks.CLEAR, true);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(71, store.global(TerlProperty.OPACITY));
        assertEquals(17, store.global(TerlProperty.BLUR));
    }

    @Test
    public void customStartsWithTheFirstLooksNumbers() {
        TerlLookSource.Look first = TerlLooks.shipped().looks().get(0);
        assertEquals(first.opacity, store.customValue(TerlProperty.OPACITY));
        assertEquals(first.blur, store.customValue(TerlProperty.BLUR));
    }

    @Test
    public void editingCustomWhileAnotherLookIsWornDoesNotChangeTheLook() {
        store.pick(TerlLooks.SOLID, true);
        store.setCustomValue(TerlProperty.OPACITY, 5);
        assertEquals(100, store.global(TerlProperty.OPACITY));
        assertEquals(TerlLooks.SOLID, store.look());
    }

    @Test
    public void aPickReportsOwnValuesAndClearsNothingUntilConfirmed() {
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR, 30);
        store.setOwn(TerlSurface.WINDOWS, TerlProperty.OPACITY, 55);
        String before = store.look();

        TerlLookStore.Pick asked = store.pick(TerlLooks.SOLID, false);
        assertFalse(asked.applied);
        assertEquals(2, asked.clears.size());
        assertEquals("look.control-bar.blur", asked.clears.get(0).id());
        assertEquals(31, asked.clears.get(0).value);
        assertEquals("look.windows.opacity", asked.clears.get(1).id());
        assertEquals(before, store.look());
        assertTrue(store.holdsOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR));

        TerlLookStore.Pick done = store.pick(TerlLooks.SOLID, true);
        assertTrue(done.applied);
        assertEquals(2, done.clears.size());
        assertEquals(TerlLooks.SOLID, store.look());
        assertTrue(store.ownValues().isEmpty());
    }

    @Test
    public void everyLookPickReportsIncludingCustom() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 9);
        TerlLookStore.Pick asked = store.pick(TerlLookStore.CUSTOM, false);
        assertFalse(asked.applied);
        assertEquals(1, asked.clears.size());
    }

    @Test
    public void aPickWithNoOwnValuesAppliesWithoutAsking() {
        TerlLookStore.Pick pick = store.pick(TerlLooks.PRISM, false);
        assertTrue(pick.applied);
        assertTrue(pick.clears.isEmpty());
        assertEquals(TerlLooks.PRISM, store.look());
    }

    @Test
    public void anUnknownLookChangesNothing() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 9);
        TerlLookStore.Pick pick = store.pick("nope", true);
        assertFalse(pick.applied);
        assertTrue(pick.clears.isEmpty());
        assertTrue(store.holdsOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR));
    }

    @Test
    public void lookIdsEndWithCustomAndTakeMoreSources() {
        TerlLookSource wallpaper = () -> Collections.singletonList(
            new TerlLookSource.Look("wall-1", 33, 14));
        TerlLookStore extended = new StoredTerlLookStore(new MemoryLookStore(),
            Arrays.asList(TerlLooks.shipped(), wallpaper));
        assertEquals("wall-1", extended.lookIds().get(extended.lookIds().size() - 2));
        assertEquals(TerlLookStore.CUSTOM, extended.lookIds().get(extended.lookIds().size() - 1));
        extended.pick("wall-1", true);
        assertEquals(33, extended.global(TerlProperty.OPACITY));
    }

    @Test
    public void aStoredLookThatIsGoneFallsBackToTheFirst() {
        backing.putString(StoredTerlLookStore.KEY_LOOK, "wall-1");
        assertEquals(store.lookIds().get(0), store.look());
    }

    @Test
    public void cornersAreGlobalsAloneAndClamped() {
        assertEquals(StoredTerlLookStore.DEFAULT_CORNER_DP, store.cornerRadiusDp());
        store.setCornerRadiusDp(18);
        assertEquals(18, store.cornerRadiusDp());
        store.setCornerRadiusDp(-5);
        assertEquals(0, store.cornerRadiusDp());
        store.pick(TerlLooks.SOLID, true);
        assertEquals(0, store.cornerRadiusDp());
    }

    @Test
    public void settingIdsRoundTrip() {
        assertEquals("look.keyboard.opacity", TerlLookIds.of(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
        TerlLookStore.OwnValue parsed = TerlLookIds.parseOwn("look.windows.blur");
        assertNotNull(parsed);
        assertEquals(TerlSurface.WINDOWS, parsed.surface);
        assertEquals(TerlProperty.BLUR, parsed.property);
        assertNull(TerlLookIds.parseOwn("look.sheets.blur"));
        assertNull(TerlLookIds.parseOwn("look.corners"));
        assertEquals(TerlProperty.BLUR, TerlLookIds.parseCustom("look.custom.blur"));
    }

    @Test
    public void listenersHearTerlKeysOnly() {
        AtomicInteger heard = new AtomicInteger();
        TerlLookStore.Listener listener = heard::incrementAndGet;
        store.addListener(listener);
        backing.putInt("look.opacity", 3);
        assertEquals(0, heard.get());
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 4);
        store.pick(TerlLooks.SOLID, true);
        assertTrue(heard.get() >= 2);
        store.removeListener(listener);
        int after = heard.get();
        store.setCustomValue(TerlProperty.BLUR, 3);
        assertEquals(after, heard.get());
    }

    @Test
    public void v1LookKeysAreNeverTouched() {
        backing.putInt("look.opacity", 3);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 4);
        store.pick(TerlLooks.SOLID, true);
        store.setCornerRadiusDp(10);
        for (String key : backing.keys()) {
            if (!key.equals("look.opacity")) assertTrue(key, key.startsWith("terl.look."));
        }
        assertEquals(3, backing.getInt("look.opacity", -1));
    }

    @Test
    public void shippedLooksMatchV1Presets() {
        int lookOpacity = 0;
        for (SurfacePresets.Preset preset : SurfacePresets.presets()) {
            TerlLookSource.Look look = TerlLooks.shipped().find(preset.id);
            // Clear is Terl's own since 2026-12-09 (it wears what Liquid wore); v1's keeps its numbers.
            if (look == null || TerlLooks.CLEAR.equals(preset.id)) continue;
            lookOpacity++;
            assertEquals(preset.id, preset.values.get(
                LookGrid.key(LookGrid.Property.OPACITY, null, LookGrid.NO_PAGE)), look.opacity);
            Object stop = preset.values.get(
                LookGrid.key(LookGrid.Property.FROST, null, LookGrid.NO_PAGE));
            assertEquals(preset.id, FrostStops.blurDpFor((Integer) stop), look.blur);
            assertEquals(preset.id, preset.values.get(
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .KEY_FANCIER_GLASS_BEND), look.bendDp);
            assertEquals(preset.id, preset.values.get(
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .KEY_SURFACE_GLASS_SHINE), look.shine);
            assertEquals(preset.id, preset.values.get(
                LookGrid.key(LookGrid.Property.TINT, null, LookGrid.NO_PAGE)), look.tintPercent);
        }
        assertEquals("Frosted, Tinted and Solid", 3, lookOpacity);
    }

    @Test
    public void tintIsGlobalsAloneAndStartsOnAuto() {
        assertEquals(TerlLookStore.TINT_AUTO, store.tint());
        assertEquals(Arrays.asList(TerlLookStore.TINT_AUTO, TerlLookStore.TINT_PRIMARY,
            TerlLookStore.TINT_SECONDARY, TerlLookStore.TINT_TERTIARY), TerlLookStore.TINTS);
        store.setTint(TerlLookStore.TINT_TERTIARY);
        assertEquals(TerlLookStore.TINT_TERTIARY, store.tint());
        store.setTint("magenta");
        assertEquals(TerlLookStore.TINT_AUTO, store.tint());
        assertEquals("look.tint", TerlLookIds.TINT);
    }

    /** Auto mixes no accent into the glass; each of the wallpaper's colours mixes in the same amount. */
    @Test
    public void autoMixesNoAccentAndAColourMixesItsAmount() {
        assertEquals(0, TerlLookStore.tintAmountPercent(TerlLookStore.TINT_AUTO));
        assertEquals(0, TerlLookStore.tintAmountPercent("magenta"));
        for (String tint : Arrays.asList(TerlLookStore.TINT_PRIMARY, TerlLookStore.TINT_SECONDARY,
                TerlLookStore.TINT_TERTIARY)) {
            assertEquals(TerlLookStore.TINT_AMOUNT_PERCENT, TerlLookStore.tintAmountPercent(tint));
        }
        assertTrue(TerlLookStore.TINT_AMOUNT_PERCENT > 0);
    }

    /** A Physical that counts its writes, as the app's look grid keeps Depth and Shine. */
    private static final class CountingPhysical implements TerlLookStore.Physical {
        int edge = 25;
        @Override public int edgeWidth() { return edge; }
        @Override public void setEdgeWidth(int percent) { edge = percent; }
        int bend = com.termux.shared.termux.settings.preferences.GlassMaterial.REALISTIC_BEND_DP;
        int shine = 50;
        @Override public int bendDp() { return bend; }
        @Override public void setBendDp(int dp) { bend = dp; }
        @Override public int shine() { return shine; }
        @Override public void setShine(int value) { shine = value; }
    }

    /** ADR 0033: a pick of a shipped Look sets its preset's slab and light; Custom keeps them. */
    @Test
    public void aLookPickSetsItsPresetsDepthAndShine() {
        CountingPhysical physical = new CountingPhysical();
        TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore(),
            Collections.singletonList(TerlLooks.shipped()), physical);
        looks.pick(TerlLooks.PRISM, true);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.bendForDepth(100), physical.bend);
        assertEquals(100, physical.shine);
        assertEquals("the thickest slab's position", 99, looks.depth());
        assertEquals(100, looks.shine());
        looks.pick(TerlLooks.SOLID, true);
        assertEquals(0, physical.bend);
        assertEquals(30, physical.shine);
        looks.setDepth(37);
        looks.setShine(60);
        looks.pick(TerlLookStore.CUSTOM, true);
        assertEquals("Custom keeps the Depth in force", 37, looks.depth());
        assertEquals(60, looks.shine());
        looks.wear(TerlLooks.PRISM);
        assertEquals("wearing (Undo's way) leaves them to the step", 37, looks.depth());
    }

    /** Depth and Shine reach the store's listeners (the bar's restyle) once a write. */
    @Test
    public void depthAndShineTellTheListenersOnce() {
        MemoryLookStore backing = new MemoryLookStore();
        TerlLookStore looks = new StoredTerlLookStore(backing,
            Collections.singletonList(TerlLooks.shipped()), new CountingPhysical());
        AtomicInteger told = new AtomicInteger();
        looks.addListener(told::incrementAndGet);
        looks.setDepth(70);
        assertEquals(1, told.get());
        looks.setShine(20);
        assertEquals(2, told.get());
        assertEquals(70, looks.depth());
    }

    /** Under Auto the worn Look's own tint mix (Tinted's blend); a colour mixes the same blend. */
    @Test
    public void tintedMixesItsBlendUnderAuto() {
        store.pick(TerlLooks.TINTED, true);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.TINT_LOOK_PERCENT,
            store.tintAmountPercent());
        store.pick(TerlLooks.CLEAR, true);
        assertEquals(0, store.tintAmountPercent());
        store.setTint(TerlLookStore.TINT_SECONDARY);
        assertEquals(35, store.tintAmountPercent());
        assertEquals(com.termux.app.chrome.GlassLook.TINT_LOOK_PERCENT, TerlLookStore.TINT_AMOUNT_PERCENT);
    }

    /** The Looks once made from the wallpaper are gone: the filmstrip is the shipped Looks and Custom. */
    @Test
    public void theFilmstripIsTheShippedLooksAndCustom() {
        assertEquals(Arrays.asList(TerlLooks.CLEAR, TerlLooks.FROSTED, TerlLooks.TINTED, TerlLooks.SOLID,
            TerlLooks.PRISM, TerlLookStore.CUSTOM), store.lookIds());
        backing.putString(StoredTerlLookStore.PREFIX + "id", "wallpaper.calm");
        assertEquals("a stored wallpaper Look reads as the first", TerlLooks.CLEAR, store.look());
    }

    @Test
    public void aLookPickLeavesTintAndCornersAlone() {
        store.setTint(TerlLookStore.TINT_SECONDARY);
        store.setCornerRadiusDp(8);
        store.pick(TerlLooks.SOLID, true);
        assertEquals(TerlLookStore.TINT_SECONDARY, store.tint());
        assertEquals(8, store.cornerRadiusDp());
    }

    @Test
    public void wearingALookKeepsEveryOwnValue() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 33);
        store.wear(TerlLooks.SOLID);
        assertEquals(TerlLooks.SOLID, store.look());
        assertTrue(store.holdsOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
        assertEquals(33, store.value(TerlSurface.KEYBOARD, TerlProperty.OPACITY));
        store.wear("no-such-look");
        assertEquals(TerlLooks.SOLID, store.look());
    }

    /** #497: Custom's Tint starts as the first Look's blend and keeps within 0 to 100. */
    @Test
    public void customTintStartsAsTheFirstLooksBlendAndIsClamped() {
        TerlLookSource.Look first = TerlLooks.shipped().looks().get(0);
        assertEquals(first.tintPercent, store.customTint());
        store.setCustomTint(140);
        assertEquals(100, store.customTint());
        store.setCustomTint(-3);
        assertEquals(0, store.customTint());
        assertEquals("look.custom.tint", TerlLookIds.CUSTOM_TINT);
    }

    /** #497: Custom's Tint is the blend every glass mixes while Custom is worn, whatever the colour. */
    @Test
    public void customTintIsTheBlendWhileCustomIsWorn() {
        store.setCustomTint(35);
        store.pick(TerlLooks.CLEAR, true);
        assertEquals("a named Look mixes its own blend", 0, store.tintAmountPercent());
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(35, store.tintAmountPercent());
        store.setTint(TerlLookStore.TINT_SECONDARY);
        assertEquals("a colour takes Custom's amount under Custom", 35, store.tintAmountPercent());
        store.setCustomTint(0);
        assertEquals(0, store.tintAmountPercent());
    }

    /** #497: Custom away and back brings Opacity, Blur and Tint back exactly. */
    @Test
    public void customComesBackWholeAfterAnotherLook() {
        store.setCustomValue(TerlProperty.OPACITY, 34);
        store.setCustomValue(TerlProperty.BLUR, TerlBlurStops.blurDpOf(4));
        store.setCustomTint(35);
        store.pick(TerlLookStore.CUSTOM, true);
        store.pick(TerlLooks.TINTED, true);
        store.pick(TerlLookStore.CUSTOM, true);
        assertEquals(34, store.global(TerlProperty.OPACITY));
        assertEquals(TerlBlurStops.blurDpOf(4), store.global(TerlProperty.BLUR));
        assertEquals(35, store.tintAmountPercent());
    }

    /** #497: no Look pick, nor wearing one, ever writes Custom's numbers. */
    @Test
    public void applyingALookNeverChangesCustom() {
        store.setCustomValue(TerlProperty.OPACITY, 34);
        store.setCustomValue(TerlProperty.BLUR, TerlBlurStops.blurDpOf(4));
        store.setCustomTint(35);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        for (String id : store.lookIds()) {
            store.pick(id, true);
            store.wear(id);
            assertEquals(id, 34, store.customValue(TerlProperty.OPACITY));
            assertEquals(id, TerlBlurStops.blurDpOf(4), store.customValue(TerlProperty.BLUR));
            assertEquals(id, 35, store.customTint());
        }
    }

    /** A store that never held a Look wears Frosted; Liquid's id reads as Clear. */
    @Test
    public void aNewStoreWearsFrostedAndLiquidReadsAsClear() {
        MemoryLookStore backing = new MemoryLookStore();
        TerlLookStore looks = new StoredTerlLookStore(backing);
        assertEquals(TerlLooks.FROSTED, looks.look());
        backing.putString(StoredTerlLookStore.KEY_LOOK, TerlLooks.RETIRED_LIQUID);
        assertEquals(TerlLooks.CLEAR, looks.look());
        assertEquals(8, looks.global(TerlProperty.OPACITY));
    }

    /** The one-time step: an older install keeps Clear and takes its new slab and light; a new one is left to Frosted. */
    @Test
    public void olderInstallsAreBroughtToTheNewClearOnce() {
        MemoryLookStore backing = new MemoryLookStore();
        CountingPhysical physical = new CountingPhysical();
        physical.bend = StoredTerlLookStore.OLD_CLEAR_BEND_DP;
        physical.shine = StoredTerlLookStore.OLD_CLEAR_SHINE;
        StoredTerlLookStore.adoptLooks(backing, physical, false, true);
        TerlLookStore looks = new StoredTerlLookStore(backing, Collections.singletonList(TerlLooks.shipped()), physical);
        assertEquals("it wore Clear without storing it", TerlLooks.CLEAR, looks.look());
        assertEquals(90, looks.depth());
        assertEquals(85, looks.shine());
        // Once: a Depth set afterwards is not taken back.
        looks.setDepth(30);
        StoredTerlLookStore.adoptLooks(backing, physical, false, true);
        assertEquals(30, looks.depth());

        MemoryLookStore liquid = new MemoryLookStore();
        liquid.putString(StoredTerlLookStore.KEY_LOOK, TerlLooks.RETIRED_LIQUID);
        StoredTerlLookStore.adoptLooks(liquid, new CountingPhysical(), false, false);
        assertEquals(TerlLooks.CLEAR, new StoredTerlLookStore(liquid).look());

        MemoryLookStore tuned = new MemoryLookStore();
        tuned.putString(StoredTerlLookStore.KEY_LOOK, TerlLooks.CLEAR);
        CountingPhysical own = new CountingPhysical();
        own.bend = 12;
        own.shine = 70;
        StoredTerlLookStore.adoptLooks(tuned, own, false, false);
        assertEquals("a Depth the user set stays", 12, own.bend);
        assertEquals(70, own.shine);

        MemoryLookStore fresh = new MemoryLookStore();
        StoredTerlLookStore.adoptLooks(fresh, new CountingPhysical(), true, true);
        assertEquals(TerlLooks.FROSTED, new StoredTerlLookStore(fresh).look());
        MemoryLookStore frosted = new MemoryLookStore();
        frosted.putString(StoredTerlLookStore.KEY_LOOK, TerlLooks.FROSTED);
        StoredTerlLookStore.adoptLooks(frosted, new CountingPhysical(), false, false);
        assertEquals(TerlLooks.FROSTED, new StoredTerlLookStore(frosted).look());
    }

    /** Grain follows Blur until a stop is set; a shipped Look's pick puts it back. Edge width is clamped. */
    @Test
    public void grainFollowsBlurUntilSetAndEdgeWidthIsClamped() {
        TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
        looks.pick(TerlLooks.FROSTED, true);
        assertFalse(looks.grainSet());
        assertEquals(TerlBlurStops.stopOf(looks.global(TerlProperty.BLUR)), looks.grainStop());
        looks.setGrainStop(2);
        assertTrue(looks.grainSet());
        assertEquals(2, looks.grainStop());
        looks.pick(TerlLookStore.CUSTOM, true);
        assertEquals("Custom keeps it", 2, looks.grainStop());
        looks.pick(TerlLooks.SOLID, true);
        assertFalse(looks.grainSet());
        assertEquals(25, looks.edgeWidth());
        looks.setEdgeWidth(80);
        assertEquals(50, looks.edgeWidth());
        looks.setEdgeWidth(1);
        assertEquals(10, looks.edgeWidth());
    }

    /** An install that never ran Terl keeps its glass: nothing is stored and its slab and light stay. */
    @Test
    public void anInstallThatNeverRanTerlIsLeftAlone() {
        MemoryLookStore backing = new MemoryLookStore();
        CountingPhysical v1 = new CountingPhysical();
        v1.bend = StoredTerlLookStore.OLD_CLEAR_BEND_DP;
        v1.shine = StoredTerlLookStore.OLD_CLEAR_SHINE;
        StoredTerlLookStore.adoptLooks(backing, v1, false, false);
        assertEquals(StoredTerlLookStore.OLD_CLEAR_BEND_DP, v1.bend);
        assertEquals(StoredTerlLookStore.OLD_CLEAR_SHINE, v1.shine);
        assertFalse(backing.has(StoredTerlLookStore.KEY_LOOK));
        assertEquals("its first Terl start wears Frosted", TerlLooks.FROSTED, new StoredTerlLookStore(backing).look());
        // And the step does not come back once Terl is on.
        StoredTerlLookStore.adoptLooks(backing, v1, false, true);
        assertEquals(StoredTerlLookStore.OLD_CLEAR_BEND_DP, v1.bend);
    }
}
