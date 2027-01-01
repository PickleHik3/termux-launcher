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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class StoredTrmxLookStoreTest {

    private final MemoryLookStore backing = new MemoryLookStore();
    private final TrmxLookStore store = new StoredTrmxLookStore(backing);

    @Test
    public void onlyBarKeyboardAndWindowsAcceptOwnValues() {
        for (TrmxSurface surface : TrmxSurface.values()) {
            for (TrmxProperty property : TrmxProperty.values()) {
                boolean accepted = store.setOwn(surface, property, 33);
                boolean should = surface == TrmxSurface.CONTROL_BAR
                    || surface == TrmxSurface.KEYBOARD || surface == TrmxSurface.WINDOWS;
                assertEquals(surface + " " + property, should, accepted);
                assertEquals(should, store.holdsOwn(surface, property));
            }
        }
    }

    @Test
    public void sheetsAndHomeWidgetsAlwaysWearTheLook() {
        assertFalse(store.setOwn(TrmxSurface.SHEETS, TrmxProperty.OPACITY, 5));
        assertFalse(store.setOwn(TrmxSurface.HOME_WIDGETS, TrmxProperty.BLUR, 5));
        store.pick(TrmxLooks.SOLID, true);
        assertEquals(100, store.value(TrmxSurface.SHEETS, TrmxProperty.OPACITY));
        assertEquals(100, store.value(TrmxSurface.HOME_WIDGETS, TrmxProperty.OPACITY));
        assertTrue(backing.keys().isEmpty() || !backing.keys().contains("terl.look.own.sheets.opacity"));
    }

    @Test
    public void anOwnValueWinsAndFollowGlobalClearsIt() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 80);
        assertEquals(80, store.value(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
        assertEquals(60, store.value(TrmxSurface.WINDOWS, TrmxProperty.OPACITY));
        store.followGlobal(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY);
        assertFalse(store.holdsOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
        assertEquals(60, store.value(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
    }

    @Test
    public void ownValuesAreClamped() {
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.OPACITY, 250);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR, -3);
        assertEquals(100, store.value(TrmxSurface.WINDOWS, TrmxProperty.OPACITY));
        assertEquals(0, store.value(TrmxSurface.WINDOWS, TrmxProperty.BLUR));
        store.setCustomValue(TrmxProperty.BLUR, 99);
        // Past the last stop: the last stop.
        assertEquals(TrmxBlurStops.blurDpOf(TrmxBlurStops.COUNT - 1), store.customValue(TrmxProperty.BLUR));
    }

    @Test
    public void blurIsWrittenOnItsNearestStop() {
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 30);
        assertEquals(31, store.value(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR));
        store.setCustomValue(TrmxProperty.BLUR, 13);
        assertEquals(12, store.customValue(TrmxProperty.BLUR));
        // Opacity has no stops.
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 33);
        assertEquals(33, store.value(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY));
    }

    @Test
    public void aBlurStoredBeforeTheStopsReadsAsItsNearestStop() {
        // An install that kept any number of dp: it reads as the stop nearest it, no more than one
        // stop from what it showed, and the stored number is left as it is.
        for (int dp = TrmxProperty.BLUR.min; dp <= TrmxProperty.BLUR.max; dp++) {
            backing.putInt(StoredTrmxLookStore.PREFIX + "own.keyboard.blur", dp);
            backing.putInt(StoredTrmxLookStore.PREFIX + "custom.blur", dp);
            store.pick(TrmxLookStore.CUSTOM, true);
            backing.putInt(StoredTrmxLookStore.PREFIX + "own.keyboard.blur", dp);
            int seen = store.value(TrmxSurface.KEYBOARD, TrmxProperty.BLUR);
            assertEquals(TrmxBlurStops.snap(dp), seen);
            assertEquals(TrmxBlurStops.snap(dp), store.global(TrmxProperty.BLUR));
            // Never more than one stop from what it showed (TrmxBlurStopsTest holds the nearness).
            assertEquals(TrmxBlurStops.stopOf(dp), TrmxBlurStops.stopOf(seen));
            assertEquals(dp, backing.getInt(StoredTrmxLookStore.PREFIX + "own.keyboard.blur", -1));
        }
    }

    @Test
    public void everyShippedLookSitsOnAStop() {
        for (TrmxLookSource.Look look : TrmxLooks.shipped().looks()) {
            assertEquals(look.id, TrmxBlurStops.snap(look.blur), look.blur);
        }
    }

    @Test
    public void customStartsWithTheFirstLooksNumbers() {
        TrmxLookSource.Look first = TrmxLooks.shipped().looks().get(0);
        assertEquals(first.opacity, store.customValue(TrmxProperty.OPACITY));
        assertEquals(first.blur, store.customValue(TrmxProperty.BLUR));
    }

    @Test
    public void editingCustomWhileAnotherLookIsWornDoesNotChangeTheLook() {
        store.pick(TrmxLooks.SOLID, true);
        store.setCustomValue(TrmxProperty.OPACITY, 5);
        assertEquals(100, store.global(TrmxProperty.OPACITY));
        assertEquals(TrmxLooks.SOLID, store.look());
    }

    @Test
    public void aPickReportsOwnValuesAndClearsNothingUntilConfirmed() {
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 30);
        store.setOwn(TrmxSurface.WINDOWS, TrmxProperty.OPACITY, 55);
        String before = store.look();

        TrmxLookStore.Pick asked = store.pick(TrmxLooks.SOLID, false);
        assertFalse(asked.applied);
        assertEquals(2, asked.clears.size());
        assertEquals("look.control-bar.blur", asked.clears.get(0).id());
        assertEquals(31, asked.clears.get(0).value);
        assertEquals("look.windows.opacity", asked.clears.get(1).id());
        assertEquals(before, store.look());
        assertTrue(store.holdsOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR));

        TrmxLookStore.Pick done = store.pick(TrmxLooks.SOLID, true);
        assertTrue(done.applied);
        assertEquals(2, done.clears.size());
        assertEquals(TrmxLooks.SOLID, store.look());
        assertTrue(store.ownValues().isEmpty());
    }

    @Test
    public void everyLookPickReportsIncludingCustom() {
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 9);
        TrmxLookStore.Pick asked = store.pick(TrmxLookStore.CUSTOM, false);
        assertFalse(asked.applied);
        assertEquals(1, asked.clears.size());
    }

    @Test
    public void aPickWithNoOwnValuesAppliesWithoutAsking() {
        TrmxLookStore.Pick pick = store.pick(TrmxLooks.PRISM, false);
        assertTrue(pick.applied);
        assertTrue(pick.clears.isEmpty());
        assertEquals(TrmxLooks.PRISM, store.look());
    }

    @Test
    public void anUnknownLookChangesNothing() {
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 9);
        TrmxLookStore.Pick pick = store.pick("nope", true);
        assertFalse(pick.applied);
        assertTrue(pick.clears.isEmpty());
        assertTrue(store.holdsOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR));
    }

    @Test
    public void lookIdsEndWithCustomAndTakeMoreSources() {
        TrmxLookSource wallpaper = () -> Collections.singletonList(
            new TrmxLookSource.Look("wall-1", 33, 14));
        TrmxLookStore extended = new StoredTrmxLookStore(new MemoryLookStore(),
            Arrays.asList(TrmxLooks.shipped(), wallpaper));
        assertEquals("wall-1", extended.lookIds().get(extended.lookIds().size() - 2));
        assertEquals(TrmxLookStore.CUSTOM, extended.lookIds().get(extended.lookIds().size() - 1));
        extended.pick("wall-1", true);
        assertEquals(33, extended.global(TrmxProperty.OPACITY));
    }

    @Test
    public void aStoredLookThatIsGoneFallsBackToTheFirst() {
        backing.putString(StoredTrmxLookStore.KEY_LOOK, "wall-1");
        assertEquals(store.lookIds().get(0), store.look());
    }

    @Test
    public void cornersAreGlobalsAloneAndClamped() {
        assertEquals(StoredTrmxLookStore.DEFAULT_CORNER_DP, store.cornerRadiusDp());
        store.setCornerRadiusDp(18);
        assertEquals(18, store.cornerRadiusDp());
        store.setCornerRadiusDp(-5);
        assertEquals(0, store.cornerRadiusDp());
        store.pick(TrmxLooks.SOLID, true);
        assertEquals(0, store.cornerRadiusDp());
    }

    @Test
    public void settingIdsRoundTrip() {
        assertEquals("look.keyboard.opacity", TrmxLookIds.of(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
        TrmxLookStore.OwnValue parsed = TrmxLookIds.parseOwn("look.windows.blur");
        assertNotNull(parsed);
        assertEquals(TrmxSurface.WINDOWS, parsed.surface);
        assertEquals(TrmxProperty.BLUR, parsed.property);
        assertNull(TrmxLookIds.parseOwn("look.sheets.blur"));
        assertNull(TrmxLookIds.parseOwn("look.corners"));
        assertEquals(TrmxProperty.BLUR, TrmxLookIds.parseCustom("look.custom.blur"));
    }

    @Test
    public void listenersHearTrmxKeysOnly() {
        AtomicInteger heard = new AtomicInteger();
        TrmxLookStore.Listener listener = heard::incrementAndGet;
        store.addListener(listener);
        backing.putInt("look.opacity", 3);
        assertEquals(0, heard.get());
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 4);
        store.pick(TrmxLooks.SOLID, true);
        assertTrue(heard.get() >= 2);
        store.removeListener(listener);
        int after = heard.get();
        store.setCustomValue(TrmxProperty.BLUR, 3);
        assertEquals(after, heard.get());
    }

    @Test
    public void v1LookKeysAreNeverTouched() {
        backing.putInt("look.opacity", 3);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 4);
        store.pick(TrmxLooks.SOLID, true);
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
            TrmxLookSource.Look look = TrmxLooks.shipped().find(preset.id);
            // Clear is Trmx's own since 2026-12-09 (it wears what Liquid wore); v1's keeps its numbers.
            if (look == null || TrmxLooks.CLEAR.equals(preset.id)) continue;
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
        assertEquals(TrmxLookStore.TINT_AUTO, store.tint());
        assertEquals(Arrays.asList(TrmxLookStore.TINT_AUTO, TrmxLookStore.TINT_PRIMARY,
            TrmxLookStore.TINT_SECONDARY, TrmxLookStore.TINT_TERTIARY), TrmxLookStore.TINTS);
        store.setTint(TrmxLookStore.TINT_TERTIARY);
        assertEquals(TrmxLookStore.TINT_TERTIARY, store.tint());
        store.setTint("magenta");
        assertEquals(TrmxLookStore.TINT_AUTO, store.tint());
        assertEquals("look.tint", TrmxLookIds.TINT);
    }

    /** Auto mixes no accent into the glass; each of the wallpaper's colours mixes in the same amount. */
    @Test
    public void autoMixesNoAccentAndAColourMixesItsAmount() {
        assertEquals(0, TrmxLookStore.tintAmountPercent(TrmxLookStore.TINT_AUTO));
        assertEquals(0, TrmxLookStore.tintAmountPercent("magenta"));
        for (String tint : Arrays.asList(TrmxLookStore.TINT_PRIMARY, TrmxLookStore.TINT_SECONDARY,
                TrmxLookStore.TINT_TERTIARY)) {
            assertEquals(TrmxLookStore.TINT_AMOUNT_PERCENT, TrmxLookStore.tintAmountPercent(tint));
        }
        assertTrue(TrmxLookStore.TINT_AMOUNT_PERCENT > 0);
    }

    /** A Physical that counts its writes, as the app's look grid keeps Depth and Shine. */
    private static final class CountingPhysical implements TrmxLookStore.Physical {
        int edge = 25;
        @Override public int edgeWidth() { return edge; }
        @Override public void setEdgeWidth(int percent) { edge = percent; }
        int bend = com.termux.shared.termux.settings.preferences.GlassMaterial.REALISTIC_BEND_DP;
        int shine = 50;
        @Override public int bendDp() { return bend; }
        @Override public void setBendDp(int dp) { bend = dp; }
        @Override public int shine() { return shine; }
        @Override public void setShine(int value) { shine = value; }
        @Override public boolean keeps(String key) { return false; }
    }

    /** As the app keeps the three: in the same store, under keys that are not the Look's own. */
    private static final class OutsidePhysical implements TrmxLookStore.Physical {
        final MemoryLookStore backing;

        OutsidePhysical(MemoryLookStore backing) {
            this.backing = backing;
        }

        @Override public int bendDp() { return backing.getInt("outside.bend", 0); }
        @Override public void setBendDp(int dp) { backing.putInt("outside.bend", dp); }
        @Override public int shine() { return backing.getInt("outside.shine", 0); }
        @Override public void setShine(int value) { backing.putInt("outside.shine", value); }
        @Override public int edgeWidth() { return backing.getInt("outside.edge", 0); }
        @Override public void setEdgeWidth(int percent) { backing.putInt("outside.edge", percent); }
        @Override public boolean keeps(String key) { return key.startsWith("outside."); }
    }

    /** ADR 0033: a pick of a shipped Look sets its preset's slab and light; Custom keeps them. */
    @Test
    public void aLookPickSetsItsPresetsDepthShineAndEdgeWidth() {
        CountingPhysical physical = new CountingPhysical();
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore(),
            Collections.singletonList(TrmxLooks.shipped()), physical);
        looks.pick(TrmxLooks.PRISM, true);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.bendForDepth(100), physical.bend);
        assertEquals(80, physical.shine);
        assertEquals(40, physical.edge);
        assertEquals("the thickest slab's position", 99, looks.depth());
        assertEquals(80, looks.shine());
        looks.pick(TrmxLooks.SOLID, true);
        assertEquals(0, physical.bend);
        assertEquals(30, physical.shine);
        assertEquals("a preset with no edge width of its own wears the default", 25, physical.edge);
        looks.setDepth(37);
        looks.setShine(60);
        looks.pick(TrmxLookStore.CUSTOM, true);
        assertEquals("Custom keeps the Depth in force", 37, looks.depth());
        assertEquals(60, looks.shine());
        looks.wear(TrmxLooks.PRISM);
        assertEquals("wearing (Undo's way) leaves them to the step", 37, looks.depth());
    }

    /** Depth, Shine, Edge width and a whole Look each reach the listeners (the bar's restyle) once, all of it in place. */
    @Test
    public void everyChangeTellsTheListenersOnce() {
        MemoryLookStore backing = new MemoryLookStore();
        TrmxLookStore looks = new StoredTrmxLookStore(backing,
            Collections.singletonList(TrmxLooks.shipped()), new OutsidePhysical(backing));
        List<String> told = new ArrayList<>();
        looks.addListener(() -> told.add(looks.look() + " " + looks.depth() + " " + looks.shine() + " " + looks.edgeWidth()));
        looks.setDepth(70);
        looks.setShine(20);
        looks.setEdgeWidth(40);
        looks.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 3);
        told.clear();
        looks.setDepth(37);
        looks.setShine(60);
        looks.setEdgeWidth(30);
        looks.pick(TrmxLooks.PRISM, true);
        assertEquals(Arrays.asList("frost 37 20 40", "frost 37 60 40", "frost 37 60 30", "prism 99 80 40"), told);
    }

    /** Another door writes the thickness alone, as {@code launcherctl look set depth} does: the screen hears that too. */
    @Test
    public void aNumberWrittenPastTheStoreIsHeard() {
        MemoryLookStore backing = new MemoryLookStore();
        OutsidePhysical outside = new OutsidePhysical(backing);
        TrmxLookStore looks = new StoredTrmxLookStore(backing, Collections.singletonList(TrmxLooks.shipped()), outside);
        AtomicInteger told = new AtomicInteger();
        looks.addListener(told::incrementAndGet);
        outside.setBendDp(9);
        outside.setShine(30);
        outside.setEdgeWidth(20);
        assertEquals(3, told.get());
        backing.putInt("something.else", 1);
        assertEquals(3, told.get());
    }

    /** The Assistant and launcherctl pick through a store of their own: the screen's tells once, when the whole Look is in place. */
    @Test
    public void aLookPickedElsewhereIsToldOnce() {
        MemoryLookStore backing = new MemoryLookStore();
        List<Runnable> later = new ArrayList<>();
        TrmxLookStore screen = new StoredTrmxLookStore(backing, Collections.singletonList(TrmxLooks.shipped()),
            new OutsidePhysical(backing), later::add);
        TrmxLookStore elsewhere = new StoredTrmxLookStore(backing, Collections.singletonList(TrmxLooks.shipped()),
            new OutsidePhysical(backing));
        List<String> told = new ArrayList<>();
        screen.addListener(() -> told.add(screen.look() + " " + screen.depth() + " " + screen.shine() + " " + screen.edgeWidth()));
        elsewhere.pick(TrmxLooks.PRISM, true);
        later.forEach(Runnable::run);
        assertEquals(Collections.singletonList("prism 99 80 40"), told);
        later.clear();
        told.clear();
        elsewhere.setShine(20);
        elsewhere.setEdgeWidth(30);
        later.forEach(Runnable::run);
        assertEquals(Collections.singletonList("prism 99 20 30"), told);
    }

    /** Under Auto the worn Look's own tint mix (Tinted's blend); a colour mixes the same blend. */
    @Test
    public void tintedMixesItsBlendUnderAuto() {
        store.pick(TrmxLooks.TINTED, true);
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.TINT_LOOK_PERCENT,
            store.tintAmountPercent());
        store.pick(TrmxLooks.CLEAR, true);
        assertEquals(0, store.tintAmountPercent());
        store.setTint(TrmxLookStore.TINT_SECONDARY);
        assertEquals(35, store.tintAmountPercent());
        assertEquals(com.termux.app.chrome.GlassLook.TINT_LOOK_PERCENT, TrmxLookStore.TINT_AMOUNT_PERCENT);
    }

    /** The Looks once made from the wallpaper are gone: the filmstrip is the shipped Looks and Custom. */
    @Test
    public void theFilmstripIsTheShippedLooksAndCustom() {
        assertEquals(Arrays.asList(TrmxLooks.CLEAR, TrmxLooks.FROSTED, TrmxLooks.TINTED, TrmxLooks.SOLID,
            TrmxLooks.PRISM, TrmxLookStore.CUSTOM), store.lookIds());
        backing.putString(StoredTrmxLookStore.PREFIX + "id", "wallpaper.calm");
        assertEquals("a stored wallpaper Look reads as the first", TrmxLooks.CLEAR, store.look());
        backing.putString(StoredTrmxLookStore.PREFIX + "id", "quiet");
        assertEquals("the retired Minimal was opaque, and stays so", TrmxLooks.SOLID, store.look());
    }

    @Test
    public void aLookPickLeavesTintAndCornersAlone() {
        store.setTint(TrmxLookStore.TINT_SECONDARY);
        store.setCornerRadiusDp(8);
        store.pick(TrmxLooks.SOLID, true);
        assertEquals(TrmxLookStore.TINT_SECONDARY, store.tint());
        assertEquals(8, store.cornerRadiusDp());
    }

    @Test
    public void wearingALookKeepsEveryOwnValue() {
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 33);
        store.wear(TrmxLooks.SOLID);
        assertEquals(TrmxLooks.SOLID, store.look());
        assertTrue(store.holdsOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
        assertEquals(33, store.value(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
        store.wear("no-such-look");
        assertEquals(TrmxLooks.SOLID, store.look());
    }

    /** #497: Custom's Tint starts as the first Look's blend and keeps within 0 to 100. */
    @Test
    public void customTintStartsAsTheFirstLooksBlendAndIsClamped() {
        TrmxLookSource.Look first = TrmxLooks.shipped().looks().get(0);
        assertEquals(first.tintPercent, store.customTint());
        store.setCustomTint(140);
        assertEquals(100, store.customTint());
        store.setCustomTint(-3);
        assertEquals(0, store.customTint());
        assertEquals("look.custom.tint", TrmxLookIds.CUSTOM_TINT);
    }

    /** #497: Custom's Tint is the blend every glass mixes while Custom is worn, whatever the colour. */
    @Test
    public void customTintIsTheBlendWhileCustomIsWorn() {
        store.setCustomTint(35);
        store.pick(TrmxLooks.CLEAR, true);
        assertEquals("a named Look mixes its own blend", 0, store.tintAmountPercent());
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(35, store.tintAmountPercent());
        store.setTint(TrmxLookStore.TINT_SECONDARY);
        assertEquals("a colour takes Custom's amount under Custom", 35, store.tintAmountPercent());
        store.setCustomTint(0);
        assertEquals(0, store.tintAmountPercent());
    }

    /** #497: Custom away and back brings Opacity, Blur and Tint back exactly. */
    @Test
    public void customComesBackWholeAfterAnotherLook() {
        store.setCustomValue(TrmxProperty.OPACITY, 34);
        store.setCustomValue(TrmxProperty.BLUR, TrmxBlurStops.blurDpOf(4));
        store.setCustomTint(35);
        store.pick(TrmxLookStore.CUSTOM, true);
        store.pick(TrmxLooks.TINTED, true);
        store.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(34, store.global(TrmxProperty.OPACITY));
        assertEquals(TrmxBlurStops.blurDpOf(4), store.global(TrmxProperty.BLUR));
        assertEquals(35, store.tintAmountPercent());
    }

    /** #497: no Look pick, nor wearing one, ever writes Custom's numbers. */
    @Test
    public void applyingALookNeverChangesCustom() {
        store.setCustomValue(TrmxProperty.OPACITY, 34);
        store.setCustomValue(TrmxProperty.BLUR, TrmxBlurStops.blurDpOf(4));
        store.setCustomTint(35);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 80);
        for (String id : store.lookIds()) {
            store.pick(id, true);
            store.wear(id);
            assertEquals(id, 34, store.customValue(TrmxProperty.OPACITY));
            assertEquals(id, TrmxBlurStops.blurDpOf(4), store.customValue(TrmxProperty.BLUR));
            assertEquals(id, 35, store.customTint());
        }
    }

    /** A store that never held a Look wears Frosted; Liquid's id reads as Clear. */
    @Test
    public void aNewStoreWearsFrostedAndLiquidReadsAsClear() {
        MemoryLookStore backing = new MemoryLookStore();
        TrmxLookStore looks = new StoredTrmxLookStore(backing);
        assertEquals(TrmxLooks.FROSTED, looks.look());
        backing.putString(StoredTrmxLookStore.KEY_LOOK, TrmxLooks.RETIRED_LIQUID);
        assertEquals(TrmxLooks.CLEAR, looks.look());
        assertEquals(8, looks.global(TrmxProperty.OPACITY));
    }

    /** The one-time step: an older install keeps Clear and takes its new slab and light; a new one is left to Frosted. */
    @Test
    public void olderInstallsAreBroughtToTheNewClearOnce() {
        MemoryLookStore backing = new MemoryLookStore();
        CountingPhysical physical = new CountingPhysical();
        physical.bend = StoredTrmxLookStore.OLD_CLEAR_BEND_DP;
        physical.shine = StoredTrmxLookStore.OLD_CLEAR_SHINE;
        StoredTrmxLookStore.adoptLooks(backing, physical, false);
        TrmxLookStore looks = new StoredTrmxLookStore(backing, Collections.singletonList(TrmxLooks.shipped()), physical);
        assertEquals("it wore Clear without storing it", TrmxLooks.CLEAR, looks.look());
        assertEquals("today's Clear", TrmxLooks.CLEAR_DEPTH, looks.depth());
        assertEquals(TrmxLooks.CLEAR_SHINE, looks.shine());
        // Once: a Depth set afterwards is not taken back.
        looks.setDepth(30);
        StoredTrmxLookStore.adoptLooks(backing, physical, false);
        assertEquals(30, looks.depth());

        MemoryLookStore liquid = new MemoryLookStore();
        liquid.putString(StoredTrmxLookStore.KEY_LOOK, TrmxLooks.RETIRED_LIQUID);
        StoredTrmxLookStore.adoptLooks(liquid, new CountingPhysical(), false);
        assertEquals(TrmxLooks.CLEAR, new StoredTrmxLookStore(liquid).look());

        MemoryLookStore tuned = new MemoryLookStore();
        tuned.putString(StoredTrmxLookStore.KEY_LOOK, TrmxLooks.CLEAR);
        CountingPhysical own = new CountingPhysical();
        own.bend = 12;
        own.shine = 70;
        StoredTrmxLookStore.adoptLooks(tuned, own, false);
        assertEquals("a Depth the user set stays", 12, own.bend);
        assertEquals(70, own.shine);

        MemoryLookStore fresh = new MemoryLookStore();
        StoredTrmxLookStore.adoptLooks(fresh, new CountingPhysical(), true);
        assertEquals(TrmxLooks.FROSTED, new StoredTrmxLookStore(fresh).look());
        MemoryLookStore frosted = new MemoryLookStore();
        frosted.putString(StoredTrmxLookStore.KEY_LOOK, TrmxLooks.FROSTED);
        StoredTrmxLookStore.adoptLooks(frosted, new CountingPhysical(), false);
        assertEquals(TrmxLooks.FROSTED, new StoredTrmxLookStore(frosted).look());
    }

    /** Grain follows Blur until a stop is set; a shipped Look's pick puts it back. Edge width is clamped. */
    @Test
    public void grainFollowsBlurUntilSetAndEdgeWidthIsClamped() {
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        looks.pick(TrmxLooks.FROSTED, true);
        assertFalse(looks.grainSet());
        assertEquals(TrmxBlurStops.stopOf(looks.global(TrmxProperty.BLUR)), looks.grainStop());
        looks.setGrainStop(2);
        assertTrue(looks.grainSet());
        assertEquals(2, looks.grainStop());
        looks.pick(TrmxLookStore.CUSTOM, true);
        assertEquals("Custom keeps it", 2, looks.grainStop());
        looks.pick(TrmxLooks.SOLID, true);
        assertFalse(looks.grainSet());
        assertEquals(25, looks.edgeWidth());
        looks.setEdgeWidth(80);
        assertEquals(50, looks.edgeWidth());
        looks.setEdgeWidth(1);
        assertEquals(10, looks.edgeWidth());
    }

    /**
     * Android's High contrast text wears Thicker glass (#518) without writing the switch: the
     * user's own value stays, and turning Android's setting off brings back exactly theirs.
     */
    @Test
    public void androidsHighContrastTextWearsThickerGlassWithoutWritingTheSwitch() {
        assertEquals(0, store.floorShare());
        com.termux.app.chrome.AndroidReading.setForTest(true);
        try {
            assertTrue(store.floorShare() > 0);
            assertFalse(store.readableGlass());
        } finally {
            com.termux.app.chrome.AndroidReading.setForTest(false);
        }
        assertEquals(0, store.floorShare());
    }
}
