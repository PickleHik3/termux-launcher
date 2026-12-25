package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.AnimationSpeed;
import com.termux.app.settings.EffectsPreset;
import com.termux.app.settings.UseAsSetting;
import com.termux.app.wall.UseAs;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** What the first launch writes when it ends: Use as, and what a weak phone starts with. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupStateTest {

    @Test
    public void terminalOnlyLeavesStartInAsItWas() {
        TermuxAppSharedPreferences prefs = prefs();
        prefs.setLauncherStartIn(TERMUX_APP.LAUNCHER_START_IN_HOME);
        SetupState state = new SetupState(RuntimeEnvironment.getApplication(), true);

        state.setUseAs(UseAs.TERMINAL);
        state.apply();

        assertEquals(UseAs.TERMINAL, UseAsSetting.read(RuntimeEnvironment.getApplication()));
        assertEquals(TERMUX_APP.LAUNCHER_START_IN_HOME, prefs.getLauncherStartIn());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aWeakPhoneStartsOnBalanced() {
        phoneWithRam(3);
        new SetupState(RuntimeEnvironment.getApplication(), false).apply();

        assertEquals(EffectsPreset.Level.BALANCED, effects().level());
        assertFalse(prefs().isLowMemoryPresetEnabled());
        assertFalse(prefs().isLazyModeEnabled());
        assertEquals(AnimationSpeed.NORMAL, AnimationSpeed.get(RuntimeEnvironment.getApplication()));
    }

    /** Only the GPU tells this phone from a strong one, and a page built again must not wait for it. */
    @Test
    public void aRunTakenUpAgainKnowsThePhoneAtOnce() {
        phoneWithRam(8);
        SetupState again = new SetupState(RuntimeEnvironment.getApplication(), false);
        FlowPicks underWay = new FlowPicks();
        underWay.tier = DeviceTier.Tier.MID;

        again.setPicks(underWay);
        again.apply();

        assertEquals(EffectsPreset.Level.BALANCED, effects().level());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void aStrongPhoneStartsOnFull() {
        phoneWithRam(12);
        new SetupState(RuntimeEnvironment.getApplication(), false).apply();
        assertEquals(EffectsPreset.Level.FULL, effects().level());
    }

    @Test
    public void someoneWhoUsedTheAppBeforeKeepsTheirEffectsOnAnyPhone() {
        for (int gib : new int[] {3, 6, 12}) {
            phoneWithRam(gib);
            prefs().setLiveBlurEnabled(true);
            prefs().setFancierGlassEnabled(false);
            java.util.Map<String, Object> before = effectKeys();
            new SetupState(RuntimeEnvironment.getApplication(), true).apply();
            assertEquals(before, effectKeys());
        }
    }

    private static EffectsPreset effects() {
        return EffectsPreset.of(RuntimeEnvironment.getApplication(), prefs());
    }

    private static java.util.Map<String, Object> effectKeys() {
        java.util.Map<String, Object> now = new java.util.HashMap<>(prefs().getSharedPreferences().getAll());
        now.keySet().retainAll(EffectsPreset.storedKeys());
        return now;
    }

    private static void phoneWithRam(int gib) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        info.totalMem = gib * DeviceTier.GIB;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(ActivityManager.class))
            .setMemoryInfo(info);
        // The app reads it once: another test in this process may have read another phone's.
        com.termux.app.chrome.LiveBlurSwitch.setRamForTest(-1L, false);
    }

    private static TermuxAppSharedPreferences prefs() {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs;
    }

    /** A run opened again and left with Back installs nothing, and its ticks do not stay behind either. */
    @Test
    public void aFlowThatIsLeftPutsTheLinuxTicksBack() {
        android.content.SharedPreferences guide = org.robolectric.RuntimeEnvironment.getApplication()
            .getSharedPreferences("guide", 0);
        guide.edit().clear().putBoolean("files", true).commit();
        FlowPicks picks = new FlowPicks();
        FirstTimeSetupSection.tick(guide, picks, "files", false);
        FirstTimeSetupSection.tick(guide, picks, "editor", true);
        FirstTimeSetupSection.tick(guide, picks, "files", true);
        FirstTimeSetupSection.tick(guide, picks, "files", false);
        FirstTimeSetupSection.untick(guide, picks);
        assertTrue(guide.getBoolean("files", false));
        assertFalse(guide.contains("editor"));
    }
}
