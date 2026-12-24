package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.app.AnimationSpeed;
import com.termux.app.chrome.SheetLook;
import com.termux.app.look.TrmxLooks;
import com.termux.app.settings.LowMemoryPreset;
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
    public void aWeakPhoneStartsOnThePresetWithAnimationsAtTheirNormalSpeed() {
        phoneWithRam(3);

        new SetupState(RuntimeEnvironment.getApplication(), false).apply();

        assertTrue(prefs().isLowMemoryPresetEnabled());
        assertTrue(prefs().isLazyModeEnabled());
        assertEquals(AnimationSpeed.NORMAL, AnimationSpeed.get(RuntimeEnvironment.getApplication()));
    }

    /** The one switch gives back everything setup took from a weak phone, and keeps the picked Look. */
    @Test
    public void turningThePresetOffAfterSetupLeavesNothingBehindButThePickedLook() {
        phoneWithRam(3);
        SetupState state = new SetupState(RuntimeEnvironment.getApplication(), false);
        state.picks().lookId = TrmxLooks.CLEAR;
        state.apply();
        // The flow puts the picked Look on once it has written the rest.
        SheetLook.trmxLook(prefs()).pick(TrmxLooks.CLEAR, true);

        LowMemoryPreset.turnOff(prefs());

        assertEquals(TrmxLooks.CLEAR, SheetLook.trmxLook(prefs()).look());
        assertTrue("Glass refraction", prefs().isFancierGlassEnabled());
        assertTrue("parallax", prefs().isWallpaperParallaxEnabled());
        assertFalse("Reduce idle activity", prefs().isLazyModeEnabled());
        assertEquals(AnimationSpeed.NORMAL, AnimationSpeed.get(RuntimeEnvironment.getApplication()));
    }

    @Test
    public void aStrongPhoneAndSomeoneWhoUsedTheAppBeforeStartWithoutThePreset() {
        phoneWithRam(12);
        new SetupState(RuntimeEnvironment.getApplication(), false).apply();
        assertFalse(prefs().isLowMemoryPresetEnabled());

        phoneWithRam(3);
        new SetupState(RuntimeEnvironment.getApplication(), true).apply();
        assertFalse(prefs().isLowMemoryPresetEnabled());
    }

    private static void phoneWithRam(int gib) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        info.totalMem = gib * DeviceTier.GIB;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(ActivityManager.class))
            .setMemoryInfo(info);
    }

    private static TermuxAppSharedPreferences prefs() {
        Context context = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs;
    }
}
