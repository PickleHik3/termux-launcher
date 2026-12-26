package com.termux.app.assistant;

import androidx.annotation.NonNull;

/**
 * Which strips over the composer (the offers, the notice, the answer line) the chat keeps when its
 * room is short, pure. The composer always keeps its full height; the thread gives way first (it
 * takes only what is left), then the strips go one by one in the order given until the top bar,
 * the composer and what is kept fit. They come back as the room grows: decided again on every
 * measure, from their own heights.
 */
final class AssistantFootFit {

    private AssistantFootFit() {}

    /**
     * Fills {@code shown} for {@code stripsPx} (each strip's height with its margins, 0 for one that
     * is gone; in the order they give way).
     *
     * @param roomPx the chat's height
     * @param fixedPx what always stands: the top bar, the composer, the padding
     */
    static void fit(int roomPx, int fixedPx, @NonNull int[] stripsPx, @NonNull boolean[] shown) {
        int total = Math.max(0, fixedPx);
        for (int px : stripsPx) total += Math.max(0, px);
        for (int i = 0; i < stripsPx.length; i++) {
            boolean keep = total <= roomPx || stripsPx[i] <= 0;
            shown[i] = keep;
            if (!keep) total -= stripsPx[i];
        }
    }

    /**
     * How much of strip {@code index} shows while a keyboard ride gives the chat {@code roomPx}: all of
     * it with room, none {@code fadePx} short of it. So one that gives way at a ride's end is gone by
     * then, and one that comes back does as the keyboard makes room, not over what stands above it.
     */
    static float shown(int roomPx, int fixedPx, @NonNull int[] stripsPx, int index, float fadePx) {
        int needed = Math.max(0, fixedPx);
        for (int i = index; i < stripsPx.length; i++) needed += Math.max(0, stripsPx[i]);
        return Math.max(0f, Math.min(1f, 1f - (needed - roomPx) / fadePx));
    }
}
