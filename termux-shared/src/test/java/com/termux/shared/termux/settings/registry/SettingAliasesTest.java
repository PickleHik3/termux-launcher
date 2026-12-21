package com.termux.shared.termux.settings.registry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;

/** The retired ids that still read and write the setting they were folded into. */
public class SettingAliasesTest {

    private final InMemorySettingStore store = new InMemorySettingStore();
    private final SettingsRegistry registry = new SettingsRegistry(which -> store);

    @Test
    public void barReadingOffHidesStatusAndOnPutsItBackWhereItStood() {
        assertEquals("top", registry.set("bar.status_place", "top").change().newValue);
        assertEquals("true", registry.get("bar.reading"));

        SettingsRegistry.Change off = registry.set("bar.reading", "false").change();
        assertNotNull(off);
        assertEquals("true", off.oldValue);
        assertEquals("false", off.newValue);
        assertEquals("hidden", registry.get("bar.status_place"));
        assertEquals("false", registry.get("bar.reading"));

        registry.set("bar.reading", "true");
        assertEquals("top", registry.get("bar.status_place"));
        assertEquals("true", registry.get("bar.reading"));
    }

    @Test
    public void onAFreshInstallTheAliasFollowsTheOldSwitchAndLandsOnTop() {
        store.putBoolean(TERMUX_APP.KEY_TRMX_BAR_READING, false);
        assertEquals("false", registry.get("bar.reading"));
        registry.set("bar.reading", "true");
        assertEquals("top", registry.get("bar.status_place"));
    }

    @Test
    public void aTrmxConfLineAndConfigListStillReadIt() {
        SettingsFile.Applied applied = SettingsFile.apply("bar.reading = false", registry);
        assertTrue(applied.errors.toString(), applied.ok);
        assertEquals("hidden", registry.get("bar.status_place"));
        for (SettingsRegistry.Entry entry : registry.list()) {
            if (entry.declaration.id.equals("bar.reading")) assertEquals("false", entry.value);
        }
    }

    @Test
    public void anOldTrmxConfWithBarMarginAppliesAndSetsTheMargin() {
        SettingsFile.Applied applied = SettingsFile.apply("bar.margin = 14\ncutout.inset = 12", registry);
        assertTrue(applied.errors.toString(), applied.ok);
        assertEquals("14", registry.get("windows.gap"));
        assertEquals("14", registry.get("bar.margin"));
        // Retired: not listed, not exported.
        for (SettingsRegistry.Entry entry : registry.exportedForFile())
            assertTrue(!entry.declaration.id.equals("bar.margin"));
        for (SettingsRegistry.Entry entry : registry.list())
            assertTrue(!entry.declaration.id.equals("bar.margin"));
    }

    @Test
    public void anOldTrmxConfWithCarouselAppliesAsSlide() {
        SettingsFile.Applied applied = SettingsFile.apply("motion.page_transition = carousel\ncutout.inset = 12", registry);
        assertTrue(applied.errors.toString(), applied.ok);
        assertEquals("slide", registry.get("motion.page_transition"));
    }

    /** Slide only since #513: a config naming Depth, Fade or Stack applies, as Slide. */
    @Test
    public void anOldTrmxConfWithARetiredPageEffectAppliesAsSlide() {
        for (String effect : new String[] {"depth", "fade", "stack"}) {
            SettingsFile.Applied applied = SettingsFile.apply("motion.page_transition = " + effect, registry);
            assertTrue(effect + " " + applied.errors, applied.ok);
            assertEquals(effect, "slide", registry.get("motion.page_transition"));
        }
    }
}
