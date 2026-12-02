package com.termux.app.tiling.desktop;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.app.look.StoredTerlLookStore;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * One-time: an existing install keeps the windows' look it saw before desktop tiles shipped. Its
 * window Corners start at the Global Corners it wore (the windows used to follow them) and its
 * Gap at 8, the Gap's old default, for each key it never stored. A new install stores nothing and
 * reads the tiles' defaults (4 dp corners, 4 dp gap). Carries its own marker; start-up calls it
 * with the freshness decided before any migration writes a bookkeeping key.
 */
public final class WindowLookPin {

    /** The Gap's default before desktop tiles. */
    static final int PRE_TILES_GAP_DP = 8;

    private WindowLookPin() { }

    public static void run(@NonNull SharedPreferences prefs, boolean freshInstall) {
        if (prefs.getBoolean(TERMUX_APP.KEY_TERL_WINDOW_LOOK_PINNED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (!freshInstall) {
            if (!prefs.contains(TERMUX_APP.KEY_TERL_WINDOWS_CORNERS)) {
                int global;
                try {
                    global = prefs.getInt(StoredTerlLookStore.PREFIX + "corners",
                        StoredTerlLookStore.DEFAULT_CORNER_DP);
                } catch (ClassCastException e) {
                    global = StoredTerlLookStore.DEFAULT_CORNER_DP;
                }
                editor.putInt(TERMUX_APP.KEY_TERL_WINDOWS_CORNERS, Math.max(TERMUX_APP.MIN_TERL_WINDOWS_CORNERS,
                    Math.min(TERMUX_APP.MAX_TERL_WINDOWS_CORNERS, global)));
            }
            if (!prefs.contains(TERMUX_APP.KEY_TERL_WINDOWS_GAP))
                editor.putInt(TERMUX_APP.KEY_TERL_WINDOWS_GAP, PRE_TILES_GAP_DP);
        }
        editor.putBoolean(TERMUX_APP.KEY_TERL_WINDOW_LOOK_PINNED, true).commit();
    }
}
