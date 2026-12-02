package com.termux.app.tiling.desktop;

import com.termux.app.chrome.ConcentricCorner;
import com.termux.app.look.TerlGlass;

/**
 * The window header's capsules as the look has them: their corner is the window's, concentric
 * (less the header's padding), and their ground takes the Windows Opacity at the sheets' floor so
 * labels stay readable. They take no glass of their own: they sit on the window's blurred glass.
 */
final class HeaderCapsule {
    /** The least a capsule's corner is, in dp. */
    static final float MIN_RADIUS_DP = ConcentricCorner.MIN_RADIUS_DP;

    private HeaderCapsule() {}

    /**
     * A capsule's corner, px: the window's corner less {@code padPx}, at least 4 dp, at most half
     * the capsule's height.
     */
    static float radiusPx(float windowCornerPx, float padPx, float capsuleHeightPx, float density) {
        return ConcentricCorner.radiusPx(windowCornerPx, padPx, capsuleHeightPx, density);
    }

    /** A capsule's ground alpha (0..255) for the Windows Opacity, floored like a sheet's. */
    static int groundAlpha(int windowsOpacityPercent) {
        int percent = TerlGlass.sheetOpacityPercent(Math.min(100, windowsOpacityPercent));
        return Math.round(percent * 255f / 100f);
    }
}
