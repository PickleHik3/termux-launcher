package com.termux.app.x11;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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

    @Test public void aFinishedSetUpIsShortOfWhatItUsesToldOrNot() {
        assertEquals(Arrays.asList("fcitx5", "mesa"), LinuxAppPartsLeft.left(MISSING,
            Arrays.asList("fcitx5", "pulseaudio", "mesa"), NONE, NONE));
    }
}
