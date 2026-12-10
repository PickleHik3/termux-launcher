package com.termux.app.launcher.az;

/**
 * How the A-Z item draws its letters when its cells are too few for all of them at a readable
 * pitch (az-engine spec, decision 2): every {@code group}-th letter stands, the letters between
 * them are one dot, and the letters a thumb is near fan out to the pitch that reads, so the finger
 * always sees the letter it is on. Touch is untouched by the fold: {@link AzLetterTrack} still
 * divides the whole track evenly by the letters.
 *
 * <p>Pure: no {@code View}, no {@code Canvas}; the item turns the answers into glyphs.
 */
public final class AzFold {

    /** The fewest cells the item stands in: three hold the letters folded to about every third. */
    public static final int MIN_CELLS = 3;

    /** A standing letter and the dot after it need this many letter pitches of room. */
    static final float STANDING_ROOM = 1.5f;

    /** Letters either side of the thumb that are fanned to the full pitch. */
    public static final float FAN_RADIUS = 2f;

    /** Slots past the fan over which the fan lets go of the letters (and of their shift). */
    public static final float FAN_FALLOFF = 3f;

    private AzFold() {}

    /**
     * How many letters one standing letter stands for: 1 when the track gives each letter
     * {@code minPitchPx}; else enough that a standing letter and the dot after it have room.
     *
     * @param trackPx    the track's length along the letters, px
     * @param count      how many letters the item holds
     * @param minPitchPx the pitch a letter reads at: its glyph's width, from the text size
     */
    public static int group(float trackPx, int count, float minPitchPx) {
        if (count <= 1 || !(minPitchPx > 0f)) return 1;
        float slot = AzLetterTrack.slotSizePx(trackPx, count);
        if (slot >= minPitchPx) return 1;
        int group = (int) Math.ceil(STANDING_ROOM * minPitchPx / slot);
        return Math.max(2, Math.min(count, group));
    }

    /** Whether letter {@code index} stands at rest in a fold of {@code group}. */
    public static boolean standsAtRest(int index, int group) {
        return group <= 1 || index % group == 0;
    }

    /**
     * Where the dot for the letters hidden after standing letter {@code index} stands, as a letter
     * index (the middle of the hidden run); NaN when none are hidden after it.
     */
    public static float dotAfter(int index, int group, int count) {
        if (group <= 1 || index % group != 0) return Float.NaN;
        int first = index + 1;
        int last = Math.min(index + group - 1, count - 1);
        return first > last ? Float.NaN : (first + last) / 2f;
    }

    /**
     * How much of the fan a letter {@code distance} slots from the thumb is in, 0 to 1: whole inside
     * the fan's radius, none past the fall-off.
     */
    public static float reveal(float distance) {
        float d = Math.abs(distance);
        if (d <= FAN_RADIUS) return 1f;
        if (d >= FAN_RADIUS + FAN_FALLOFF) return 0f;
        return 1f - (d - FAN_RADIUS) / FAN_FALLOFF;
    }

    /**
     * How far a letter {@code offset} slots from the thumb (negative: before it) is moved along the
     * track so the fan's letters stand a whole {@code pitchPx} apart where the track gives them
     * {@code slotPx}. Letters in the radius are spread at the full rate; past it the shift falls to
     * nothing, slowly enough that the letters beyond keep their order.
     */
    public static float shiftPx(float offset, float slotPx, float pitchPx) {
        float rate = Math.max(0f, pitchPx - slotPx);
        if (rate == 0f) return 0f;
        // The shift falls off slowly enough that a letter past the fan never crosses its neighbour.
        float fall = Math.max(FAN_FALLOFF, 1.25f * rate * FAN_RADIUS / Math.max(0.01f, slotPx));
        float d = Math.abs(offset);
        float shift;
        if (d <= FAN_RADIUS) {
            shift = rate * d;
        } else if (d >= FAN_RADIUS + fall) {
            shift = 0f;
        } else {
            shift = rate * FAN_RADIUS * (1f - (d - FAN_RADIUS) / fall);
        }
        return offset < 0f ? -shift : shift;
    }
}
