package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.settings.EffectsPreset;
import com.termux.app.settings.EffectsPresetAdapter;
import com.termux.app.settings.EffectsWords;
import com.termux.app.theme.WallpaperColorSource;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

/**
 * System's Effects presets and the switches under them follow each other, each says what it gives
 * and gives up, and none is ever greyed; and setup can be opened again from there.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxEffectRowsTest {

    /** The registry lives as long as the app: one left by another test saves into that test's preferences. */
    @Before
    public void aRegistryOfThisTestsOwn() {
        ReflectionHelpers.setStaticField(LauncherSettings.class, "sRegistry", null);
    }

    private static PreferenceScreen system() {
        return shown(systemPage().create());
    }

    private static ActivityController<SettingsActivity> systemPage() {
        return Robolectric.buildActivity(SettingsActivity.class,
            new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class).putExtra(
                SettingsActivity.EXTRA_INITIAL_FRAGMENT, TrmxSettingsGroupFragment.SystemGroup.class.getName()));
    }

    private static PreferenceScreen shown(ActivityController<SettingsActivity> opened) {
        SettingsActivity activity = opened.start().resume().visible().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        Fragment page = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(String.valueOf(page), page instanceof TrmxSettingsGroupFragment.SystemGroup);
        return ((PreferenceFragmentCompat) page).getPreferenceScreen();
    }

    private static void says(PreferenceScreen screen, String key, int heading, int on, int off) {
        SwitchPreferenceCompat row = screen.findPreference(key);
        assertNotNull(key, row);
        Application app = RuntimeEnvironment.getApplication();
        assertEquals(key, app.getString(on), String.valueOf(row.getSummaryOn()));
        assertEquals(key, app.getString(off), String.valueOf(row.getSummaryOff()));
        assertEquals(key, "terl_heading_" + heading, row.getParent().getKey());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void eachGlassSwitchSaysWhatItGivesAndGivesUp() throws Exception {
        aWallpaperSetInTheLauncher();
        PreferenceScreen screen = system();
        says(screen, SettingDeclarations.GLASS_REFRACTION.id, R.string.settings_performance_glass_header,
            R.string.settings_performance_glass_refraction_on, R.string.settings_performance_glass_refraction_off);
        says(screen, LiveBlurSettingAdapter.ID, R.string.settings_performance_glass_header,
            R.string.settings_performance_live_blur_on, R.string.settings_performance_live_blur_off);
    }

    private static void tap(PreferenceScreen screen, String key) {
        screen.findPreference(key).performClick();
        settle();
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** As a tap on its pill does. */
    private static void pick(PreferenceScreen screen, EffectsPreset.Level level) {
        SegmentedPillPreference presets = screen.findPreference(EffectsPresetAdapter.ID);
        assertTrue(presets.callChangeListener(level.value));
        presets.setValue(level.value);
        settle();
    }

    /** The preset lit, what it says, and Reduce idle activity, Glass refraction and Live blur, all free. */
    private static void stands(PreferenceScreen screen, EffectsPreset.Level level, boolean idle,
                               boolean refraction, boolean liveBlur) {
        Application app = RuntimeEnvironment.getApplication();
        SegmentedPillPreference presets = screen.findPreference(EffectsPresetAdapter.ID);
        assertEquals(level == null ? "" : level.value, presets.getValue());
        assertEquals(String.valueOf(EffectsWords.line(app, level)), String.valueOf(presets.getSummary()));
        String[] keys = {SettingDeclarations.REDUCE_IDLE.id, SettingDeclarations.GLASS_REFRACTION.id,
            LiveBlurSettingAdapter.ID};
        boolean[] on = {idle, refraction, liveBlur};
        for (int i = 0; i < keys.length; i++) {
            SwitchPreferenceCompat row = screen.findPreference(keys[i]);
            assertTrue(keys[i] + " is never greyed", row.isEnabled());
            assertEquals(keys[i], on[i], row.isChecked());
        }
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aPresetMovesTheSwitchesAndASwitchMovesThePreset() throws Exception {
        aWallpaperSetInTheLauncher();
        PreferenceScreen screen = system();
        stands(screen, EffectsPreset.Level.BALANCED, false, true, false);

        pick(screen, EffectsPreset.Level.LOW_MEMORY);
        stands(screen, EffectsPreset.Level.LOW_MEMORY, true, false, false);

        // Under Low memory one tap is enough, and it brings what it needs.
        tap(screen, LiveBlurSettingAdapter.ID);
        stands(screen, null, false, true, true);

        pick(screen, EffectsPreset.Level.FULL);
        stands(screen, EffectsPreset.Level.FULL, false, true, true);

        tap(screen, LiveBlurSettingAdapter.ID);
        stands(screen, EffectsPreset.Level.BALANCED, false, true, false);
    }

    /** Stored on and shown off, a tap has nothing to save: it must still turn the glass on. */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aGlassSwitchHeldOffByReduceIdleActivityTurnsOnWithOneTap() throws Exception {
        aWallpaperSetInTheLauncher();
        prefs().setLazyModeEnabled(true);
        PreferenceScreen screen = system();
        stands(screen, null, true, false, false);
        assertTrue("the choice itself is kept", prefs().isFancierGlassEnabled());

        tap(screen, SettingDeclarations.GLASS_REFRACTION.id);
        stands(screen, EffectsPreset.Level.BALANCED, false, true, false);
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void withAnotherWallpaperGlassRefractionStaysFreeAndSaysWhatItWaitsFor() {
        PreferenceScreen screen = system();
        stands(screen, EffectsPreset.Level.BALANCED, false, true, false);
        says(screen, SettingDeclarations.GLASS_REFRACTION.id, R.string.settings_performance_glass_header,
            R.string.settings_performance_glass_refraction_on_other_wallpaper,
            R.string.settings_performance_glass_refraction_off);
    }

    @Test
    public void liveBlurSaysWhatItGivesAndWhatTheGlassStillNeeds() {
        assertEquals(R.string.settings_performance_live_blur_on, TrmxEffectRows.liveBlurOnLine(false, true, true));
        assertEquals(R.string.settings_performance_live_blur_on_no_refraction,
            TrmxEffectRows.liveBlurOnLine(false, true, false));
        assertEquals(R.string.settings_performance_live_blur_on_other_wallpaper,
            TrmxEffectRows.liveBlurOnLine(false, false, true));
        assertEquals(R.string.settings_performance_live_blur_on_low_memory,
            TrmxEffectRows.liveBlurOnLine(true, true, true));
    }

    /**
     * An update changes nobody's settings: a phone with settings an older build saved opens this
     * page, leaves it for Android to rebuild, and every stored key is what it was. Settings adds only
     * its own notes, such as the page it was on: no setting that was never set gets a value.
     */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void settingsSavedByAnOlderBuildAreOnlyShownNeverChanged() throws Exception {
        aWallpaperSetInTheLauncher();
        // {Reduce idle activity, Glass refraction, Live blur, parallax, Low memory}, null: never set.
        Object[][] saved = {
            {null, null, null, null, null},
            {null, true, true, null, null},
            {null, false, true, false, null},
            {true, true, true, null, null},
            {true, null, true, false, true},
            {false, true, true, false, true},
        };
        EffectsPreset.Level[] shown = {EffectsPreset.Level.BALANCED, EffectsPreset.Level.FULL, null, null,
            EffectsPreset.Level.LOW_MEMORY, null};
        String[] keys = {"lazy_mode", "fancier_glass", "live_blur", "wallpaper_parallax", "low_memory_preset"};
        for (int i = 0; i < saved.length; i++) {
            android.content.SharedPreferences.Editor editor = prefs().getSharedPreferences().edit();
            for (int k = 0; k < keys.length; k++) {
                if (saved[i][k] == null) editor.remove(keys[k]);
                else editor.putBoolean(keys[k], (Boolean) saved[i][k]);
            }
            boolean preset = Boolean.TRUE.equals(saved[i][4]);
            editor.putString("low_memory_preset_snapshot", preset ? "{\"lazy_mode\":[\"x\"]}" : "");
            editor.putBoolean("terminal_cursor_trail", !preset);
            // The last case's note of when the page was left, which every visit writes anew.
            editor.remove("settings_back_stack_state_v1");
            editor.commit();
            java.util.Map<String, ?> before = new java.util.TreeMap<>(prefs().getSharedPreferences().getAll());

            ActivityController<SettingsActivity> page = systemPage().create();
            SegmentedPillPreference presets = shown(page).findPreference(EffectsPresetAdapter.ID);
            assertEquals("case " + i, shown[i] == null ? "" : shown[i].value, presets.getValue());
            Bundle state = new Bundle();
            page.pause().stop().saveInstanceState(state).destroy();
            shown(systemPage().create(state));
            settle();

            java.util.Map<String, ?> after = new java.util.TreeMap<>(prefs().getSharedPreferences().getAll());
            java.util.Map<String, Object> kept = new java.util.TreeMap<>(after);
            kept.keySet().retainAll(before.keySet());
            assertEquals("case " + i, before, kept);
            java.util.Set<String> added = new java.util.TreeSet<>(after.keySet());
            added.removeAll(before.keySet());
            added.retainAll(EffectsPreset.storedKeys());
            assertEquals("case " + i, java.util.Collections.emptySet(), added);
        }
    }

    /** Below Android 13 neither can ever do anything: no rows, no empty heading, and no Full. */
    @Test
    public void anAndroidThatCannotDrawTheGlassHasNoGlassRowsAndNoFull() {
        PreferenceScreen screen = system();
        assertNull(screen.findPreference(SettingDeclarations.GLASS_REFRACTION.id));
        assertNull(screen.findPreference(LiveBlurSettingAdapter.ID));
        assertNull(screen.findPreference("terl_heading_" + R.string.settings_performance_glass_header));
        SegmentedPillPreference presets = screen.findPreference(EffectsPresetAdapter.ID);
        assertEquals(2, presets.segmentCount());
        assertEquals(EffectsPreset.Level.BALANCED.value, presets.getValue());
    }

    private static TermuxAppSharedPreferences prefs() {
        return TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication());
    }

    private static void aWallpaperSetInTheLauncher() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        java.io.File exact = com.termux.app.chrome.WallpaperPictureReader.managedWallpaperExactFile(app);
        exact.getParentFile().mkdirs();
        java.nio.file.Files.write(exact.toPath(), new byte[] {1});
        prefs().setWallpaperAppOnly(true);
        // One no colour is taken from: the page keeps Android's, and Robolectric can load no others.
        prefs().setWallpaperAppOnlySeed(WallpaperColorSource.NO_SEED,
            WallpaperColorSource.pictureStamp(exact.lastModified(), exact.length()));
    }

    /** Lost once when Settings was rebuilt, then added back twice: one row, and it opens setup. */
    @Test
    public void systemOffersSetupAgainOnceAndItOpensSetup() {
        Application app = RuntimeEnvironment.getApplication();
        List<Preference> rows = new ArrayList<>();
        titled(system(), app.getString(R.string.setup_rerun_title), rows);
        assertEquals(1, rows.size());

        rows.get(0).performClick();
        Intent opened = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(opened);
        assertTrue(opened.getBooleanExtra(TermuxActivity.EXTRA_RERUN_SETUP, false));
    }

    private static void titled(PreferenceGroup group, String title, List<Preference> into) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference row = group.getPreference(i);
            if (title.contentEquals(String.valueOf(row.getTitle()))) into.add(row);
            if (row instanceof PreferenceGroup) titled((PreferenceGroup) row, title, into);
        }
    }
}
