package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The numbers the local API speaks of a pane in: the share a caller may ask for with
 * {@code launcherctl pane open --size 0.4}, and the cells the pane records report back.
 */
public final class PanePlacementPolicy {

    /** The smallest share either side of a split may be given, and the largest. */
    public static final float MIN_SHARE = 0.1f;
    public static final float MAX_SHARE = 0.9f;
    private PanePlacementPolicy() {}

    /** Whether {@code size} is a share a caller may ask for: finite and within the bounds. */
    public static boolean isValidShare(double size) {
        return !Double.isNaN(size) && size >= MIN_SHARE - 1e-6 && size <= MAX_SHARE + 1e-6;
    }

    /**
     * A pane's place in cells — {left, top, columns, rows} — from its fractional bounds in a pane
     * area {@code areaColumns} by {@code areaRows} cells. Each edge is rounded on its own, so two
     * panes sharing a divider report the same cell for it and the columns of a row of panes add
     * up to the area's. Null when the area has not been measured.
     */
    @Nullable
    public static int[] cellGeometry(@NonNull float[] fraction, int areaColumns, int areaRows) {
        if (areaColumns <= 0 || areaRows <= 0) return null;
        int left = Math.round(clamp01(fraction[0]) * areaColumns);
        int top = Math.round(clamp01(fraction[1]) * areaRows);
        int right = Math.round(clamp01(fraction[2]) * areaColumns);
        int bottom = Math.round(clamp01(fraction[3]) * areaRows);
        return new int[]{left, top, Math.max(0, right - left), Math.max(0, bottom - top)};
    }

    /** How many whole cells of {@code cellPixels} fit in {@code pixels}; 0 when either is unknown. */
    public static int cellsIn(int pixels, int cellPixels) {
        return pixels <= 0 || cellPixels <= 0 ? 0 : pixels / cellPixels;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
