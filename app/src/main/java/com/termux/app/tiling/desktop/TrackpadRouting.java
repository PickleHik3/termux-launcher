package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.tiling.TilingInput;

/**
 * Who owns a touch-down on the Workspace while Workspace Trackpad mode is on: the cursor, or the
 * desktop's direct touch. The control bar and the keyboard stand outside the desktop and never ask.
 * The border hold (the outer air and a full-screen window's edge band) and the gaps between windows
 * (resize) keep direct touch; a finger anywhere else, Floats included, moves the cursor.
 */
final class TrackpadRouting {

    enum Owner { TRACKPAD, DIRECT }

    private TrackpadRouting() {}

    /**
     * @param active    the mode is on and not set aside ({@link TrackpadMode#isActive})
     * @param overFloat a Float stands under the finger (it is a window like any other)
     * @param zone      the desktop's zone under the finger ({@link TilingInput#zoneAt})
     */
    @NonNull
    static Owner owner(boolean active, boolean overFloat, @NonNull TilingInput.Zone.Kind zone) {
        if (!active) return Owner.DIRECT;
        if (overFloat) return Owner.TRACKPAD;
        return zone == TilingInput.Zone.Kind.CONTENT ? Owner.TRACKPAD : Owner.DIRECT;
    }
}
