package com.termux.app.settings;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.chrome.SheetLook;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.settings.EffectsPreset.Effect;
import com.termux.app.settings.EffectsPreset.Level;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The Effects presets name where the switches stand, move them, and never keep the user out of one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EffectsPresetTest {

    private static final String IDLE = SettingDeclarations.REDUCE_IDLE.id;
    private static final String REFRACTION = SettingDeclarations.GLASS_REFRACTION.id;
    private static final String LIVE_BLUR = LiveBlurSettingAdapter.ID;

    private TermuxAppSharedPreferences preferences;
    private EffectsPreset effects;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication().getApplicationContext();
        SharedPreferences store = context.getSharedPreferences("effects-preset-test", Context.MODE_PRIVATE);
        store.edit().clear().commit();
        preferences = new TermuxAppSharedPreferences(context, store, null);
        effects = phone(4, true);
    }

    private EffectsPreset phone(long gib, boolean glass) {
        return new EffectsPreset(preferences,
            LiveBlurSettingAdapter.over(preferences, gib << 30, false), glass);
    }

    /** As every door does it: through the registry. */
    private void flip(String id, boolean on) {
        com.termux.shared.termux.settings.registry.SettingStore store =
            LauncherSettings.preferencesStore(preferences.getSharedPreferences());
        SettingsRegistry registry = new SettingsRegistry(which -> store, SettingDeclarations.ALL,
            java.util.Collections.singletonList(new LiveBlurSettingAdapter(
                LiveBlurSettingAdapter.over(preferences, 4L << 30, false))), null, new ChangedByHand(() -> effects, () -> true));
        assertNull(registry.set(id, String.valueOf(on)).refusal());
        assertEquals("what Settings shows", isOn(id), Boolean.parseBoolean(registry.shown(id)));
    }

    private boolean isOn(String id) {
        return id.equals(IDLE) ? preferences.isLazyModeEnabled()
            : id.equals(REFRACTION) ? effects.isRefractionOn() : effects.isLiveBlurOn();
    }

    // ------------------------------------------------------------------------------- the table

    /** What the presets leave alone, and why: a new setting goes here or gets a line in Effect. */
    private static final Set<String> NOT_AN_EFFECT = new HashSet<>(Arrays.asList(
        // How fast and which way things move, which cost the same.
        "motion.animation_speed",
        // Off until asked for, and asked for in edit mode beside what they belong to.
        "motion.idle_animations", "motion.idle_tear_rate",
        // How the terminal effect looks once it is on.
        "terminal.effect_strength", "terminal.effect_curve", "terminal.effect_composite",
        // Where it is worn, not whether.
        "terminal.effect_assistant"));

    @Test
    public void everyGlassBatteryAndMotionSettingIsInThePresetsOrLeftOutOnPurpose() {
        Set<String> inPresets = new HashSet<>();
        for (Effect effect : Effect.values()) inPresets.add(effect.settingId);
        List<String> unsorted = new ArrayList<>();
        for (SettingDeclaration each : SettingDeclarations.ALL) {
            boolean costs = each.id.startsWith("glass.") || each.id.startsWith("battery.")
                || each.id.startsWith("motion.") || each.id.startsWith("terminal.effect");
            if (costs && !inPresets.contains(each.id) && !NOT_AN_EFFECT.contains(each.id))
                unsorted.add(each.id);
        }
        assertEquals("give each a line in EffectsPreset.Effect, or say here why not",
            new ArrayList<>(), unsorted);
    }

    // ----------------------------------------------------------------------- picking and naming

    @Test
    public void aNewInstallIsNamedByWhatItsPhoneStartsOn() {
        assertEquals(Level.BALANCED, phone(4, true).level());
        assertEquals(Level.FULL, phone(12, true).level());
        assertEquals("no Live blur there, so nothing past Balanced", Level.BALANCED, phone(12, false).level());
        assertFalse(phone(12, false).offers(Level.FULL));
    }

    @Test
    public void eachPresetReadsBackAsItselfFromAnyOther() {
        for (Level from : Level.values()) {
            for (Level to : Level.values()) {
                effects.pick(from);
                effects.pick(to);
                assertEquals(from + " to " + to, to, effects.level());
                assertEquals(to == Level.LOW_MEMORY, preferences.isLazyModeEnabled());
                assertEquals(to != Level.LOW_MEMORY, effects.isRefractionOn());
                assertEquals(to == Level.FULL, effects.isLiveBlurOn());
                assertEquals(to != Level.LOW_MEMORY, preferences.isWallpaperParallaxEnabled());
            }
        }
    }

    /** A later default must not move someone off the preset they picked. */
    @Test
    public void aPickedPresetIsStoredEvenWhereTheDefaultSaysTheSame() {
        effects.pick(Level.BALANCED);
        assertEquals(Boolean.FALSE, preferences.getLiveBlurStored());
        assertEquals(Level.BALANCED, phone(12, true).level());
    }

    @Test
    public void lowMemorySwitchesOffTheCostliestEffects() {
        preferences.setTerminalCursorTrailEnabled(true);
        preferences.setTerminalRetroEffect("crt");
        preferences.setSurfaceGlassMotion(TERMUX_APP.GLASS_MOTION_MIST);

        effects.pick(Level.LOW_MEMORY);

        assertEquals(TERMUX_APP.SURFACE_MATERIAL_FROST,
            preferences.getSurfaceMaterial(TermuxAppSharedPreferences.terminalPageId()));
        assertEquals(100, preferences.getTerminalBackgroundOpacity());
        assertFalse(preferences.isTerminalCursorTrailEnabled());
        assertEquals("none", preferences.getTerminalRetroEffect());
        assertEquals(TERMUX_APP.GLASS_MOTION_CLASSIC, preferences.getSurfaceGlassMotion());
        assertFalse(preferences.isWallpaperParallaxEnabled());
        // The other surfaces keep the Look's opacity.
        assertEquals(60, preferences.getSurfaceGlobalValue(SurfaceProperty.OPACITY));
        assertTrue(preferences.isSurfaceInheriting(SurfaceSlot.DOCK, SurfaceProperty.OPACITY));
    }

    // ----------------------------------------------------------------------- switches by hand

    @Test
    public void aGlassSwitchTurnedOnUnderLowMemoryWorksAndTakesTheNameWithIt() {
        effects.pick(Level.LOW_MEMORY);
        flip(REFRACTION, true);
        assertTrue(effects.isRefractionOn());
        assertFalse(preferences.isLazyModeEnabled());
        assertFalse("nobody asked for Live blur", effects.isLiveBlurOn());
        assertNull(effects.level());

        effects.pick(Level.LOW_MEMORY);
        flip(LIVE_BLUR, true);
        assertTrue(effects.isLiveBlurOn());
        assertTrue("it needs the glass", effects.isRefractionOn());
        assertFalse(preferences.isLazyModeEnabled());
        assertFalse("and nothing keeps it from following", preferences.isLowMemoryPresetEnabled());
    }

    @Test
    public void theNameFollowsASwitchThereAndBack() {
        effects.pick(Level.BALANCED);
        flip(LIVE_BLUR, true);
        assertEquals(Level.FULL, effects.level());
        flip(REFRACTION, false);
        assertNull(effects.level());
        flip(REFRACTION, true);
        assertEquals(Level.FULL, effects.level());
        flip(IDLE, true);
        assertNull(effects.level());
        assertFalse(effects.isRefractionOn() || effects.isLiveBlurOn());
        flip(IDLE, false);
        assertEquals("both come back with it", Level.FULL, effects.level());
    }

    @Test
    public void aGlassSwitchTurnedOnWhileIdleIsReducedLeavesTheOtherAsItRead() {
        effects.pick(Level.FULL);
        flip(IDLE, true);
        flip(REFRACTION, true);
        assertTrue(effects.isRefractionOn());
        assertFalse(effects.isLiveBlurOn());
        assertEquals(Level.BALANCED, effects.level());
    }

    // ---------------------------------------------------------------------- leaving Low memory

    @Test
    public void leavingLowMemoryRestoresEveryKey() {
        preferences.setTerminalCursorTrailEnabled(true);
        preferences.setTerminalRetroEffect("crt");
        preferences.setTerminalBackgroundOpacity(60);
        preferences.setSurfaceMaterial(TERMUX_APP.SURFACE_MATERIAL_GLASS);
        preferences.detachSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.BLUR, 12);
        Map<String, Object> before = stored();

        effects.pick(Level.LOW_MEMORY);
        effects.pick(Level.LOW_MEMORY);
        effects.leaveLowMemory();

        assertEquals(before, stored());
        assertEquals("", preferences.getLowMemoryPresetSnapshot());
        assertFalse(preferences.isLowMemoryPresetEnabled());
    }

    @Test
    public void whatWasChangedByHandOnLowMemoryStays() {
        SheetLook.trmxLook(preferences).pick(TrmxLooks.CLEAR, true);
        preferences.setTerminalRetroEffect("crt");
        effects.pick(Level.LOW_MEMORY);
        assertEquals(TrmxLooks.FROSTED, SheetLook.trmxLook(preferences).look());
        preferences.setTerminalBackgroundOpacity(40);

        effects.pick(Level.BALANCED);
        assertEquals("changed by hand", 40, preferences.getTerminalBackgroundOpacity());
        assertEquals("not changed", "crt", preferences.getTerminalRetroEffect());
        assertEquals("not changed", TrmxLooks.CLEAR, SheetLook.trmxLook(preferences).look());

        effects.pick(Level.LOW_MEMORY);
        SheetLook.trmxLook(preferences).pick(TrmxLooks.SOLID, true);
        effects.pick(Level.FULL);
        assertEquals("the Look put on by hand", TrmxLooks.SOLID, SheetLook.trmxLook(preferences).look());
        assertEquals("crt", preferences.getTerminalRetroEffect());
    }

    @Test
    public void aSwitchFlippedOnLowMemoryStillLeavesByTheRecord() {
        preferences.setTerminalRetroEffect("crt");
        effects.pick(Level.LOW_MEMORY);
        flip(REFRACTION, true);
        effects.pick(Level.BALANCED);
        assertEquals("crt", preferences.getTerminalRetroEffect());
    }

    @Test
    public void leavingWithNoRecordChangesNothing() {
        preferences.setTerminalRetroEffect("crt");
        Map<String, Object> before = stored();
        effects.leaveLowMemory();
        assertEquals(before, stored());
    }

    /** Any order of presets, switches and hand changes, held against a plain model of each step. */
    @Test
    public void anyOrderOfTapsLeavesEverySwitchSayingWhatIsOn() {
        String[] ids = {IDLE, REFRACTION, LIVE_BLUR};
        for (int seed = 0; seed < 40; seed++) {
            setUp();
            Random random = new Random(seed);
            StringBuilder steps = new StringBuilder("seed " + seed + ":");
            preferences.setTerminalRetroEffect("crt");
            // The terminal effect to find again off Low memory: what it replaced, or was set by hand on it.
            String effect = "crt";
            for (int step = 0; step < 20; step++) {
                int what = random.nextInt(5);
                if (what < 2) {
                    Level level = Level.values()[random.nextInt(3)];
                    steps.append(' ').append(level);
                    effects.pick(level);
                    assertEquals(steps.toString(), level, effects.level());
                    assertEquals(steps.toString(), level == Level.LOW_MEMORY ? "none" : effect,
                        preferences.getTerminalRetroEffect());
                } else if (what < 4) {
                    String id = ids[random.nextInt(3)];
                    boolean on = !isOn(id);
                    steps.append(' ').append(id).append('=').append(on);
                    flip(id, on);
                    assertEquals(steps.toString(), on, isOn(id));
                } else {
                    effect = random.nextBoolean() ? "tft" : "crt";
                    steps.append(' ').append(effect);
                    preferences.setTerminalRetroEffect(effect);
                }
                if (isOn(IDLE)) assertFalse(steps.toString(), isOn(REFRACTION) || isOn(LIVE_BLUR));
            }
        }
    }

    // --------------------------------------------------------------------------------- updates

    /** On Low memory since an older build, whose record says only what was there before. */
    private Map<String, Object> onLowMemorySinceAnOlderBuild() {
        preferences.setTerminalRetroEffect("none");
        preferences.setWallpaperParallaxEnabled(false);
        preferences.setTerminalCursorTrailEnabled(false);
        preferences.setLazyModeEnabled(true);
        preferences.setLowMemoryPresetSnapshot("{\"" + SettingDeclarations.TERMINAL_EFFECT.key
            + "\":[\"t\",\"crt\"],\"" + SettingDeclarations.WALLPAPER_PARALLAX.key + "\":[\"x\"],\""
            + SettingDeclarations.CURSOR_TRAIL.key + "\":[\"b\",true],\""
            + SettingDeclarations.REDUCE_IDLE.key + "\":[\"x\"]}");
        preferences.setLowMemoryPresetEnabled(true);
        return stored();
    }

    @Test
    public void lowMemoryFromAnOlderBuildIsStillLowMemoryAndIsLeftAsItWouldHaveBeen() {
        Map<String, Object> before = onLowMemorySinceAnOlderBuild();
        assertEquals(Level.LOW_MEMORY, effects.level());
        assertEquals("reading it changes nothing", before, stored());

        effects.leaveLowMemory();

        assertEquals("crt", preferences.getTerminalRetroEffect());
        assertTrue(preferences.isWallpaperParallaxEnabled());
        assertTrue(preferences.isTerminalCursorTrailEnabled());
        assertFalse(preferences.isLazyModeEnabled());
    }

    @Test
    public void lowMemoryFromAnOlderBuildCanBePickedAgainAndStillLeft() {
        onLowMemorySinceAnOlderBuild();
        effects.pick(Level.LOW_MEMORY);
        effects.pick(Level.FULL);
        assertEquals(Level.FULL, effects.level());
        assertEquals("crt", preferences.getTerminalRetroEffect());
    }

    @Test
    public void whatWasChangedByHandOnAnOlderBuildsLowMemoryStaysWhenItIsLeft() {
        onLowMemorySinceAnOlderBuild();
        preferences.setTerminalRetroEffect("tft");

        effects.pick(Level.BALANCED);

        assertEquals("tft", preferences.getTerminalRetroEffect());
        assertTrue("not touched since: back as it was", preferences.isTerminalCursorTrailEnabled());
    }

    @Test
    public void anOlderBuildsLookGoesBackUnlessAnotherWasPutOnSince() {
        for (boolean another : new boolean[] {false, true}) {
            onLowMemorySinceAnOlderBuild();
            preferences.setLowMemoryPresetSnapshot("{\"" + StoredTrmxLookStore.KEY_LOOK + "\":[\"t\",\""
                + TrmxLooks.CLEAR + "\"]}");
            SheetLook.trmxLook(preferences).pick(TrmxLooks.FROSTED, true);
            if (another) SheetLook.trmxLook(preferences).pick("solid", true);

            effects.pick(Level.BALANCED);

            assertEquals(another ? "solid" : TrmxLooks.CLEAR, SheetLook.trmxLook(preferences).look());
        }
    }

    /** Frosted already worn, so that build's record says what the Look had of its own, not its name. */
    @Test
    public void aLookPutOnSinceIsNotMixedWithWhatFrostedHadOnAnOlderBuild() {
        onLowMemorySinceAnOlderBuild();
        String own = StoredTrmxLookStore.PREFIX + "own.dock.opacity";
        preferences.setLowMemoryPresetSnapshot("{\"" + own + "\":[\"i\",70]}");
        SheetLook.trmxLook(preferences).pick(TrmxLooks.CLEAR, true);

        effects.pick(Level.BALANCED);

        assertFalse(preferences.getSharedPreferences().contains(own));
        assertEquals(TrmxLooks.CLEAR, SheetLook.trmxLook(preferences).look());
    }

    /** A script's old switch: off leaves Low memory even once a switch was flipped, and says it did. */
    @Test
    public void theOldSwitchTurnsOffWhatIsLeftOfLowMemory() {
        preferences.setTerminalCursorTrailEnabled(true);
        EffectsPresetAdapter adapter = new EffectsPresetAdapter(EffectsPresetAdapter.over(effects));
        SettingDeclaration old = adapter.declaration("battery.low_memory_preset");
        adapter.set(old, "true");
        flip(REFRACTION, true);

        SettingsRegistry.Outcome off = adapter.set(old, "false");

        assertTrue(preferences.isTerminalCursorTrailEnabled());
        assertTrue(((SettingsRegistry.Change) off).changed());
        assertFalse(((SettingsRegistry.Change) adapter.set(old, "false")).changed());
    }

    private Map<String, Object> stored() {
        Map<String, Object> now = new HashMap<>(preferences.getSharedPreferences().getAll());
        // Off is what it reads as when nothing is stored.
        now.remove(TERMUX_APP.KEY_LOW_MEMORY_PRESET, false);
        now.remove(TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT, "");
        return now;
    }
}
