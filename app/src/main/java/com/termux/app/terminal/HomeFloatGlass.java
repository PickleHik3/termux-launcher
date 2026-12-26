package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TrmxGlass;

/**
 * The numbers a Home float's glass wears. A Home float looks like a Workspace pane: the Windows
 * surface's Opacity, Blur (with its grain) and Tint ({@link TrmxGlass.Worn}); before the look is up
 * it wears the terminal glass's own. Pure arithmetic, so the Live picture's blur, the stored
 * frame, the pane's tint and the gate all answer from one place.
 *
 * <p>{@code windows} is {@code look.wear(Wearer.FLOAT)}, null before the look is up.
 */
public final class HomeFloatGlass {

    private HomeFloatGlass() { }

    /** A float's blur radius, dp. */
    public static int blurDp(@Nullable TrmxGlass.Worn windows, int terminalBlurDp) {
        return windows != null ? Math.max(0, windows.blurDp) : terminalBlurDp;
    }

    /** A float's grain, percent: the Blur stop's. */
    public static int grainPercent(@Nullable TrmxGlass.Worn windows, int terminalGrainPercent) {
        return windows != null ? windows.grainPercent : terminalGrainPercent;
    }

    /** The alpha (0 to 255) of a float's tint: the Windows Opacity. */
    public static int tintAlpha(@NonNull TrmxGlass.Worn windows) {
        return com.termux.app.tiling.desktop.PaneLook.glassAlpha(windows.opacityPercent);
    }
}
