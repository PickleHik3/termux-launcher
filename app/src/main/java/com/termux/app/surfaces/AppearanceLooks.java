package com.termux.app.surfaces;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.dock.DockLayoutPolicy;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.List;

/**
 * Edit mode's arithmetic (appearance-layout-editor SPEC §3.3–3.4), as pure functions.
 *
 * <p>The Look slider has six stops: the five Looks in {@link SurfacePresets#presets()} order —
 * Clear, Frosted, Tinted, Solid, Liquid — and Custom last; a surface's own value leaves a half at Custom by
 * itself. The ranges and conversions of the cards' controls ({@link Control}) are here too, and
 * the shape no Look sets: Corners and Margin.</p>
 *
 * <p>No views and no {@code Context}, so the rules are held by JVM tests.</p>
 */
public final class AppearanceLooks {

    private AppearanceLooks() {}

    // ------------------------------------------------------------------------------ the slider

    /** The Look ids, in slider order. Held against {@link SurfacePresets#presets()} by a test. */
    static final String[] LOOK_IDS = {"minimal", "frost", "stock", "solid", "liquid"};

    /** Five Looks and Custom. */
    public static final int STOP_COUNT = LOOK_IDS.length + 1;

    /** Custom is the last stop. */
    public static final int CUSTOM_STOP = STOP_COUNT - 1;

    /** The preset id a stop applies, or null at Custom. Out-of-range stops clamp. */
    @Nullable
    public static String presetIdForStop(int stop) {
        int clamped = clamp(stop, 0, CUSTOM_STOP);
        return clamped == CUSTOM_STOP ? null : LOOK_IDS[clamped];
    }

    public static boolean isCustomStop(int stop) {
        return clamp(stop, 0, CUSTOM_STOP) == CUSTOM_STOP;
    }

    /** The shipped preset a stop names, or null at Custom or when the build lacks that id. */
    @Nullable
    public static SurfacePresets.Preset presetForStop(@NonNull List<SurfacePresets.Preset> presets,
                                                     int stop) {
        String id = presetIdForStop(stop);
        if (id == null)
            return null;
        for (SurfacePresets.Preset preset : presets) {
            if (preset.id.equals(id))
                return preset;
        }
        return null;
    }

    // ------------------------------------------------------------------ the controls

    /** Key spacing is the key margin scale, 0.0 to 8.0, in tenths. */
    public static final int KEY_SPACING_MAX_TENTHS = 80;

    /** The dock's visible app buttons. */
    public static final int APP_ICONS_MIN = 3;
    public static final int APP_ICONS_MAX = 10;

    /**
     * The Icon size slider's ends, {@code {min, max}} in dp: the smallest and largest pinned icon
     * the dock draws under the Style on a screen of this density, for a row that stands
     * {@code alone} in its container or shares it. The stored dock height scale
     * moves the icon only between {@link DockLayoutPolicy#minUsefulScale} and
     * {@link DockLayoutPolicy#maxUsefulScale}, so a slider over these ends moves it everywhere.
     */
    @NonNull
    public static int[] iconSizeRangeDp(boolean floating, boolean alone, float density) {
        float d = safeDensity(density);
        return new int[] {
            iconDp(DockLayoutPolicy.iconPxForScale(floating, alone,
                DockLayoutPolicy.minUsefulScale(), d), d),
            iconDp(DockLayoutPolicy.iconPxForScale(floating, alone,
                DockLayoutPolicy.maxUsefulScale(floating), d), d)};
    }

    /** Where the Icon size slider stands for a stored dock height scale: the icon it draws. */
    public static int iconSizeValueFor(boolean floating, boolean alone, float scale,
                                       float density) {
        float d = safeDensity(density);
        int[] range = iconSizeRangeDp(floating, alone, d);
        return clamp(iconDp(DockLayoutPolicy.iconPxForScale(floating, alone,
            DockLayoutPolicy.clampToUsefulScale(floating, scale), d), d), range[0], range[1]);
    }

    private static int iconDp(int px, float density) {
        return Math.round(px / density);
    }

    private static float safeDensity(float density) {
        return density > 0f ? density : 1f;
    }

    // ------------------------------------------------------------------------------ the controls

    /**
     * The global Opacity and Grain, in percent (DECISIONS item 13). Their ranges are the ones the
     * stored values already have (the material curves' clamp and the keyboard grain's ceiling),
     * and cover every Look: Clear 10 / 4, Mist 60 / 8, Tint 46 / 14, Solid 100 / 0.
     */
    public static final int OPACITY_MAX = 100;
    public static final int GRAIN_MAX = 100;

    /**
     * Tint is how much accent colour a surface mixes in, in percent: 0 the Look's own colour, 35
     * the Material blend the Tint Look wears, 100 the accent's container.
     */
    public static final int TINT_MAX = 100;

    /** Blur is one value for every surface, in dp; Glass writes it ({@link GlassControls}). */
    public static final int BLUR_MAX_DP = 48;

    /**
     * Key corners runs to the key cap radius's own ceiling. It writes the radius alone: the old
     * Keys slider also moved key opacity along the same curve, and read as a radius control with
     * the wrong name (2026-10-01). Key opacity is the Look's.
     */
    public static final int KEY_CORNERS_MAX_DP =
        Math.round(TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);

    /** What Soft wallpaper adds: this much dim, and this much blur on the wallpaper itself. */
    public static final int SOFT_DIM = 25;
    public static final int SOFT_BLUR_DP = 12;

    /** The stored {@code wallpaper_backdrop_dim} for Soft and the Dim slider's value. */
    public static int storedDim(boolean soft, int dimSlider) {
        return soft ? clamp(SOFT_DIM + Math.max(0, dimSlider), 0, 100) : clamp(dimSlider, 0, 100);
    }

    /** What the Dim slider shows for a stored dim: with Soft on, only the dim above Soft's own. */
    public static int dimSliderValue(boolean soft, int storedDim) {
        return soft ? clamp(storedDim - SOFT_DIM, 0, dimSliderMax(true))
            : clamp(storedDim, 0, 100);
    }

    /** How far the Dim slider goes: what is left of 100 once Soft has taken its share. */
    public static int dimSliderMax(boolean soft) {
        return soft ? 100 - SOFT_DIM : 100;
    }

    // ------------------------------------------------------------------- Layout's global shape

    /** Corners: one radius for every surface and the terminal, as "All surfaces" had it. */
    public static final int CORNERS_MAX_DP = 40;

    /** Margin: all the air on screen. */
    public static final int MARGIN_MAX_DP = 48;

    public static int cornersDp(int value) {
        return clamp(value, 0, CORNERS_MAX_DP);
    }

    public static int marginDp(int value) {
        return clamp(value, 0, MARGIN_MAX_DP);
    }

    /** Legibility's three segments, in order. */
    private static final TerminalContrastLevel[] LEGIBILITY = {
        TerminalContrastLevel.SOFTER, TerminalContrastLevel.DEFAULT, TerminalContrastLevel.HARDER};

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
