package com.termux.app.controlbar;

/**
 * Where the state morph's two crossfade nodes stand and how much of each shows, pure. The leaving
 * state's parts (recorded once as the morph began) and the arriving state's parts, the reading pill
 * among them, each stand in their own room on the bar's bottom edge at their own rest places; only
 * the nodes' alphas change over the morph. Nothing travels between the two states, so no part
 * crosses another of its own state on the way.
 */
final class ControlBarCrossfade {

    private ControlBarCrossfade() {}

    /** A node's top in the view, px: its room stands on the bottom edge; 0 when it has none (a rail). */
    static float nodeTopPx(int viewHeightPx, int roomPx) {
        return roomPx > 0 ? viewHeightPx - roomPx : 0f;
    }

    /** The leaving node's alpha at the morph's eased fraction {@code shown}. */
    static float leavingAlpha(float shown) {
        return 1f - shown;
    }

    /** The arriving node's alpha at the morph's eased fraction {@code shown}. */
    static float arrivingAlpha(float shown) {
        return shown;
    }
}
