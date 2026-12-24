package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.settings.EffectsPreset;
import com.termux.app.settings.EffectsPresetAdapter;
import com.termux.app.settings.EffectsWords;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.Set;

/**
 * System's Effects presets and the switches under them, which speak for each other: a preset moves
 * the switches, and a switch flipped by hand moves the preset's name. No row is ever greyed. A
 * switch reads as what is on in fact, says what it gives or gives up, and turning it on turns off
 * whatever kept it from working ({@link EffectsPreset#byHand}).
 */
final class TrmxEffectRows {

    private TrmxEffectRows() {}

    private static final String[] SWITCHES = {SettingDeclarations.REDUCE_IDLE.id,
        SettingDeclarations.GLASS_REFRACTION.id, LiveBlurSettingAdapter.ID};

    /** The stored keys these rows answer to. */
    private static final Set<String> KEYS = EffectsPreset.storedKeys();

    /** Whether a change of {@code key} may change what these rows show. */
    static boolean answersTo(@NonNull String key) {
        return KEYS.contains(key);
    }

    /** Makes room for each switch of {@code screen} as it is flipped, before it is saved. */
    static void bind(@NonNull PreferenceScreen screen) {
        Context context = screen.getContext();
        for (String id : SWITCHES) {
            Preference row = screen.findPreference(id);
            if (row != null) row.setOnPreferenceChangeListener((flipped, value) -> {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
                if (prefs != null) EffectsPreset.of(context, prefs).byHand(id, Boolean.TRUE.equals(value));
                return true;
            });
        }
    }

    /** Shows the rows {@code page} has as things stand now. */
    static void refresh(@NonNull PreferenceFragmentCompat page) {
        Context context = page.getContext();
        TermuxAppSharedPreferences prefs = context == null ? null : TermuxAppSharedPreferences.build(context);
        if (prefs == null) return;
        EffectsPreset effects = EffectsPreset.of(context, prefs);
        SegmentedPillPreference presets = page.findPreference(EffectsPresetAdapter.ID);
        if (presets != null) {
            EffectsPreset.Level level = effects.level();
            presets.showValue(level == null ? SegmentedPillPreference.VALUE_NONE : level.value);
            presets.setSummary(EffectsWords.line(context, level));
        }
        SwitchPreferenceCompat idle = page.findPreference(SettingDeclarations.REDUCE_IDLE.id);
        if (idle != null) check(idle, prefs.isLazyModeEnabled());
        SwitchPreferenceCompat refraction = page.findPreference(SettingDeclarations.GLASS_REFRACTION.id);
        SwitchPreferenceCompat liveBlur = page.findPreference(LiveBlurSettingAdapter.ID);
        if (refraction == null && liveBlur == null) return;
        boolean ownWallpaper = WallpaperPictureReader.managedPictureOnScreen(context, prefs);
        if (refraction != null) show(refraction, effects.isRefractionOn(),
            ownWallpaper ? R.string.settings_performance_glass_refraction_on
                : R.string.settings_performance_glass_refraction_on_other_wallpaper,
            R.string.settings_performance_glass_refraction_off);
        if (liveBlur != null) show(liveBlur, effects.isLiveBlurOn(),
            liveBlurOnLine(prefs.isLowMemoryPresetEnabled(),
                ownWallpaper && prefs.isUseSystemWallpaperEnabled(), effects.isRefractionOn()),
            R.string.settings_performance_live_blur_off);
    }

    /**
     * What Live blur gives while it is on: all of it, or the wallpapers alone and what the glass
     * still needs.
     *
     * @param heldByPreset an older build's Low memory preset still keeps the glass from following
     */
    @StringRes
    static int liveBlurOnLine(boolean heldByPreset, boolean ownWallpaper, boolean refractionOn) {
        if (heldByPreset) return R.string.settings_performance_live_blur_on_low_memory;
        if (!ownWallpaper) return R.string.settings_performance_live_blur_on_other_wallpaper;
        return refractionOn ? R.string.settings_performance_live_blur_on
            : R.string.settings_performance_live_blur_on_no_refraction;
    }

    /**
     * Shows {@code row} on or off, with what it gives when on and what it gives up when off. Those
     * two are what a switch row shows, so both are set, never the plain summary.
     */
    private static void show(@NonNull SwitchPreferenceCompat row, boolean on, @StringRes int onLine,
                             @StringRes int offLine) {
        String whenOn = row.getContext().getString(onLine);
        String whenOff = row.getContext().getString(offLine);
        if (!whenOn.contentEquals(String.valueOf(row.getSummaryOn()))) row.setSummaryOn(whenOn);
        if (!whenOff.contentEquals(String.valueOf(row.getSummaryOff()))) row.setSummaryOff(whenOff);
        check(row, on);
    }

    /**
     * Moves {@code row} to {@code on} without saving it, so a row shown off leaves the stored choice
     * alone. It persists again straight after: Android keeps the position of a row that does not,
     * and would save it over the choice when it rebuilds the page.
     */
    private static void check(@NonNull SwitchPreferenceCompat row, boolean on) {
        row.setPersistent(false);
        if (row.isChecked() != on) row.setChecked(on);
        row.setPersistent(true);
    }
}
