package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;

import com.termux.app.fragments.settings.SegmentedPillPreference;

/**
 * Display input. Reuses {@link X11DisplayPreferencesFragment}'s controller; only the XML and
 * title differ, plus the paste shortcut, which lives with the per-app ones.
 */
@Keep
public class X11DisplayInputPreferencesFragment extends X11DisplayPreferencesFragment {

    private static final String KEY_AUTO_KEYBOARD = "x11_keyboard_follows_text";
    private static final String KEY_TOUCH_MODE = "touchMode";
    private static final String KEY_PASTE_SHORTCUT = "x11_paste_shortcut";

    /** One plain line for the touch mode in force, shown under the segments. */
    private String touchModeSummary(@Nullable String value) {
        int res = "1".equals(value) ? com.termux.R.string.settings_x11_touch_mode_trackpad
            : "3".equals(value) ? com.termux.R.string.settings_x11_touch_mode_direct
            : com.termux.R.string.settings_x11_touch_mode_touch;
        return getString(res);
    }

    @Override
    protected int preferencesXml() {
        return com.termux.R.xml.x11_display_input_preferences;
    }

    @Override
    protected int titleRes() {
        return com.termux.R.string.settings_x11_sub_input_title;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);
        SegmentedPillPreference touch = findPreference(KEY_TOUCH_MODE);
        if (touch != null) {
            touch.setSummary(touchModeSummary(touch.getValue()));
            touch.setOnPreferenceChangeListener((preference, value) -> {
                preference.setSummary(touchModeSummary(String.valueOf(value)));
                return true;
            });
        }
        bindPasteShortcut();
    }

    /** The display's paste shortcut lives with the per-app ones, not in the display's own store. */
    private void bindPasteShortcut() {
        ListPreference paste = findPreference(KEY_PASTE_SHORTCUT);
        Context context = getContext();
        if (paste == null || context == null) return;
        com.termux.app.x11.X11AppSettingsStore store = new com.termux.app.x11.X11AppSettingsStore(context);
        paste.setValue(store.globalPasteShortcut());
        paste.setOnPreferenceChangeListener((preference, value) -> {
            store.setGlobalPasteShortcut(String.valueOf(value));
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAutoKeyboard();
    }

    /** Auto Keyboard needs fcitx5, which the Linux apps guide installs: greyed until it has run. */
    private void refreshAutoKeyboard() {
        androidx.preference.Preference row = findPreference(KEY_AUTO_KEYBOARD);
        Context context = getContext();
        if (row == null || context == null) return;
        boolean ready = com.termux.app.x11.GuiAppsSetupGuide.isSetUp(context);
        if (row.isEnabled() != ready) row.setEnabled(ready);
        row.setSummary(ready ? com.termux.R.string.settings_x11_keyboard_follows_text_summary
            : com.termux.R.string.settings_x11_keyboard_follows_text_needs_setup);
    }
}
