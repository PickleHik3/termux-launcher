package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * A sideways swipe along a tab group's strip: where the finger's travel and speed on release send
 * the group (the next tab, the previous one, or back where it was), and how far the strip follows
 * the finger meanwhile. Pure.
 */
final class TabSwipe {

    enum Result {
        /** Swiped left: the tab after the shown one. */
        NEXT,
        /** Swiped right: the tab before the shown one. */
        PREVIOUS,
        /** Not far or fast enough, or no tab that way: the shown tab stays. */
        STAY
    }

    /** A swipe this far across the strip (a fraction of its width) changes the tab. */
    static final float DISTANCE_FRACTION = 0.25f;
    /** A flick at least this fast, in dp per second, changes the tab. */
    static final float FLICK_DP_PER_S = 500f;
    /** A flick must still travel this far, in dp. */
    static final float FLICK_MIN_DP = 16f;
    /** How much of the finger's travel the strip follows where there is no tab that way. */
    static final float EDGE_RESISTANCE = 0.25f;

    private TabSwipe() {}

    /**
     * The tab a release asks for: {@code dx} px travelled (negative to the left), {@code vx} px/s,
     * in a strip {@code widthPx} wide at {@code density}, over tab {@code shown} of {@code count}.
     */
    @NonNull
    static Result decide(float dx, float vx, float widthPx, float density, int shown, int count) {
        boolean far = Math.abs(dx) >= widthPx * DISTANCE_FRACTION;
        boolean flick = Math.abs(vx) >= FLICK_DP_PER_S * density && Math.abs(dx) >= FLICK_MIN_DP * density
            && Math.signum(vx) == Math.signum(dx);
        if (!far && !flick) return Result.STAY;
        if (dx < 0f) return shown + 1 < count ? Result.NEXT : Result.STAY;
        if (dx > 0f) return shown > 0 ? Result.PREVIOUS : Result.STAY;
        return Result.STAY;
    }

    /** The tab index a {@link Result} lands on. */
    static int target(int shown, @NonNull Result result) {
        switch (result) {
            case NEXT: return shown + 1;
            case PREVIOUS: return shown - 1;
            default: return shown;
        }
    }

    /** How far the strip is drawn moved for a finger {@code dx} px from where it landed. */
    static float follow(float dx, int shown, int count) {
        boolean none = dx < 0f ? shown + 1 >= count : shown <= 0;
        return none ? dx * EDGE_RESISTANCE : dx;
    }
}
