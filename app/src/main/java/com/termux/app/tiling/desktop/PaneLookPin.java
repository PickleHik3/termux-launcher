package com.termux.app.tiling.desktop;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * One-time: an existing install keeps the panes' look it saw before desktop tiles shipped: its
 * Gap at the Margin it had (8 when never stored), when it never stored one. A new install stores
 * nothing and reads the tiles' default (4 dp gap). The panes' Corners need no pin: unset, they
 * follow Global's Corners, as they did before. Carries its own marker; start-up calls it
 * with the freshness decided before any migration writes a bookkeeping key.
 */
public final class PaneLookPin {

    private PaneLookPin() { }

    public static void run(@NonNull SharedPreferences prefs, boolean freshInstall) {
        pinFrameSinglePane(prefs, freshInstall);
        pinFrameSingleDisplay(prefs, freshInstall);
        if (prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOW_LOOK_PINNED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (!freshInstall) {
            if (!prefs.contains(TERMUX_APP.KEY_TRMX_WINDOWS_TILE_GAP)) {
                int margin;
                try {
                    margin = prefs.getInt(TERMUX_APP.KEY_TRMX_WINDOWS_GAP, TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP);
                } catch (ClassCastException e) {
                    margin = TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP;
                }
                editor.putInt(TERMUX_APP.KEY_TRMX_WINDOWS_TILE_GAP, Math.max(TERMUX_APP.MIN_TRMX_WINDOWS_TILE_GAP,
                    Math.min(TERMUX_APP.MAX_TRMX_WINDOWS_TILE_GAP, margin)));
            }
        }
        editor.putBoolean(TERMUX_APP.KEY_TRMX_WINDOW_LOOK_PINNED, true).commit();
    }

    /**
     * One-time, with its own marker (2026-12-16): an existing install keeps a single pane framed,
     * as it looked before bare windows shipped, unless it already chose. A new install stores
     * nothing and reads the default: bare.
     */
    static void pinFrameSinglePane(@NonNull SharedPreferences prefs, boolean freshInstall) {
        if (prefs.getBoolean(TERMUX_APP.KEY_TRMX_FRAME_SINGLE_PANE_PINNED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (!freshInstall && !prefs.contains(TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE)) {
            editor.putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE, true);
        }
        editor.putBoolean(TERMUX_APP.KEY_TRMX_FRAME_SINGLE_PANE_PINNED, true).commit();
    }

    /**
     * One-time, with its own marker (2026-12-23), after {@link #pinFrameSinglePane}: that switch
     * framed Displays too until they got their own, so an existing install starts its own as the
     * shared one stood.
     */
    static void pinFrameSingleDisplay(@NonNull SharedPreferences prefs, boolean freshInstall) {
        if (prefs.getBoolean(TERMUX_APP.KEY_TRMX_FRAME_SINGLE_DISPLAY_PINNED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (!freshInstall && !prefs.contains(TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY)
            && prefs.getBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE,
                TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_PANE)) {
            editor.putBoolean(TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY, true);
        }
        editor.putBoolean(TERMUX_APP.KEY_TRMX_FRAME_SINGLE_DISPLAY_PINNED, true).commit();
    }
}
