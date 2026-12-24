package com.termux.app.fragments.settings.termux;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.chrome.FancierGlassPolicy;

/**
 * Why a Smoother motion row on Battery &amp; performance is greyed, if it is.
 *
 * <p>A preset that owns the row is asked first: the Low-memory preset owns what it wrote, and
 * Reduce idle activity (on by hand or through the preset) turns the glass off at runtime without
 * writing its switch. Only then what the phone or the wallpaper lacks. Pure: facts in, one reason
 * out, so the order is testable without a screen.
 */
public final class PerformanceRowPolicy {

    /** What the row says under its title when it cannot be flipped; {@link #NONE} when it can. */
    public enum Reason {
        NONE(0),
        SET_BY_LOW_MEMORY_PRESET(R.string.settings_performance_set_by_preset),
        OFF_WHILE_IDLE_REDUCED(R.string.settings_performance_off_while_idle),
        NEEDS_ANDROID_13(R.string.settings_performance_needs_android_13),
        NEEDS_PICKED_WALLPAPER(R.string.settings_performance_needs_picked_wallpaper),
        NEEDS_WALLPAPER(R.string.settings_performance_needs_wallpaper);

        /** The reason in words; 0 for {@link #NONE}. */
        @StringRes final int textRes;

        Reason(@StringRes int textRes) {
            this.textRes = textRes;
        }

        boolean enabled() {
            return this == NONE;
        }

        /**
         * The row reads as off whatever is stored, because its effect is off; the stored choice
         * comes back when the reason ends. A value the preset wrote is the stored one.
         */
        boolean shownOff() {
            return this != NONE && this != SET_BY_LOW_MEMORY_PRESET;
        }
    }

    /** What the page reads once per refresh. */
    public static final class Facts {
        final int sdkInt;
        final boolean idleReduced;
        final boolean lowMemoryPreset;
        final boolean managedWallpaperOnScreen;
        final boolean glassRefractionOn;
        final boolean wallpaperModeOn;

        Facts(int sdkInt, boolean idleReduced, boolean lowMemoryPreset,
              boolean managedWallpaperOnScreen, boolean glassRefractionOn, boolean wallpaperModeOn) {
            this.sdkInt = sdkInt;
            this.idleReduced = idleReduced;
            this.lowMemoryPreset = lowMemoryPreset;
            this.managedWallpaperOnScreen = managedWallpaperOnScreen;
            this.glassRefractionOn = glassRefractionOn;
            this.wallpaperModeOn = wallpaperModeOn;
        }
    }

    private PerformanceRowPolicy() {}

    @NonNull
    public static Reason glassRefraction(@NonNull Facts facts) {
        if (facts.idleReduced) return Reason.OFF_WHILE_IDLE_REDUCED;
        return glassUnavailable(facts);
    }

    /**
     * Live blur also plays Video and Shader wallpapers, and only Reduce idle activity stops those:
     * while the glass alone cannot follow, the row stays free and {@link #liveBlurOnSummary} says so.
     */
    @NonNull
    public static Reason liveBlur(@NonNull Facts facts) {
        if (facts.idleReduced) return Reason.OFF_WHILE_IDLE_REDUCED;
        return FancierGlassPolicy.offered(facts.sdkInt) ? Reason.NONE : Reason.NEEDS_ANDROID_13;
    }

    /** What Live blur gives while it is on: all of it, or the wallpapers alone and what holds the glass back. */
    @StringRes
    public static int liveBlurOnSummary(@NonNull Facts facts) {
        if (facts.lowMemoryPreset) return R.string.settings_performance_live_blur_on_low_memory;
        if (!facts.wallpaperModeOn || glassUnavailable(facts) != Reason.NONE)
            return R.string.settings_performance_live_blur_on_other_wallpaper;
        return facts.glassRefractionOn ? R.string.settings_performance_live_blur_on
            : R.string.settings_performance_live_blur_on_no_refraction;
    }

    @NonNull
    static Reason wallpaperParallax(@NonNull Facts facts) {
        if (facts.lowMemoryPreset) return Reason.SET_BY_LOW_MEMORY_PRESET;
        return facts.wallpaperModeOn ? Reason.NONE : Reason.NEEDS_WALLPAPER;
    }

    @NonNull
    static Reason cursorTrail(@NonNull Facts facts) {
        return facts.lowMemoryPreset ? Reason.SET_BY_LOW_MEMORY_PRESET : Reason.NONE;
    }

    @NonNull
    static Reason terminalEffect(@NonNull Facts facts) {
        return facts.lowMemoryPreset ? Reason.SET_BY_LOW_MEMORY_PRESET : Reason.NONE;
    }

    /** The phone and the wallpaper, in {@link FancierGlassPolicy}'s own terms. */
    @NonNull
    private static Reason glassUnavailable(@NonNull Facts facts) {
        if (!FancierGlassPolicy.offered(facts.sdkInt)) return Reason.NEEDS_ANDROID_13;
        if (!FancierGlassPolicy.flippable(facts.sdkInt, facts.managedWallpaperOnScreen))
            return Reason.NEEDS_PICKED_WALLPAPER;
        return Reason.NONE;
    }
}
