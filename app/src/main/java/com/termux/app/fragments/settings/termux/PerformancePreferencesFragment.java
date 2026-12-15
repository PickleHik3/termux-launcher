package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.chrome.LiveBlurPolicy;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.termux.PerformanceRowPolicy.Reason;
import com.termux.app.terminal.PaneRetroEffect;
import com.termux.app.terminal.PaneRetroStyle;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Battery &amp; performance: the two presets, and the motion a weak phone can do without. It adds
 * no preference of its own: every row writes the key it always wrote, through the store that
 * already owned it, so a value set here, on Look, Home or Terminal is the same value.
 *
 * <p>A row a preset owns, or that the phone or the wallpaper cannot use, is greyed with the reason
 * under it ({@link PerformanceRowPolicy}). Idle reduction shows the glass off without writing it:
 * the launcher turns the glass off at runtime and the stored choice comes back with it.
 */
@Keep
public class PerformancePreferencesFragment extends MaterialPreferenceFragment {

    private static final String KEY_LAZY_MODE = "lazy_mode";
    private static final String KEY_LOW_MEMORY_PRESET = "low_memory_preset";
    private static final String KEY_GLASS_REFRACTION = "fancier_glass";
    private static final String KEY_LIVE_BLUR = "live_blur";
    private static final String KEY_WALLPAPER_PARALLAX = "wallpaper_parallax";
    /** The trail's on/off, which the preset and the Appearance editor write; not Terminal's style list. */
    private static final String KEY_CURSOR_TRAIL = "terminal_cursor_trail";
    private static final String KEY_TERMINAL_EFFECT = "terminal_retro_effect";
    private static final String KEY_SCREEN_EVENTS = "terminal_screen_events";
    private static final String KEY_COMPOSITE = "terminal_retro_composite";
    private static final String KEY_IDLE_ANIMATIONS = "idle_animations";
    private static final String KEY_IDLE_TEAR_RATE = "idle_tear_rate";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    /** Run after a switch has stored its new value, so the rows read what was written. */
    private final Runnable mRefreshRows = this::refreshRows;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        // Every row on this page saves through the registry: the declaration clamps the value and
        // runs the refresh, so the old store has nothing left to answer for.
        RegistryPreferenceDataStore store = RegistryPreferenceDataStore.forDevice(context,
            RegistryPreferenceDataStore.ignoringUnknownKeys());
        getPreferenceManager().setPreferenceDataStore(store);
        setPreferencesFromResource(R.xml.performance_preferences, rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        Preference effect = findPreference(KEY_TERMINAL_EFFECT);
        if (effect != null) effect.setVisible(PaneRetroEffect.available());
        Preference events = findPreference(KEY_SCREEN_EVENTS);
        if (events != null) events.setVisible(PaneRetroEffect.available());
        Preference composite = findPreference(KEY_COMPOSITE);
        if (composite != null) composite.setVisible(PaneRetroEffect.available());
        Preference liveBlur = findPreference(KEY_LIVE_BLUR);
        if (liveBlur != null) liveBlur.setVisible(LiveBlurPolicy.offered(Build.VERSION.SDK_INT));
        Preference idle = findPreference(KEY_IDLE_ANIMATIONS);
        if (idle != null) idle.setVisible(PaneRetroEffect.available());
        Preference tearRate = findPreference(KEY_IDLE_TEAR_RATE);
        if (tearRate != null) tearRate.setVisible(PaneRetroEffect.available());
        SwitchPreferenceCompat preset = findPreference(KEY_LOW_MEMORY_PRESET);
        if (preset != null) {
            // The registry runs the preset as the row saves; the rows then show what it wrote.
            preset.setOnPreferenceChangeListener((row, newValue) -> {
                scheduleRefresh();
                return true;
            });
        }
        // The rows that other rows answer to.
        for (String key : new String[]{KEY_LAZY_MODE, KEY_GLASS_REFRACTION}) {
            Preference row = findPreference(key);
            if (row != null) row.setOnPreferenceChangeListener((changed, newValue) -> {
                scheduleRefresh();
                return true;
            });
        }
        if (effect instanceof ListPreference) {
            // A Starfield that is not offered shows as None without saving it, so picking None
            // there is no change to the list: save it here, or the stored Starfield comes back.
            effect.setOnPreferenceChangeListener((row, newValue) -> {
                if (newValue instanceof String && newValue.equals(((ListPreference) row).getValue()))
                    store.putString(KEY_TERMINAL_EFFECT, (String) newValue);
                return true;
            });
        }
        // After the rows' own listeners, so a refused value is vetoed before any of them runs.
        store.bind(getPreferenceScreen());
        refreshRows();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_destination_performance);
        // The wallpaper and wallpaper mode are chosen on Look; parallax on Home, the effect on Terminal.
        refreshRows();
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacks(mRefreshRows);
        super.onDestroy();
    }

    private void scheduleRefresh() {
        mHandler.removeCallbacks(mRefreshRows);
        mHandler.post(mRefreshRows);
    }

    /** Every row against what is stored now, with the reason any of them is greyed. */
    private void refreshRows() {
        Context context = getContext();
        if (context == null) return;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, true);
        if (prefs == null) return;
        PerformanceRowPolicy.Facts facts = new PerformanceRowPolicy.Facts(Build.VERSION.SDK_INT,
            prefs.isLazyModeEnabled(), prefs.isLowMemoryPresetEnabled(),
            WallpaperPictureReader.managedPictureOnScreen(context, prefs),
            prefs.isFancierGlassEnabled(), prefs.isUseSystemWallpaperEnabled());
        showSwitch(KEY_LAZY_MODE, prefs.isLazyModeEnabled(), Reason.NONE,
            R.string.settings_behavior_idle_summary, R.string.settings_behavior_idle_summary);
        showSwitch(KEY_LOW_MEMORY_PRESET, prefs.isLowMemoryPresetEnabled(), Reason.NONE,
            R.string.settings_behavior_low_memory_summary, R.string.settings_behavior_low_memory_summary);
        showSwitch(KEY_GLASS_REFRACTION, prefs.isFancierGlassEnabled(),
            PerformanceRowPolicy.glassRefraction(facts),
            R.string.settings_performance_glass_refraction_on,
            R.string.settings_performance_glass_refraction_off);
        showSwitch(KEY_LIVE_BLUR, com.termux.app.chrome.LiveBlurSwitch.on(context, prefs),
            PerformanceRowPolicy.liveBlur(facts),
            R.string.settings_performance_live_blur_on, R.string.settings_performance_live_blur_off);
        showSwitch(KEY_WALLPAPER_PARALLAX, prefs.isWallpaperParallaxEnabled(),
            PerformanceRowPolicy.wallpaperParallax(facts),
            R.string.settings_performance_parallax_on, R.string.settings_performance_parallax_off);
        showSwitch(KEY_CURSOR_TRAIL, prefs.isTerminalCursorTrailEnabled(),
            PerformanceRowPolicy.cursorTrail(facts),
            R.string.settings_performance_cursor_trail_on, R.string.settings_performance_cursor_trail_off);
        ListPreference effect = findPreference(KEY_TERMINAL_EFFECT);
        if (effect != null) {
            Reason reason = PerformanceRowPolicy.terminalEffect(facts);
            effect.setEnabled(reason.enabled());
            boolean starfield = PaneRetroEffect.starfieldOffered(Build.VERSION.SDK_INT,
                PaneRetroEffect.terminalGlassOn(prefs.isUseSystemWallpaperEnabled(),
                    prefs.getTerminalGlassBlurRadius(),
                    prefs.getTerminalGlassGrain(), prefs.isTerminalBorderEnabled()));
            offerEffects(effect, starfield);
            // A stored Starfield that is not offered reads as None, and stays stored: the row
            // only shows what is stored, so showing it saves nothing.
            String shown = shownEffect(prefs.getTerminalRetroEffect(), starfield);
            if (shown != null && !shown.equals(effect.getValue())) {
                boolean persistent = effect.isPersistent();
                effect.setPersistent(false);
                effect.setValue(shown);
                effect.setPersistent(persistent);
            }
            // A list shows no value of its own, so a greyed one names the choice the preset wrote.
            CharSequence entry = effect.getEntry();
            effect.setSummary(reason == Reason.SET_BY_LOW_MEMORY_PRESET && entry != null
                ? getString(R.string.settings_performance_set_by_preset_value, entry)
                : summary(reason, R.string.settings_performance_terminal_effect_summary));
        }
    }

    /** The effect the list shows for {@code stored}: None for a Starfield that is not offered. */
    @Nullable
    static String shownEffect(@Nullable String stored, boolean starfieldOffered) {
        if (!starfieldOffered && PaneRetroStyle.STARFIELD.id().equals(stored))
            return PaneRetroStyle.NONE.id();
        return stored;
    }

    /** The effect list without Starfield (the last entry) unless it is offered. */
    private void offerEffects(@NonNull ListPreference effect, boolean starfieldOffered) {
        CharSequence[] entries = getResources().getTextArray(R.array.settings_terminal_retro_effect_entries);
        CharSequence[] values = getResources().getTextArray(R.array.settings_terminal_retro_effect_values);
        int count = starfieldOffered ? entries.length : entries.length - 1;
        if (effect.getEntries() != null && effect.getEntries().length == count) return;
        effect.setEntries(java.util.Arrays.copyOf(entries, count));
        effect.setEntryValues(java.util.Arrays.copyOf(values, count));
    }

    /**
     * Shows a switch as stored, with what it gives when on ({@code onSummary}) and what it gives up
     * when off ({@code offSummary}); a greyed row says why in both states instead. The switch's own
     * on and off summaries are what a switch row shows, so both are set, never the plain summary.
     */
    private void showSwitch(@NonNull String key, boolean stored, @NonNull Reason reason,
                            @StringRes int onSummary, @StringRes int offSummary) {
        SwitchPreferenceCompat row = findPreference(key);
        if (row == null) return;
        row.setEnabled(reason.enabled());
        String on = summary(reason, onSummary);
        String off = summary(reason, offSummary);
        if (!on.contentEquals(String.valueOf(row.getSummaryOn()))) row.setSummaryOn(on);
        if (!off.contentEquals(String.valueOf(row.getSummaryOff()))) row.setSummaryOff(off);
        // A row shown off is not persisted while it is, so the stored choice is left alone; once
        // persisting again, setting it back writes only the value that is already stored.
        boolean shown = !reason.shownOff() && stored;
        // The row only shows what is stored, so showing it must not save it again (a save re-runs
        // the setting's refresh, which rewrites the rows once more).
        row.setPersistent(false);
        if (row.isChecked() != shown) row.setChecked(shown);
        row.setPersistent(!reason.shownOff());
    }

    @NonNull
    private String summary(@NonNull Reason reason, @StringRes int normalSummary) {
        switch (reason) {
            case SET_BY_LOW_MEMORY_PRESET: return getString(R.string.settings_performance_set_by_preset);
            case OFF_WHILE_IDLE_REDUCED: return getString(R.string.settings_performance_off_while_idle);
            case NEEDS_ANDROID_13: return getString(R.string.settings_performance_needs_android_13);
            case NEEDS_PICKED_WALLPAPER: return getString(R.string.settings_performance_needs_picked_wallpaper);
            case NEEDS_GLASS_REFRACTION: return getString(R.string.settings_performance_needs_refraction);
            case NEEDS_WALLPAPER: return getString(R.string.settings_performance_needs_wallpaper);
            default: return getString(normalSummary);
        }
    }
}
