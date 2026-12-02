package com.termux.app.tiling.desktop;

import com.termux.app.chrome.ConcentricCorner;

/**
 * A capsule inside a window's titlebar (the shown tab's lit ground): its corner is the window's,
 * concentric (less the bar's inset).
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
}
