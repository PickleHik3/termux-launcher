package com.termux.app.chrome;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.LookGrid;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

/**
 * The glass the sheets wear (ADR 0031): the app drawer, folders, anchored and long-press menus,
 * the command palette and notices. They hold no look of their own: they wear the Dock's own Opacity
 * and Blur where it holds them, else Global's ({@link com.termux.app.look.TrmxSurface#valuesFrom}),
 * with one floor on Opacity so text over a busy page stays readable when that is very clear. Tint,
 * Corners and the rest are Global's.
 *
 * <p>The Home float (the floating terminal window) is not a sheet: it wears {@link #global} with
 * no floor.</p>
 */
public final class SheetGlass {

    /**
     * The floor on a sheet's opacity, in percent: the one place it is set, read by every sheet.
     * PROVISIONAL: the developer picks the real number on pong.
     */
    public static final int OPACITY_FLOOR_PERCENT = com.termux.app.look.TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT;

    private SheetGlass() {}

    /**
     * Whether a glass at {@code blurDp} and {@code opacityPercent} samples the stored wallpaper
     * frame: whenever its tint lets some of it through, at any Blur. At no Blur the frame is the
     * wallpaper itself, the capture the cache already holds, so Prism's glass bends the wallpaper
     * where no Live picture is granted instead of drawing only its rim. An opaque Trmx sheet shows
     * none of it, so none is sampled or held (round 5 review P3-1).
     */
    public static boolean samplesBackdrop(int blurDp, int opacityPercent) {
        return blurDp >= 0 && opacityPercent < 100;
    }

    /**
     * Whether a glass at {@code opacityPercent} asks for the Live picture of what is beneath it:
     * whenever its tint lets anything through, at any Blur, as a Home widget card's does. At no
     * Blur the picture is drawn sharp, and the slab's bend, edge and shine still show on it, as
     * they do on the stored frame ({@link #samplesBackdrop}).
     */
    public static boolean asksLive(int opacityPercent) {
        return opacityPercent < 100;
    }

    /**
     * Trmx's glass spec for a surface (the activity's {@code trmxGlass}): the material at the
     * surface's {@code blurDp} and {@code opacityPercent} (a sheet's already floored,
     * {@link com.termux.app.look.Wearer#SHEET}), the material rim the Trmx look says ({@code TrmxGlass.Worn.rim}), cut to its own outline, and
     * {@code grainPercent} of grain ({@code TrmxGlass.Worn#grainAt}: the Grain stop's, else it
     * moves with Blur).
     */
    @NonNull
    public static GlassStack.Spec trmxSpec(float radiusPx, @Nullable GlassRefraction.Look fancier,
                                           int blurDp, int opacityPercent, int grainPercent,
                                           boolean rim) {
        return GlassStack.Spec.of(blurDp, opacityPercent / 100f, 0, radiusPx, fancier)
            .withGrain(grainPercent)
            .withRim(rim).withOwnOutline(true);
    }

    /** Global's opacity as a sheet draws it: Global's own above the floor, else the floor. */
    public static int opacityPercent(int globalPercent) {
        return Math.max(OPACITY_FLOOR_PERCENT, globalPercent);
    }

    /** Global's glass as it is, from {@code grid}: no floor (the Home float's). */
    @NonNull
    public static ElementGlass global(@NonNull LookGrid grid) {
        return ElementGlass.resolve(grid, null, -1);
    }

    /** {@link #global(LookGrid)} over the live store; the shipped look when there is none. */
    @NonNull
    public static ElementGlass global(@Nullable TermuxAppSharedPreferences preferences) {
        return ElementGlass.of(preferences, null, -1);
    }

    /** What a sheet wears: Global's glass with its opacity at or above the floor. */
    @NonNull
    public static ElementGlass of(@NonNull LookGrid grid) {
        return global(grid).withOpacityFloor(OPACITY_FLOOR_PERCENT);
    }

    /** {@link #of(LookGrid)} over the live store; the shipped look when there is none. */
    @NonNull
    public static ElementGlass of(@Nullable TermuxAppSharedPreferences preferences) {
        return global(preferences).withOpacityFloor(OPACITY_FLOOR_PERCENT);
    }

    /**
     * A sheet's whole-surface material from {@code glass}: {@link #of} at its tint opacity and grain,
     * {@code cornerRadiusPx} and the rim when {@code rim} and Global keeps one. A screen that covers
     * the window (Overview) passes 0 and false. With no store it wears the floor and the shipped grain.
     */
    @NonNull
    public static Drawable surface(@NonNull GlassSurfaceFactory glass,
                                   @Nullable TermuxAppSharedPreferences preferences,
                                   float cornerRadiusPx, boolean rim) {
        ElementGlass sheets = of(preferences);
        float alpha = preferences != null ? sheets.tintAlpha() : OPACITY_FLOOR_PERCENT / 100f;
        int grain = preferences != null ? sheets.grainPercent
            : TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN;
        return glass.forElement(sheets).surface(alpha, 0f, 1f, false, grain, cornerRadiusPx,
            rim && !sheets.rimOff(), null, sheets.tintPercent);
    }
}
