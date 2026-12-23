package com.termux.app.x11;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LinuxAppPartsLeftTest {

    private static final List<String> NONE = Collections.emptyList();
    private static final List<String> MISSING = Arrays.asList("fcitx5", "openbox", "mesa");

    @Test public void aPhoneThatNeitherSetUpNorOpenedLinuxAppsLacksNothing() {
        assertEquals(NONE, LinuxAppPartsLeft.left(MISSING, NONE, NONE, MISSING));
    }

    @Test public void onlyWhatWasToldAndIsStillUsedIsLeftWithoutASetUp() {
        // Told about the window manager, then moved to Wayland Display, which needs none.
        assertEquals(Collections.singletonList("fcitx5"), LinuxAppPartsLeft.left(MISSING, NONE,
            Arrays.asList("fcitx5", "openbox"), Arrays.asList("fcitx5", "mesa")));
    }

    @Test public void whatWasHiddenIsNewsAgainOnlyOnceItWasInstalled() {
        Set<String> hidden = new HashSet<>(Arrays.asList("openbox", "fcitx5", LinuxAppPartsLeft.ADD_ON_OUTDATED));
        // On Wayland Display nobody misses openbox; back on X11 Display it is still hidden.
        assertEquals(new HashSet<>(Arrays.asList("openbox", LinuxAppPartsLeft.ADD_ON_OUTDATED)),
            LinuxAppPartsLeft.stillHidden(hidden, Collections.singletonList("fcitx5"), false));
        assertEquals(new HashSet<>(Arrays.asList("openbox", "fcitx5")),
            LinuxAppPartsLeft.stillHidden(hidden, NONE, true));
    }

    @Test public void aFinishedSetUpIsShortOfWhatItUsesToldOrNot() {
        assertEquals(Arrays.asList("fcitx5", "mesa"), LinuxAppPartsLeft.left(MISSING,
            Arrays.asList("fcitx5", "pulseaudio", "mesa"), NONE, NONE));
    }
}
