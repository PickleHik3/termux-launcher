package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.ai.TaiFunction;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Settings › AI › Tidy dictation: its switch, what it runs on and how much it changes. Everything
 * after the switch shows only while it is on.
 */
@Keep
public class TidyDictationPreferencesFragment extends TaiFeaturePageFragment {
    static final String KEY_SWITCH = "keyboard_voice_polish";
    static final String KEY_LEVEL = "keyboard_voice_polish_level";
    private static final String[] WHILE_ON = {TaiRunsOn.KEY_GROUP, "tidy_settings_category"};

    @NonNull
    @Override
    protected TaiFunction feature() {
        return TaiFunction.TIDY_DICTATION;
    }

    @Override
    protected int xml() {
        return R.xml.tai_tidy_dictation_preferences;
    }

    @Override
    protected int titleRes() {
        return R.string.tai_fn_name_tidy_dictation;
    }

    @Override
    protected void bind(@NonNull Context context) {
        SwitchPreferenceCompat on = findPreference(KEY_SWITCH);
        if (on != null) on.setOnPreferenceChangeListener((row, value) -> {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, true);
            if (prefs == null) return false;
            prefs.setInAppKeyboardVoicePolishEnabled(Boolean.TRUE.equals(value));
            showWhileOn(Boolean.TRUE.equals(value));
            refreshRunsOn();
            return true;
        });
        SegmentedPillPreference level = findPreference(KEY_LEVEL);
        if (level != null) level.setOnPreferenceChangeListener((row, value) -> {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, true);
            if (prefs == null) return false;
            prefs.setInAppKeyboardVoicePolishLevel(String.valueOf(value));
            return true;
        });
    }

    @Override
    protected void refresh(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, true);
        if (prefs == null) return;
        boolean enabled = prefs.isInAppKeyboardVoicePolishEnabled();
        SwitchPreferenceCompat on = findPreference(KEY_SWITCH);
        if (on != null && on.isChecked() != enabled) on.setChecked(enabled);
        SegmentedPillPreference level = findPreference(KEY_LEVEL);
        if (level != null) level.showValue(prefs.getInAppKeyboardVoicePolishLevel());
        showWhileOn(enabled);
    }

    /** Off, the page is its switch: what it would run on and how is no question then. No row goes grey. */
    private void showWhileOn(boolean on) {
        for (String key : WHILE_ON) {
            Preference group = findPreference(key);
            if (group != null && group.isVisible() != on) group.setVisible(on);
        }
        Preference advanced = findPreference(TaiRunsOn.KEY_ADVANCED);
        if (advanced != null && !on) advanced.setVisible(false);
    }
}
