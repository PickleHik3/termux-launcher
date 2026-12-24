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
import com.termux.app.settings.LowMemoryPresetAdapter;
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
 * System's glass switches each say what they give when on and what they give up when off, or why
 * they can do nothing now; and setup can be opened again from there.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxBatteryRowsTest {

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

    /** Flipped on this very page: the switches the preset overrules go grey, off, and say so. */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aGlassSwitchTheLowMemoryPresetOverrulesSaysSoAndComesBackAfterIt() throws Exception {
        aWallpaperSetInTheLauncher();
        TermuxAppSharedPreferences prefs = prefs();
        prefs.setLiveBlurEnabled(true);
        PreferenceScreen screen = system();
        SwitchPreferenceCompat preset = screen.findPreference(LowMemoryPresetAdapter.ID);
        SwitchPreferenceCompat idle = screen.findPreference(SettingDeclarations.REDUCE_IDLE.id);

        preset.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue("the preset turned it on", idle.isChecked());
        offBecause(screen, LiveBlurSettingAdapter.ID, R.string.settings_performance_off_while_idle);
        offBecause(screen, SettingDeclarations.GLASS_REFRACTION.id, R.string.settings_performance_off_while_idle);
        assertTrue("the choice itself is kept", prefs().isLiveBlurEnabled());
        assertTrue("the choice itself is kept", prefs().isFancierGlassEnabled());

        preset.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertFalse(idle.isChecked());
        for (String key : new String[] {LiveBlurSettingAdapter.ID, SettingDeclarations.GLASS_REFRACTION.id}) {
            SwitchPreferenceCompat row = screen.findPreference(key);
            assertTrue(key, row.isEnabled() && row.isChecked());
        }
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void withAnotherWallpaperGlassRefractionAsksForOneSetInTheLauncher() {
        offBecause(system(), SettingDeclarations.GLASS_REFRACTION.id,
            R.string.settings_performance_needs_picked_wallpaper);
    }

    /** It also plays Video and Shader wallpapers, which need nothing else: the switch stays theirs. */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void liveBlurStaysFreeWhileOnlyTheGlassIsKeptStill() {
        prefs().setLiveBlurEnabled(true);
        prefs().setFancierGlassEnabled(false);
        SwitchPreferenceCompat liveBlur = system().findPreference(LiveBlurSettingAdapter.ID);
        assertTrue(liveBlur.isEnabled());
        assertTrue(liveBlur.isChecked());

        liveBlur.performClick();
        assertFalse("it can still stop a wallpaper that plays", prefs().isLiveBlurEnabled());
    }

    /** The page Android rebuilds once the reason has ended shows the choice, and does not save "off". */
    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aGreyedSwitchKeepsItsChoiceWhenThePageIsRebuiltAfterTheReasonEnded() throws Exception {
        ActivityController<SettingsActivity> before = systemPage().create();
        offBecause(shown(before), SettingDeclarations.GLASS_REFRACTION.id,
            R.string.settings_performance_needs_picked_wallpaper);
        Bundle saved = new Bundle();
        before.pause().stop().saveInstanceState(saved).destroy();
        aWallpaperSetInTheLauncher();

        SwitchPreferenceCompat refraction = shown(systemPage().create(saved))
            .findPreference(SettingDeclarations.GLASS_REFRACTION.id);

        assertTrue("the choice itself is kept", prefs().isFancierGlassEnabled());
        assertTrue(refraction.isEnabled() && refraction.isChecked());
    }

    /** Below Android 13 neither can ever do anything: no rows, and no empty heading. */
    @Test
    public void anAndroidThatCannotDrawTheGlassHasNoGlassRows() {
        PreferenceScreen screen = system();
        assertNull(screen.findPreference(SettingDeclarations.GLASS_REFRACTION.id));
        assertNull(screen.findPreference(LiveBlurSettingAdapter.ID));
        assertNull(screen.findPreference("terl_heading_" + R.string.settings_performance_glass_header));
    }

    private static void offBecause(PreferenceScreen screen, String key, int why) {
        SwitchPreferenceCompat row = screen.findPreference(key);
        assertFalse(key + " is greyed", row.isEnabled());
        assertFalse(key + " reads as off", row.isChecked());
        assertEquals(key, RuntimeEnvironment.getApplication().getString(why), String.valueOf(row.getSummaryOff()));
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
