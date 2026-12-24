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
    /** A capsule's corner radius: a full cap, so it is derived from the thickness. */
    public static final float CORNER_RADIUS_DP = THICKNESS_DP / 2f;
    /** The air between two capsules, before the fit-to-length squeeze. */
    public static final float GAP_DP = 6f;
    /** The band the strip claims across itself: the tick and the air either side of it. */
    public static final float BAND_DP = 9f;

    /** The band a strip claims across itself, which is what its host reserves for it. */
    public static int bandPx(float density) {
        return Math.round(Math.max(0f, density) * BAND_DP);
    }

    /**
     * A capsule at rest, as a fraction of the ink's opacity, and the one under the active page at
     * full. Everything keys off proximity to the fractional position, so the morph is continuous
     * across a swipe and two adjacent capsules share it at the midpoint.
     *
     * <p>How muted a resting capsule <em>looks</em>, not how faint it is allowed to be.</p>
     */
    public static final float INACTIVE_ALPHA = 0.50f;

    /** A capsule's opacity at that proximity: muted at rest, full at the active page. */
    public static float alphaFor(float proximity) {
        float p = Math.max(0f, Math.min(1f, proximity));
        return INACTIVE_ALPHA + ((1f - INACTIVE_ALPHA) * p);
    }

}
