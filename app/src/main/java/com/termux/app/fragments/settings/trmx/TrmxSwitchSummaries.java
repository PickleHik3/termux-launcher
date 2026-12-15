package com.termux.app.fragments.settings.trmx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.settings.LiveBlurSettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.util.HashMap;
import java.util.Map;

/**
 * The switches whose line says what they give when on and what they give up when off, read by
 * {@link TrmxSettingRows} when it builds a switch: Battery &amp; performance's glass and motion
 * rows, where a person decides what to trade for battery. Any other switch shows its setting's
 * one-line description in both states.
 */
final class TrmxSwitchSummaries {

    private TrmxSwitchSummaries() {}

    /** A switch's two lines. */
    static final class Pair {
        @StringRes final int on;
        @StringRes final int off;

        Pair(@StringRes int on, @StringRes int off) {
            this.on = on;
            this.off = off;
        }
    }

    private static final Map<String, Pair> BY_ID = new HashMap<>();

    static {
        BY_ID.put(SettingDeclarations.GLASS_REFRACTION.id, new Pair(
            R.string.settings_performance_glass_refraction_on,
            R.string.settings_performance_glass_refraction_off));
        BY_ID.put(LiveBlurSettingAdapter.ID, new Pair(
            R.string.settings_performance_live_blur_on,
            R.string.settings_performance_live_blur_off));
        BY_ID.put(SettingDeclarations.LIVE_WINDOWS.id, new Pair(
            R.string.settings_performance_live_windows_on,
            R.string.settings_performance_live_windows_off));
    }

    /** {@code id}'s two lines, or null for a switch that shows its description in both states. */
    @Nullable
    static Pair of(@NonNull String id) {
        return BY_ID.get(id);
    }
}
