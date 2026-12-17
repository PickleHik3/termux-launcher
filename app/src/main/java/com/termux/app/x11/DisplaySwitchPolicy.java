package com.termux.app.x11;

import androidx.annotation.Nullable;

/**
 * Whether the display Linux apps open in needs "Set up Linux apps": any piece missing for it,
 * whether set-up ran before or not. One answer decides the card shown when the display changes
 * on a settings page and the line under the Set up Linux apps row. Pure.
 */
public final class DisplaySwitchPolicy {

    private DisplaySwitchPolicy() {}

    /**
     * {@code hasGuide}: the edition has a set-up guide (nix has none). {@code missing}: what the
     * display lacks, null when the look failed.
     */
    public static boolean needsSetup(boolean hasGuide, @Nullable LinuxAppsNeeds.Missing missing) {
        return hasGuide && missing != null && !missing.isEmpty();
    }
}
