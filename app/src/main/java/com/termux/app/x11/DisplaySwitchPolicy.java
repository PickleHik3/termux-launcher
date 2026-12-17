package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wayland.LinuxDisplayBackend;

/**
 * Whether the display Linux apps open in needs "Set up Linux apps": only the pieces that display
 * itself uses count (Xwayland and the graphics add-on under Wayland Display, the window manager
 * under X11 Display). A gap in what every display shares (sound, the input method, Mesa) is
 * "Install what's missing"'s to say, not the display's. One answer decides the card shown when the
 * display changes on a settings page and the line under the Set up Linux apps row. Pure.
 */
public final class DisplaySwitchPolicy {

    private DisplaySwitchPolicy() {}

    /** Whether {@code missing} holds a piece only {@code display} uses. */
    public static boolean lacksDisplayPieces(@NonNull LinuxDisplayBackend display,
                                             @NonNull LinuxAppsNeeds.Missing missing) {
        if (display == LinuxDisplayBackend.WAYLAND) {
            return missing.packages.contains(GuiAppsSetup.XWAYLAND_PACKAGE) || missing.graphicsAddOn;
        }
        return missing.packages.contains(GuiAppsSetup.WINDOW_MANAGER_PACKAGE);
    }

    /**
     * {@code hasGuide}: the edition has a set-up guide (nix has none). {@code finished}: set-up has
     * run. {@code displayChosen}: a display was ever chosen on purpose. A phone that never ran
     * set-up and never chose a display does not use Linux apps yet and is told nothing.
     * {@code missing}: what the display lacks, null when the look failed.
     */
    public static boolean needsSetup(boolean hasGuide, boolean finished, boolean displayChosen,
                                     @NonNull LinuxDisplayBackend display, @Nullable LinuxAppsNeeds.Missing missing) {
        return hasGuide && (finished || displayChosen) && missing != null
            && lacksDisplayPieces(display, missing);
    }
}
