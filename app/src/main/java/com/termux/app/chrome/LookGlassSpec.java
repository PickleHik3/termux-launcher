package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * The Look's own glass: the Global values the Looks menu and the Appearance editor's shared layer
 * set, which every surface inherits until it is detached. What Home's widgets wear, so a
 * detached terminal, keyboard, status bar or dock never reaches them.
 *
 * <p>Pure: read from the stored Global numbers, clamped as the surfaces clamp them, with the
 * corner radius's "follow the style" sentinel resolved in the one place it is resolved.</p>
 */
public final class LookGlassSpec {

    /** The blur ceiling every slab shares (the terminal's). */
    public static final int MAX_BLUR_DP = 48;

    /** Whether the launcher stands on the wallpaper, which is where glass can be worn at all. */
    public final boolean wallpaper;
    public final int blurDp;
    public final int opacityPercent;
    public final int grainPercent;
    public final int tintPercent;
    /** Corners, the sentinel resolved. */
    public final int cornerRadiusDp;

    private LookGlassSpec(boolean wallpaper, int blurDp, int opacityPercent, int grainPercent,
                          int tintPercent, int cornerRadiusDp) {
        this.wallpaper = wallpaper;
        this.blurDp = blurDp;
        this.opacityPercent = opacityPercent;
        this.grainPercent = grainPercent;
        this.tintPercent = tintPercent;
        this.cornerRadiusDp = cornerRadiusDp;
    }

    /** The spec for stored Global values; {@code storedCornersDp} may be the -1 sentinel. */
    public static LookGlassSpec of(boolean wallpaper, int blurDp, int opacityPercent,
                                   int grainPercent, int tintPercent, int storedCornersDp) {
        return new LookGlassSpec(wallpaper, clamp(blurDp, 0, MAX_BLUR_DP),
            clamp(opacityPercent, 0, 100), clamp(grainPercent, 0, 100),
            clamp(tintPercent, 0, 100), cornerRadiusDp(storedCornersDp));
    }

    /** The Terminal's Look as stored now; the shipped Global when there is no store to read. */
    public static LookGlassSpec read(@Nullable TermuxAppSharedPreferences preferences) {
        return read(preferences, TermuxAppSharedPreferences.terminalPageId());
    }

    /** One half's Look as stored now (ADR 0013); the shipped Global when there is no store. */
    public static LookGlassSpec read(@Nullable TermuxAppSharedPreferences preferences,
                                     int pageId) {
        if (preferences == null) {
            return of(false, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_BLUR,
                TERMUX_APP.DEFAULT_SURFACE_GLOBAL_OPACITY, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_GRAIN,
                TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT,
                TERMUX_APP.DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS);
        }
        return of(preferences.isUseSystemWallpaperEnabled(),
            preferences.getSurfaceGlobalValue(SurfaceProperty.BLUR, pageId),
            preferences.getSurfaceGlobalValue(SurfaceProperty.OPACITY, pageId),
            preferences.getSurfaceGlobalValue(SurfaceProperty.GRAIN, pageId),
            preferences.getSurfaceGlobalValue(SurfaceProperty.TINT, pageId),
            preferences.getSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS));
    }

    /**
     * One element's glass on one page as stored now (ADR 0017): its own cells where it holds them,
     * Global where it follows; the shipped Global when there is no store.
     */
    public static LookGlassSpec read(@Nullable TermuxAppSharedPreferences preferences,
                                     @NonNull TermuxAppSharedPreferences.SurfaceSlot slot,
                                     int pageId) {
        if (preferences == null) return read(null, pageId);
        return of(preferences.isUseSystemWallpaperEnabled(),
            preferences.getSurfaceValue(slot, SurfaceProperty.BLUR, pageId),
            preferences.getSurfaceValue(slot, SurfaceProperty.OPACITY, pageId),
            preferences.getSurfaceValue(slot, SurfaceProperty.GRAIN, pageId),
            preferences.getSurfaceValue(slot, SurfaceProperty.TINT, pageId),
            preferences.getSurfaceValue(slot, SurfaceProperty.CORNER_RADIUS, pageId));
    }

    /**
     * Global's Corners in dp. The -1 sentinel follows the rounded-surface token, as the chrome's
     * own Corners do: a widget is a card, never the Docked straight edge.
     */
    public static int cornerRadiusDp(int storedDp) {
        return storedDp < 0
            ? TermuxAppSharedPreferences.resolveAutoCornerRadiusDp(null, true)
            : storedDp;
    }

    /** Global's Corners in dp, as stored now. */
    public static int cornerRadiusDp(@Nullable TermuxAppSharedPreferences preferences) {
        return cornerRadiusDp(preferences == null
            ? TERMUX_APP.DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS
            : preferences.getSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS));
    }

    /**
     * This glass with a widget's own Opacity and Blur over the Look's (a negative number keeps
     * the Look's). With its own Blur the glass wears that stop's grain, as a surface holding its
     * own Blur does ({@code grainPercent}; negative keeps the Look's).
     */
    public LookGlassSpec withOwn(int opacityPercent, int blurDp, int grainPercent) {
        if (opacityPercent < 0 && blurDp < 0) return this;
        return new LookGlassSpec(wallpaper,
            blurDp < 0 ? this.blurDp : clamp(blurDp, 0, MAX_BLUR_DP),
            opacityPercent < 0 ? this.opacityPercent : clamp(opacityPercent, 0, 100),
            blurDp < 0 || grainPercent < 0 ? this.grainPercent : clamp(grainPercent, 0, 100),
            tintPercent, cornerRadiusDp);
    }

    /** Whether a slab is worn: on the wallpaper, whatever the blur (tint and grain alone at 0). */
    public boolean slabShown() {
        return wallpaper;
    }

    /** Whether the slab draws the wallpaper's blur, which costs a shared frame at {@link #blurDp}. */
    public boolean wantsBlurFrame() {
        return wallpaper && blurDp > 0;
    }

    /** The Look's surface colour: {@code baseColor}'s hue at the Look's opacity. */
    public int surfaceColor(int baseColor) {
        int alpha = Math.round(opacityPercent / 100f * 255f);
        return (alpha << 24) | (baseColor & 0x00FFFFFF);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof LookGlassSpec)) return false;
        LookGlassSpec that = (LookGlassSpec) other;
        return wallpaper == that.wallpaper && blurDp == that.blurDp
            && opacityPercent == that.opacityPercent && grainPercent == that.grainPercent
            && tintPercent == that.tintPercent && cornerRadiusDp == that.cornerRadiusDp;
    }

    @Override
    public int hashCode() {
        int hash = wallpaper ? 1 : 0;
        hash = 31 * hash + blurDp;
        hash = 31 * hash + opacityPercent;
        hash = 31 * hash + grainPercent;
        hash = 31 * hash + tintPercent;
        return 31 * hash + cornerRadiusDp;
    }
}
