package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Test;

import java.util.Collections;

/** Trmx's look as registry ids: set, follow and export, over the look store. */
public class TrmxLookSettingsAdapterTest {

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());
    private int redressed;
    private final SettingsRegistry registry = new SettingsRegistry(which -> {
        throw new AssertionError("a look id reads no registry store");
    }, Collections.emptyList(), Collections.singletonList(new TrmxLookSettingsAdapter(store, () -> redressed++)));

    @Test
    public void aBarsOwnOpacityIsSavedInTheStoreAndReadBack() {
        assertNotNull(registry.set("look.control-bar.opacity", "35").change());
        assertEquals(35, store.value(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY));
        assertTrue(store.holdsOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY));
        assertEquals("35", registry.get("look.control-bar.opacity"));
    }

    @Test
    public void aStepIsATenthOfTheRangeAndBlurMovesOneStopAtATime() {
        assertNotNull(registry.set("look.control-bar.opacity", "60").change());
        SettingsRegistry.Change clearer = registry.step("look.control-bar.opacity",
            SettingsRegistry.Direction.DOWN).change();
        assertNotNull(clearer);
        assertEquals("50", clearer.newValue);
        assertEquals(50, store.value(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY));

        int stop = com.termux.app.look.TrmxBlurStops.stopOf(12);
        assertNotNull(registry.set("look.keyboard.blur", String.valueOf(
            com.termux.app.look.TrmxBlurStops.blurDpOf(stop))).change());
        SettingsRegistry.Change blurrier = registry.step("look.keyboard.blur", SettingsRegistry.Direction.UP).change();
        assertNotNull(blurrier);
        int next = com.termux.app.look.TrmxBlurStops.blurDpOf(stop + 1);
        assertEquals(String.valueOf(next), blurrier.newValue);
        assertEquals(next, store.value(TrmxSurface.KEYBOARD, TrmxProperty.BLUR));

        int top = com.termux.app.look.TrmxBlurStops.blurDpOf(com.termux.app.look.TrmxBlurStops.COUNT - 1);
        assertNotNull(registry.set("look.keyboard.blur", String.valueOf(top)).change());
        assertNotNull(registry.previewStep("look.keyboard.blur", SettingsRegistry.Direction.UP).refusal());
    }

    @Test
    public void anOwnValueCanFollowTheLookAgain() {
        registry.set("look.keyboard.blur", "12");
        assertTrue(registry.canFollow("look.keyboard.blur"));
        assertNotNull(registry.set("look.keyboard.blur", "follow").change());
        assertFalse(store.holdsOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR));
        assertFalse(registry.canFollow("look.corners"));
    }

    @Test
    public void anExportCarriesOwnValuesAndFollowIsLeftOutOrWritten() {
        registry.set("look.windows.opacity", "20");
        String file = SettingsFile.export(registry);
        assertTrue(file, file.contains("look.windows.opacity = 20"));
        assertTrue(file, file.contains("look.keyboard.opacity = follow"));
    }

    @Test
    public void theLookCornersAndTintAreWrittenThroughTheStore() {
        assertNotNull(registry.set("look.corners", "12").change());
        assertEquals(12, store.cornerRadiusDp());
        assertNotNull(registry.set("look.tint", "secondary").change());
        assertEquals("secondary", store.tint());
        assertNotNull(registry.set("look.tint", "auto").change());
        assertEquals(TrmxLookStore.TINT_AUTO, store.tint());
        assertNotNull("no icon weight until its glyphs exist", registry.set("look.icon_weight", "bold").refusal());
        String look = store.lookIds().get(2);
        assertNotNull(registry.set("look", look).change());
        assertEquals(look, store.look());
        registry.set("look.custom.opacity", "44");
        assertEquals(44, store.customValue(TrmxProperty.OPACITY));
    }

    @Test
    public void aWrittenLookClearsOwnValuesAsAPickDoes() {
        registry.set("look.keyboard.opacity", "30");
        registry.set("look", store.lookIds().get(1));
        assertFalse(store.holdsOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY));
    }

    @Test
    public void aValueOutsideTheRangeOrTheChoicesIsRefusedAndSavesNothing() {
        assertEquals("look.control-bar.blur is 0–48",
            registry.set("look.control-bar.blur", "99").refusal().reason);
        assertNotNull(registry.set("look.tint", "pink").refusal());
        assertNotNull(registry.set("look", "nope").refusal());
        assertFalse(store.holdsOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR));
    }

    @Test
    public void surfacesThatAlwaysWearTheLookHoldNoOwnId() {
        assertNull(new TrmxLookSettingsAdapter(store, () -> { }).declaration("look.sheets.blur"));
        assertNull(new TrmxLookSettingsAdapter(store, () -> { }).declaration("look.dock.opacity"));
        assertTrue(TrmxLookSettingsAdapter.claims("look.keyboard.opacity"));
    }

    @Test
    public void copyAsConfigGivesAnEditModeControlItsLine() {
        registry.set("look.keyboard.opacity", "35");
        assertEquals("look.keyboard.opacity = 35", SettingsFile.line(registry, "look.keyboard.opacity"));
        assertEquals("look.windows.blur = follow", SettingsFile.line(registry, "look.windows.blur"));
    }

    /** Edit mode's Grain row copies this id: it follows Blur until set, and can go back. */
    @Test
    public void theGrainFollowsBlurUntilItIsSet() {
        assertNotNull(registry.set("look", "custom").change());
        assertNotNull(registry.set("look.custom.blur", "0").change());
        assertEquals("0", registry.get("look.film_grain"));
        assertEquals("look.film_grain = follow", SettingsFile.line(registry, "look.film_grain"));
        assertNotNull(registry.set("look.film_grain", "5").change());
        assertEquals(5, store.grainStop());
        assertEquals("look.film_grain = 5", SettingsFile.line(registry, "look.film_grain"));
        assertEquals("look.film_grain is 0–7", registry.set("look.film_grain", "8").refusal().reason);
        assertNotNull(registry.set("look.film_grain", "follow").change());
        assertFalse(store.grainSet());
    }

    /** Edit mode's Edge width row copies this id. */
    @Test
    public void theEdgeWidthIsSavedWhereTheGlassReadsItAndDrawnAtOnce() {
        assertNotNull(registry.set("look.edge_width", "40").change());
        assertEquals(40, store.edgeWidth());
        assertEquals("the look store does not watch this value: the write asks for the redraw", 1, redressed);
        assertEquals("look.edge_width = 40", SettingsFile.line(registry, "look.edge_width"));
        assertNotNull(registry.set("look.edge_width", "9").refusal());
    }
}
