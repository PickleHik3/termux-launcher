package com.termux.app.terminal.extrakeys;

import androidx.annotation.NonNull;

import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.page.PageKind;
import com.termux.app.wall.WallPageTransition;

/**
 * Where the extra-keys bar's two key rows stand while the wall slides between two pages whose
 * key sets differ: the leaving page's row goes out with the leaving page and the arriving page's
 * row comes in with the arriving page, each posed exactly as the wall poses its page
 * ({@link WallPageTransition#pose}), so Slide, Fade, Depth, Stack and Carousel keep the keys with
 * their page. Only the translation and the alpha are taken: the bar's glass stays still and
 * clips both rows.
 *
 * <p>Pure and reused: {@link #at} writes the four numbers into this object and allocates
 * nothing.
 */
public final class ExtraKeysRidePose {

    /** The leaving row's translation from its rest, in px, and its alpha. */
    public float leavingTx;
    public float leavingAlpha = 1f;
    /** The arriving row's translation from its rest, in px, and its alpha. */
    public float arrivingTx;
    public float arrivingAlpha = 1f;

    private final HomePageTransition.Transform mScratch = new HomePageTransition.Transform();

    /**
     * The two rows for a wall {@code wallWidthPx} wide on which the arriving page has come
     * {@code share} of the way in (0 the leaving page alone on screen, 1 the arriving one), from
     * the right when {@code arrivingFromRight}. {@code chosen} is Settings' page transition; a
     * page whose picture is a live surface (the Display) only slides, as the wall draws it.
     */
    public void at(@NonNull HomePageTransition chosen, @NonNull PageKind leaving,
                   @NonNull PageKind arriving, float share, boolean arrivingFromRight,
                   int wallWidthPx) {
        float s = share < 0f ? 0f : share > 1f ? 1f : share;
        float side = arrivingFromRight ? 1f : -1f;
        float w = Math.max(0, wallWidthPx);
        WallPageTransition.pose(effectOf(chosen, leaving), -side * s * w, wallWidthPx, true,
            mScratch);
        leavingTx = mScratch.translationX;
        leavingAlpha = mScratch.alpha;
        WallPageTransition.pose(effectOf(chosen, arriving), side * (1f - s) * w, wallWidthPx,
            true, mScratch);
        arrivingTx = mScratch.translationX;
        arrivingAlpha = mScratch.alpha;
    }

    /** The effect the wall draws {@code page} with: the Display's live surface only slides. */
    @NonNull
    static HomePageTransition effectOf(@NonNull HomePageTransition chosen, @NonNull PageKind page) {
        return WallPageTransition.effectFor(chosen, page == PageKind.DISPLAY);
    }
}
