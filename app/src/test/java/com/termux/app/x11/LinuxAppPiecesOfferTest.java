package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;
import com.termux.app.wayland.LinuxDisplayBackend;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LinuxAppPiecesOfferTest {

    private static List<String> used(LinuxDisplayBackend display, boolean session, boolean distro,
                                     String windowManager, boolean sound) {
        return LinuxAppPiecesOffer.used(LinuxAppsNeeds.wanted(AppEdition.TERMUX, display, X11GpuProbe.Profile.TURNIP_ZINK), display,
            session, distro, windowManager, sound);
    }

    @Test public void theWindowManagerIsMissedOnlyWhereItWouldRun() {
        assertTrue(used(LinuxDisplayBackend.X11, false, false, "openbox", true).contains("openbox"));
        assertFalse("a desktop brings its own",
            used(LinuxDisplayBackend.X11, true, false, "openbox", true).contains("openbox"));
        assertFalse(used(LinuxDisplayBackend.WAYLAND, false, false, "openbox", true).contains("openbox"));
        assertFalse("another one is configured",
            used(LinuxDisplayBackend.X11, false, false, "i3 -c x", true).contains("openbox"));
    }

    @Test public void whatThisOpenWouldNotUseIsNotMissed() {
        List<String> distro = used(LinuxDisplayBackend.WAYLAND, false, true, "openbox", true);
        assertFalse("a distro draws in software", distro.contains("mesa"));
        assertFalse(distro.contains(X11GpuProbe.TURNIP_PACKAGE));
        assertTrue(distro.contains("fcitx5"));
        assertTrue(distro.contains("pulseaudio"));
        assertFalse("Sound is off",
            used(LinuxDisplayBackend.WAYLAND, false, false, "openbox", false).contains("pulseaudio"));
    }

    @Test public void eachPieceIsNewsOnceAndAgainOnlyAfterItWasThere() {
        List<String> looked = Arrays.asList("fcitx5", "pulseaudio");
        Set<String> told = LinuxAppPiecesOffer.toldAfter(Collections.emptySet(), looked,
            Collections.singletonList("fcitx5"));
        assertEquals(Collections.singleton("fcitx5"), told);
        // Another desktop, whose own piece is missing: what the first one lacked stays told.
        told = LinuxAppPiecesOffer.toldAfter(told, Collections.singletonList("dolphin"),
            Collections.singletonList("dolphin"));
        assertEquals(new HashSet<>(Arrays.asList("fcitx5", "dolphin")), told);
        // Installed since: forgotten, so its going away is news.
        told = LinuxAppPiecesOffer.toldAfter(told, looked, Collections.emptyList());
        assertEquals(Collections.singleton("dolphin"), told);
    }
}
