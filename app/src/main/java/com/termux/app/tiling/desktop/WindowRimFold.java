package com.termux.app.tiling.desktop;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * One-time: the rim's switch and colour become one colour ({@link RimColour#migrate}), because the
 * rim is always drawn and its opacity is the colour's alpha. An install that had the rim off keeps
 * its look (its colour at zero opacity); a named colour becomes the same colour as a custom one;
 * the accent becomes the primary role. The switch's own stored value is left where it is, unread.
 * A new install stores nothing and reads the default. Carries its own marker, so a colour picked
 * later is never folded again; start-up calls it with the freshness decided before any migration.
 */
public final class WindowRimFold {

    private WindowRimFold() { }

    /** The primary standing in for the accent where the old value has to be written as a colour (the app has no theme yet). */
    static final int ACCENT_FALLBACK = 0xFF8AB4F8;

    public static void run(@NonNull SharedPreferences prefs, boolean freshInstall) {
        if (prefs.getBoolean(TERMUX_APP.KEY_TERL_WINDOWS_RIM_FOLDED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (!freshInstall) {
            boolean on;
            try {
                on = prefs.getBoolean(TERMUX_APP.KEY_TERL_WINDOWS_RIM, TERMUX_APP.DEFAULT_VALUE_TERL_WINDOWS_RIM);
            } catch (ClassCastException e) {
                on = TERMUX_APP.DEFAULT_VALUE_TERL_WINDOWS_RIM;
            }
            String stored;
            try {
                stored = prefs.getString(TERMUX_APP.KEY_TERL_WINDOWS_RIM_COLOUR, null);
            } catch (ClassCastException e) {
                stored = null;
            }
            String folded = RimColour.migrate(on, stored, ACCENT_FALLBACK);
            // Nothing stored and the rim on is the default: leave the store as it is.
            if (stored != null || !on) editor.putString(TERMUX_APP.KEY_TERL_WINDOWS_RIM_COLOUR, folded);
        }
        editor.putBoolean(TERMUX_APP.KEY_TERL_WINDOWS_RIM_FOLDED, true).commit();
    }
}
