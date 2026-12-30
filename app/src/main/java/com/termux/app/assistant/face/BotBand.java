package com.termux.app.assistant.face;

/**
 * The bot's band: its height and the pitch of its dots (10-bot.md, "The band"). Pure geometry and
 * the one owner of these numbers; the chat's measure reads {@link #compute} and applies the answer.
 *
 * <p>The band is the page's top, above the thread, in every state. Keyboard down it is {@link #SHARE}
 * of the chat's height; keyboard up, the face is half the keyboard-down
 * size, so {@code heightDp} is always the keyboard-down height and the up size is the same however
 * tall the keyboard is. A cell under {@link #CELL_MIN_DP}, or less than
 * {@link #THREAD_MIN_DP} left under the band, means no bot (band 0).
 */
public final class BotBand {

    public static final int COLS = BotRaster.COLS;
    public static final int ROWS = BotRaster.ROWS;
    /** The band's share of the chat's keyboard-down height. */
    public static final double SHARE = 0.40;
    /** What the band leaves the thread at the least; a lower page, as one turned on its side, has no bot. */
    public static final float THREAD_MIN_DP = 220f;
    /** The face's share of the band's smaller side (face3d.js:119). */
    public static final double MARGIN = 0.94;
    public static final float CELL_MAX_DP = 8f;
    public static final float CELL_MIN_DP = 2.5f;
    private static final double STEP_DP = 0.25;

    /** The answer: both numbers in dp, zero when there is no bot. */
    public static final class Result {
        public float bandDp;
        public float cellDp;

        @androidx.annotation.VisibleForTesting
        public boolean visible() {
            return bandDp > 0f && cellDp > 0f;
        }
    }

    private BotBand() {
    }

    /**
     * @param widthDp the chat's inner width
     * @param heightDp the chat's height with the keyboard down
     * @param keyboardUp whether the keyboard is up
     */
    public static Result compute(float widthDp, float heightDp, boolean keyboardUp) {
        Result r = new Result();
        compute(widthDp, heightDp, keyboardUp, r);
        return r;
    }

    public static void compute(float widthDp, float heightDp, boolean keyboardUp, Result out) {
        double downBand = Math.round(SHARE * heightDp);
        double cell = floorStep(Math.min(CELL_MAX_DP,
                Math.min(widthDp * MARGIN / COLS, downBand * MARGIN / ROWS)));
        double band = downBand;
        if (keyboardUp) {
            cell = floorStep(cell / 2.0);
            band = Math.ceil(ROWS * cell / MARGIN);
        }
        if (!(cell >= CELL_MIN_DP) || !(band > 0) || heightDp - downBand < THREAD_MIN_DP) {
            out.bandDp = 0f;
            out.cellDp = 0f;
            return;
        }
        out.bandDp = (float) band;
        out.cellDp = (float) cell;
    }

    private static double floorStep(double v) {
        return Math.floor(v / STEP_DP) * STEP_DP;
    }
}
