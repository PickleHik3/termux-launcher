package com.termux.app.tiling.desktop;

import com.termux.app.look.TerlGlass;

/**
 * The window header's capsules as the look has them: their corner is the window's, concentric
 * (less the header's padding), and their ground takes the Windows Opacity at the sheets' floor so
 * labels stay readable. They take no glass of their own: they sit on the window's blurred glass.
 */
final class HeaderCapsule {
    /** The least a capsule's corner is, in dp. */
    static final float MIN_RADIUS_DP = 4f;

    private HeaderCapsule() {}

    /**
     * A capsule's corner, px: the window's corner less {@code padPx}, at least 4 dp, at most half
     * the capsule's height.
     */
    static float radiusPx(float windowCornerPx, float padPx, float capsuleHeightPx, float density) {
        float r = Math.max(windowCornerPx - padPx, MIN_RADIUS_DP * density);
        return Math.min(r, Math.max(0f, capsuleHeightPx / 2f));
    }

    /** A capsule's ground alpha (0..255) for the Windows Opacity, floored like a sheet's. */
    static int groundAlpha(int windowsOpacityPercent) {
        int percent = Math.max(TerlGlass.SHEETS_OPACITY_FLOOR_PERCENT, Math.min(100, windowsOpacityPercent));
        return Math.round(percent * 255f / 100f);
    }
}
