package com.termux.app.fragments.settings.trmx;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.app.chrome.LiveBlurSwitch;
import com.termux.app.fragments.settings.termux.PerformanceRowPolicy;
import com.termux.app.fragments.settings.termux.PerformanceRows;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * System's glass switches answer to the rows above them: under Reduce idle activity or the Low
 * memory preset the glass does less whatever they say, so a switch that would do nothing is greyed
 * and says why, the moment the other one is flipped.
 */
final class TrmxGlassRows {

    private TrmxGlassRows() {}

    /** The stored keys these rows answer to. */
    private static final Set<String> KEYS = new HashSet<>(Arrays.asList(TERMUX_APP.KEY_LAZY_MODE,
        TERMUX_APP.KEY_LOW_MEMORY_PRESET, TERMUX_APP.KEY_FANCIER_GLASS, TERMUX_APP.KEY_LIVE_BLUR));

    /** Whether a change of {@code key} may change what these rows show. */
    static boolean answersTo(@NonNull String key) {
        return KEYS.contains(key);
    }

    /** Shows the rows {@code page} has as things stand now. */
    static void refresh(@NonNull PreferenceFragmentCompat page) {
        Context context = page.getContext();
        TermuxAppSharedPreferences prefs = context == null ? null : TermuxAppSharedPreferences.build(context);
        if (prefs == null) return;
        // The preset turns Reduce idle activity on, and off again with it.
        SwitchPreferenceCompat idle = page.findPreference(SettingDeclarations.REDUCE_IDLE.id);
        if (idle != null) PerformanceRows.check(idle, prefs.isLazyModeEnabled());
        SwitchPreferenceCompat refraction = page.findPreference(SettingDeclarations.GLASS_REFRACTION.id);
        SwitchPreferenceCompat liveBlur = page.findPreference(LiveBlurSettingAdapter.ID);
        if (refraction == null && liveBlur == null) return;
        PerformanceRowPolicy.Facts facts = PerformanceRows.facts(context, prefs);
        if (refraction != null) show(refraction, prefs.isFancierGlassEnabled(),
            PerformanceRowPolicy.glassRefraction(facts));
        if (liveBlur != null) show(liveBlur, LiveBlurSwitch.on(context, prefs),
            PerformanceRowPolicy.liveBlur(facts));
    }

    private static void show(@NonNull SwitchPreferenceCompat row, boolean stored,
                             @NonNull PerformanceRowPolicy.Reason reason) {
        TrmxSwitchSummaries.Pair says = TrmxSwitchSummaries.of(row.getKey());
        if (says != null) PerformanceRows.show(row, stored, reason, says.on, says.off);
    }
}
