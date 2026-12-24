package com.termux.app.place;

import androidx.annotation.NonNull;

/**
 * How much of a place's height the terminal keeps, however much the chrome asks for: the ceiling
 * the accessory stack is held under.
 *
 * <p>The floor is a share of the screen in landscape and a flat dp in portrait, deliberately. A
 * portrait screen has never run out of height, so the 72dp slice it has always kept is the whole
 * story there. Landscape is the short axis: a floor in dp that is comfortable on a 2400px screen
 * is most of a 600px one, so the floor there is a fraction of what the place actually has, capped
 * at the point where more terminal stops being the thing the screen is short of.
 */
public final class CanvasBudgetPolicy {

    private CanvasBudgetPolicy() {}

    /**
     * The slice of a portrait screen the terminal has always been left, in dp. Also the floor under
     * the landscape share, so a screen short enough for the share to fall below it keeps this much.
     */
    public static final float CANVAS_FLOOR_DP = 72f;

    /** What a landscape place keeps for its canvas, as a share of its height. */
    public static final float LANDSCAPE_CANVAS_SHARE = 0.35f;

    /**
     * Where the landscape share stops growing, in dp. Past this the screen is not short of terminal
     * any more and the chrome may have the rest — a tablet held sideways is not the case this
     * exists for.
     */
    public static final float LANDSCAPE_CANVAS_FLOOR_MAX_DP = 200f;

    /**
     * What the canvas is held to on a place of this height, in pixels. Landscape reads a share of
     * the container, bounded below by the flat portrait slice and above by
     * {@link #LANDSCAPE_CANVAS_FLOOR_MAX_DP}; portrait is that flat slice and nothing else.
     *
     * <p>Never more than the container: a floor taller than the screen would leave less than
     * nothing for everything else.
     */
    public static int canvasFloorPx(int containerHeightPx, @NonNull PlaceOrientation orientation,
                                    float density) {
        int container = Math.max(0, containerHeightPx);
        float scale = Math.max(0f, density);
        int flat = Math.round(CANVAS_FLOOR_DP * scale);
        int floor = flat;
        if (orientation == PlaceOrientation.LANDSCAPE) {
            int share = Math.round(container * LANDSCAPE_CANVAS_SHARE);
            floor = Math.max(flat, Math.min(share, Math.round(LANDSCAPE_CANVAS_FLOOR_MAX_DP * scale)));
        }
        return Math.min(container, floor);
    }
}
