package com.termux.app.launcher.paging;


/**
 * The dock's page capsules' geometry (the page bar's own look, under its pill): how long each capsule is at a given fractional page
 * position, how much air goes between them, and where each one's centre lands along the strip.
 *
 * <p>One copy for both axes. A row's ticks run across its width and a rail's run down its height,
 * and the arithmetic never learns which — it is given a length and answers in the same units, the
 * way {@link com.termux.app.launcher.az.AzLetterTrack} does for the alphabets bar.
 *
 * <p>The numbers are the dock's own, so a row moved to another edge keeps the indicator it had:
 * the tick nearest the active page widens, everything keys off proximity to the fractional
 * position so the morph is continuous across a swipe, and the gap is constant unless the ticks
 * would not otherwise fit.
 *
 * <p>Pure: no {@code View}, no {@code Canvas}, only densities, pixels and proportions.
 */
public final class PageTickStrip {

    private PageTickStrip() {}

    /** A capsule across the strip. */
    public static final float THICKNESS_DP = 5f;
    /** The band the strip claims across itself: the tick and the air either side of it. */
    public static final float BAND_DP = 9f;

    /** The band a strip claims across itself, which is what its host reserves for it. */
    public static int bandPx(float density) {
        return Math.round(Math.max(0f, density) * BAND_DP);
    }

}
