package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.wayland.LinuxDisplayBackend;

import org.junit.Test;

import java.util.Arrays;

/** A display needs Set up Linux apps only for pieces that display itself uses. */
public class DisplaySwitchPolicyTest {

    private static final LinuxDisplayBackend WAYLAND = LinuxDisplayBackend.WAYLAND;
    private static final LinuxDisplayBackend X11 = LinuxDisplayBackend.X11;

    private static LinuxAppsNeeds.Missing missing(boolean addOn, boolean sound, String... packages) {
        return new LinuxAppsNeeds.Missing(Arrays.asList(packages), addOn, sound);
    }

    @Test
    public void waylandNeedsXwaylandOrTheGraphicsAddOn() {
        assertTrue(DisplaySwitchPolicy.needsSetup(true, true, true, WAYLAND, missing(false, false, "xwayland")));
        assertTrue(DisplaySwitchPolicy.needsSetup(true, true, true, WAYLAND, missing(true, false)));
    }

    @Test
    public void aGapEveryDisplayShareIsNotTheDisplaysToSay() {
        // The sound add-on, the input method, PulseAudio, Mesa and Turnip serve both displays.
        LinuxAppsNeeds.Missing shared = missing(false, true, "fcitx5-qt", "pulseaudio", "mesa", "mesa-vulkan-icd-freedreno");
        assertFalse(DisplaySwitchPolicy.needsSetup(true, true, true, WAYLAND, shared));
        assertFalse(DisplaySwitchPolicy.needsSetup(true, true, true, X11, shared));
    }

    @Test
    public void theWindowManagerIsOnlyX11sPiece() {
        LinuxAppsNeeds.Missing noWm = missing(false, false, "openbox");
        assertTrue(DisplaySwitchPolicy.needsSetup(true, true, true, X11, noWm));
        assertFalse(DisplaySwitchPolicy.needsSetup(true, true, true, WAYLAND, noWm));
    }

    @Test
    public void aPhoneThatNeverSetUpAndNeverChoseADisplayIsToldNothing() {
        LinuxAppsNeeds.Missing wm = missing(false, false, "openbox");
        assertFalse(DisplaySwitchPolicy.needsSetup(true, false, false, X11, wm));
        assertTrue("choosing a display is using Linux apps", DisplaySwitchPolicy.needsSetup(true, false, true, X11, wm));
        assertTrue(DisplaySwitchPolicy.needsSetup(true, true, false, X11, wm));
    }

    @Test
    public void noGuideOrNoAnswerNeedsNone() {
        assertFalse(DisplaySwitchPolicy.needsSetup(false, true, true, WAYLAND, missing(true, false, "xwayland")));
        assertFalse(DisplaySwitchPolicy.needsSetup(true, true, true, WAYLAND, null));
    }
}
