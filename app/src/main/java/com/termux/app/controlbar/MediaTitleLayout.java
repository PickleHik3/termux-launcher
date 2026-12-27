package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * Now playing on one line ({@link DockItemForm.Form#MEDIA_TITLE}), pure: where the cover and the
 * title stand in the item's pill, how the title moves, and the bars behind them. A title longer than
 * its room rests at its start, goes round once at {@link #SPEED_DP} and rests again; one that fits
 * stands still. Lengths are px. The pill's own measures go by the bar's scaled {@code density}; how
 * fast a title goes and how wide its edges fade by the screen's, so every bar's title is as quick.
 */
final class MediaTitleLayout {

    /** How fast the title goes, dp a second: two whole pixels a frame on a 420 dpi phone. */
    static final float SPEED_DP = 23f;
    /** How long the title stands at its start before each pass, ms. */
    static final long REST_MS = 3000L;
    /** The time between two of its frames, ms: 30 a second, which 60, 90 and 120 Hz divide evenly. */
    static final long FRAME_MS = 33L;
    /** Between the title's end and its start coming round again, dp. */
    static final float ROUND_GAP_DP = 30f;
    /** Over how much of each end the title fades where it goes on past it, dp. */
    static final float FADE_DP = 9f;
    /** How many steps the fade at the title's start comes in by as the title sets off. */
    static final int FADE_STEPS = 6;

    /** The cover's air above, below and at its side, as a share of the pill's height. */
    private static final float ART_AIR = 0.115f;
    /** Between the cover and the title, and the title's room from the pill's ends. */
    private static final float ART_GAP_DP = 6.5f;
    private static final float END_DP = 10.5f;
    private static final float START_DP = 12.5f;
    /** With less room than this there is no title: the cover stands alone, in the pill's middle. */
    private static final float LEAST_TITLE_DP = 24f;

    /** A bar's width as asked, between two bars, and its height at rest. */
    private static final float BAR_DP = 4f;
    private static final float BAR_GAP_DP = 3.2f;
    static final float BAR_REST_DP = 4f;
    /** How far the bars stand in from the pill's ends, and from its top and bottom as a share of its height. */
    private static final float BARS_SIDE_DP = 9.4f;
    private static final float BARS_AIR = 0.12f;
    private static final int LEAST_BARS = 4;

    /** The cover, a circle's box. */
    @NonNull final RectF art = new RectF();
    /** The title's room; empty when the cover stands alone. */
    @NonNull final RectF title = new RectF();
    /** The bars' room, how many stand in it, and how wide each is and the next one after it. */
    @NonNull final RectF bars = new RectF();
    int barCount;
    float barWidth;
    float barStep;

    /**
     * Places the parts in {@code pill}. {@code open} is how far the card with the cover has taken over,
     * 0 to 1: the title then starts where the cover stood. A cover that stands alone stays.
     */
    void place(@NonNull RectF pill, float density, float open) {
        float height = pill.height();
        float air = height * ART_AIR;
        float side = Math.max(0f, Math.min(height - 2f * air, pill.width() - 2f * air));
        float top = pill.centerY() - side / 2f;
        float beside = pill.left + air + side + ART_GAP_DP * density;
        float end = pill.right - END_DP * density;
        if (end - beside < LEAST_TITLE_DP * density) {
            art.set(pill.centerX() - side / 2f, top, pill.centerX() + side / 2f, top + side);
            title.setEmpty();
        } else {
            art.set(pill.left + air, top, pill.left + air + side, top + side);
            float alone = pill.left + START_DP * density;
            title.set(beside + (Math.min(alone, beside) - beside) * open, pill.top, end, pill.bottom);
        }
        float across = Math.min(BARS_SIDE_DP * density, pill.width() / 4f);
        bars.set(pill.left + across, pill.top + height * BARS_AIR, pill.right - across, pill.bottom - height * BARS_AIR);
        float gap = BAR_GAP_DP * density;
        barCount = Math.max(LEAST_BARS, (int) ((bars.width() + gap) / (BAR_DP * density + gap)));
        barWidth = Math.max(1f, (bars.width() - gap * (barCount - 1)) / barCount);
        barStep = barWidth + gap;
    }

    /** Bar {@code index}'s level from the bands of the sound: between two of them, or with fewer bars than bands the louder. */
    static float barLevel(@NonNull float[] bands, int index, int count) {
        float at = (index + 0.5f) * bands.length / count - 0.5f;
        int low = Math.max(0, Math.min(bands.length - 1, (int) Math.floor(at)));
        int high = Math.min(bands.length - 1, low + 1);
        if (count <= bands.length) return Math.max(bands[low], bands[high]);
        return bands[low] + (bands[high] - bands[low]) * Math.max(0f, at - low);
    }

    /** How far the title goes before its start stands where it did, for a title {@code textPx} long. */
    static float roundPx(float textPx, float density) {
        return textPx + ROUND_GAP_DP * density;
    }

    private static long passMs(float roundPx, float density) {
        return Math.max(1L, (long) Math.ceil(roundPx / (SPEED_DP * density) * 1000f));
    }

    /** How far the title has gone {@code elapsedMs} after it came to rest at its start, whole px; 0 while it rests. */
    static float gonePx(long elapsedMs, float roundPx, float density) {
        long going = Math.max(0L, elapsedMs) % (REST_MS + passMs(roundPx, density)) - REST_MS;
        return going <= 0L ? 0f : Math.min(roundPx, Math.round(going / 1000f * SPEED_DP * density));
    }

    /** When the title next moves, ms from {@code elapsedMs}: what is left of its rest, or a frame. */
    static long nextMs(long elapsedMs, float roundPx, float density) {
        long rest = REST_MS - Math.max(0L, elapsedMs) % (REST_MS + passMs(roundPx, density));
        return rest > 0L ? rest : FRAME_MS;
    }

    /**
     * How much of the fade at the title's start is in, 0 to {@link #FADE_STEPS}: none at rest, whole
     * once the title has gone the fade's length, and out again as it comes round.
     */
    static int fadeStep(float gonePx, float roundPx, float density) {
        float past = Math.min(gonePx, roundPx - gonePx);
        return Math.max(0, Math.min(FADE_STEPS, Math.round(FADE_STEPS * past / (FADE_DP * density))));
    }
}
