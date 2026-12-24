package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

import static com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.clamp01;
import static com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.lerp;
import static com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.ramp;

/**
 * How the in-app keyboard leaves as the drawer's plane passes over it, for both Dock styles.
 *
 * <p>Nothing here relayouts anything: every value is a translation, a clip or an alpha for a view
 * that keeps its measured bounds. The keyboard's band and its gap to the Dock are measured once at
 * the start of a drag and passed back in on every frame.
 *
 * <ul>
 *   <li><b>Docked</b> slides the keyboard down by its height and fades it.
 *   <li><b>Floating</b> keeps the gap to the plane: the keyboard's top is pinned to
 *       {@code planeBottom + capturedGap} and it shrinks from the top as the plane's bottom edge
 *       comes down. Nothing translates, so its bottom padding survives, and the fade is held back
 *       until the plane has nearly swallowed it.
 * </ul>
 */
public final class AppDrawerKeyboardChoreography {

    private static final float DOCKED_SLIDE_START = 0.05f;
    private static final float DOCKED_SLIDE_END = 0.55f;
    private static final float DOCKED_FADE_START = 0.35f;
    private static final float DOCKED_FADE_END = 0.60f;

    /** Floating: the card is still there, shrinking, long after Docked's has gone. */
    private static final float FLOATING_FADE_START = 0.60f;
    private static final float FLOATING_FADE_END = 0.92f;

    private AppDrawerKeyboardChoreography() {}

    /** The keyboard's measured band, in host coordinates. */
    public static final class Band {

        public final float topPx;
        public final float heightPx;

        public Band(float topPx, float heightPx) {
            this.topPx = topPx;
            this.heightPx = Math.max(0f, heightPx);
        }
    }

    /** What one frame writes to the keyboard. */
    public static final class Result {

        public final float translationY;
        /** Pixels clipped off the top of the band; 0 means it draws whole. */
        public final float clipTopPx;
        public final float alpha;

        Result(float translationY, float clipTopPx, float alpha) {
            this.translationY = translationY;
            this.clipTopPx = clipTopPx;
            this.alpha = alpha;
        }
    }

    /**
     * @param floating      the Floating Style ({@code ResolvedArrangement#floating})
     * @param progress      0 = Dock, 1 = full drawer
     * @param keyboard      the keyboard's band, captured at the start of the drag
     * @param capturedGapPx the keyboard's top less the Dock's bottom, captured with it
     * @param planeBottomPx the plane's bottom edge now (Floating only)
     */
    @NonNull
    public static Result resolve(boolean floating, float progress, @NonNull Band keyboard,
                                 float capturedGapPx, float planeBottomPx) {
        float p = clamp01(progress);
        if (!floating) {
            return new Result(keyboard.heightPx * ramp(p, DOCKED_SLIDE_START, DOCKED_SLIDE_END), 0f,
                1f - ramp(p, DOCKED_FADE_START, DOCKED_FADE_END));
        }
        // An absolute pin rather than a fraction of p: at p = 0 the plane's bottom is the Dock's,
        // so the shift is exactly 0 and the keyboard is untouched.
        return new Result(0f, Math.max(0f, planeBottomPx + capturedGapPx - keyboard.topPx),
            1f - ramp(p, FLOATING_FADE_START, FLOATING_FADE_END));
    }

    /**
     * Blends the keyboard back toward its untouched state as the drawer's search is revealed.
     *
     * <p>The reveal runs independently of the drawer's own motion: the drawer is open, its progress
     * pinned at 1, when a keystroke brings the keyboard up <em>through</em> the plane. At reveal 0
     * the result is the input bit for bit, so every frame goes through here; at 1 nothing is
     * translated or clipped and the alpha is full.
     *
     * @param reveal 0 = no keyboard, 1 = keyboard fully revealed
     */
    @NonNull
    public static Result blendTowardIdentity(@NonNull Result result, float reveal) {
        float k = clamp01(reveal);
        float keep = 1f - k;
        return new Result(result.translationY * keep, result.clipTopPx * keep,
            lerp(result.alpha, 1f, k));
    }
}
