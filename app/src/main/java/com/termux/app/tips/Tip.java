package com.termux.app.tips;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The offer to be the phone's home app, when it is due; then the three gestures the first Home teaches under the Trmx desktop (#443), in the order the hints
 * come: one at a time, so only one card ever stands over the bar. Then the two hints of a
 * situation (round 3, as the prototype): full screen and navigation mode, each shown the first
 * time its situation comes and never again. Last, what a swipe on the Dock does, said once to someone
 * who keeps tapping for it: a message, no card.
 */
public enum Tip {
    /** The Home button opens another launcher: choose this one ({@link HomeAppOffer}). */
    HOME_APP("home_app"),
    /** Hold a Dock button: what it does. */
    BUTTON_HOLD("button_hold"),
    /** Slide a finger along the marks to go through windows or pages. */
    MARK_SLIDE("mark_slide"),
    /** Hold empty Home: edit mode. */
    HOME_HOLD("home_hold"),
    /** A window is full screen: a slide up brings the bar. */
    FULL_SCREEN("full_screen"),
    /** Navigation mode is on: drag to move around, hold a window to move it. */
    NAVIGATION("navigation"),
    /** A swipe up or down on the Dock goes to the next Workspace, as a tap on its number does. */
    DOCK_SWIPE("dock_swipe");

    /** The name stored for the hint. */
    @NonNull public final String key;

    Tip(@NonNull String key) {
        this.key = key;
    }

    /** Whether the hint belongs to a situation (full screen, navigation mode, tapping on), not to Home itself. */
    public boolean situational() {
        return this == FULL_SCREEN || this == NAVIGATION || this == DOCK_SWIPE;
    }

    /** The hint stored as {@code key}, or null for a name no hint has. */
    @Nullable
    public static Tip of(@Nullable String key) {
        if (key == null) return null;
        for (Tip tip : values()) if (tip.key.equals(key)) return tip;
        return null;
    }
}
