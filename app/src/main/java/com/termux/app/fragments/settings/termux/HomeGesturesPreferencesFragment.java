package com.termux.app.fragments.settings.termux;

import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;

import com.termux.R;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Trmx's Gestures group › Swipes and taps: Home's Gestures section on a page of its own, with the
 * same rows, keys and listeners ({@link HomePreferencesFragment}, {@link HomeGesturesRows}); the
 * rest of Home's page is hidden here, and so is anything added to it later. Quick reply and the
 * A-Z lock are left out: neither acts under Trmx.
 */
@Keep
public class HomeGesturesPreferencesFragment extends HomePreferencesFragment {

    private static final String SECTION = "home_gestures";

    /** The rows of Home's Gestures section this page shows. */
    private static final Set<String> ROWS = new HashSet<>(Arrays.asList(
        "app_launcher_home_palette_gesture", "app_launcher_home_gesture_swipe_down",
        "app_launcher_home_gesture_double_tap", "app_launcher_home_gesture_two_finger_up",
        "app_launcher_home_gesture_two_finger_down", HomeGesturesRows.KEY_HELPER, "terminal_body_swipe"));

    /** Whether {@code key} on Home's page is one this page shows (search lands it here under Trmx). */
    public static boolean holds(@NonNull String screenClass, @Nullable String key) {
        return key != null && ROWS.contains(key)
            && screenClass.equals(HomePreferencesFragment.class.getName());
    }

    @Override
    protected int titleRes() {
        return R.string.trmx_settings_home_gestures_title;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);
        PreferenceGroup screen = getPreferenceScreen();
        if (screen == null) return;
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference top = screen.getPreference(i);
            if (!SECTION.equals(top.getKey())) {
                top.setVisible(false);
            } else if (top instanceof PreferenceGroup) {
                PreferenceGroup section = (PreferenceGroup) top;
                for (int k = 0; k < section.getPreferenceCount(); k++) {
                    Preference row = section.getPreference(k);
                    if (!ROWS.contains(row.getKey())) row.setVisible(false);
                }
            }
        }
    }
}
