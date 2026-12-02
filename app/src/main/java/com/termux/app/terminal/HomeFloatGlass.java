package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TerlGlass;

/**
 * The numbers a Home float's glass wears. Under Terl a Home float looks like a Workspace window:
 * the Windows surface's Opacity, Blur (with its grain) and Tint ({@link TerlGlass.Worn}); with Terl
 * off it wears the terminal glass's own. Pure arithmetic, so the Live picture's blur, the stored
 * frame, the pane's tint and the gate all answer from one place.
 *
 * <p>{@code windows} is {@code TerlGlass.resolve(TerlSurface.WINDOWS, look)} under Terl, else null.
 */
public final class HomeFloatGlass {

    private HomeFloatGlass() { }

    /** A float's blur radius, dp. */
    public static int blurDp(@Nullable TerlGlass.Worn windows, int terminalBlurDp) {
        return windows != null ? Math.max(0, windows.blurDp) : terminalBlurDp;
    }

    /** A float's grain, percent: under Terl the Blur stop's. */
    public static int grainPercent(@Nullable TerlGlass.Worn windows, int terminalGrainPercent) {
        return windows != null ? windows.grainPercent : terminalGrainPercent;
    }

    /** The alpha (0 to 255) of a float's tint under Terl: the Windows Opacity. */
    public static int tintAlpha(@NonNull TerlGlass.Worn windows) {
        return Math.round(Math.max(0, Math.min(100, windows.opacityPercent)) * 255f / 100f);
    }

    /**
     * Whether a float wears a glass slab. Under Terl it always does while the wall shows the
     * wallpaper (even at Blur 0 the slab carries the Tint and Opacity); else the terminal's own gate.
     */
    public static boolean wearsGlass(boolean terminalGate, boolean terlOn, boolean wallpaperMode) {
        return terlOn && wallpaperMode || terminalGate;
    }
}
