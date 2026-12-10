package com.termux.app.launcher.az;

import androidx.annotation.Nullable;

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

    /** The pitch a letter reads at, in text sizes: the widest letter (M, W) and a gap beside it. */
    public static final float PITCH_EM = 1.05f;

    /** A standing letter and the dot after it need this many letter pitches of room. */
    static final float STANDING_ROOM = 1.5f;

    /** Letters either side of the thumb that are fanned to the full pitch. */
    public static final float FAN_RADIUS = 2f;

    /** Slots past the fan over which the fan lets go of the letters (and of their shift). */
    public static final float FAN_FALLOFF = 3f;

    private AzFold() {}

    /**
     * The fold of one row of glyphs: which stand at rest, where each stands along the track, and
     * where the dots for the hidden ones between them go. Unfolded, every glyph stands at its
     * slot's centre and there are no dots.
     */
    public static final class Plan {
        private final int mGroup;
        private final boolean[] mStands;
        private final float[] mAlong;
        private final float[] mDots;

        Plan(int group, boolean[] stands, float[] along, float[] dots) {
            mGroup = group;
            mStands = stands;
            mAlong = along;
            mDots = dots;
        }

        /** Letters one standing letter stands for; 1 when nothing is folded. */
        public int group() {
            return mGroup;
        }

        public boolean folded() {
            return mGroup > 1;
        }

        /** Whether glyph {@code index} stands at rest. */
        public boolean stands(int index) {
            return index >= 0 && index < mStands.length && mStands[index];
        }

        /** Where standing glyph {@code index} is drawn along the track, px; NaN for a hidden one. */
        public float along(int index) {
            return index >= 0 && index < mAlong.length ? mAlong[index] : Float.NaN;
        }

        /** Where the dot after standing glyph {@code index} is drawn, px; NaN when none hidden follow it. */
        public float dotAlong(int index) {
            return index >= 0 && index < mDots.length ? mDots[index] : Float.NaN;
        }
    }

    /**
     * Folds {@code count} glyphs on a track of {@code trackPx}. The first {@code lead} glyphs (the
     * ☆ key) and the last glyph (the #, or the Z where there is none) always stand, as does the
     * first letter after the lead; the letters between them stand every {@code group}-th, with a
     * dot for the hidden ones between. Standing glyphs keep {@code pitchPx} (a dot's room 1.5
     * times that) from each other and half a pitch from the track's ends, so nothing crowds or
     * touches the item's edge; the group is the least that makes them fit.
     *
     * @param trackPx the track's length along the letters, px
     * @param count   how many glyphs the item holds
     * @param lead    how many glyphs at the front are keys, not letters (the ☆ is one)
     * @param pitchPx the pitch a glyph reads at: its widest letter plus a gap, from the text size
     */
    public static Plan plan(float trackPx, int count, int lead, float pitchPx) {
        int n = Math.max(0, count);
        boolean[] all = new boolean[n];
        float[] centres = new float[n];
        float[] noDots = new float[n];
        float slot = n == 0 ? 0f : AzLetterTrack.slotSizePx(trackPx, n);
        for (int i = 0; i < n; i++) {
            all[i] = true;
            centres[i] = AzLetterTrack.centerPx(i, trackPx, n);
            noDots[i] = Float.NaN;
        }
        if (n <= 2 || !(pitchPx > 0f) || slot >= pitchPx) return new Plan(1, all, centres, noDots);
        int keys = Math.max(0, Math.min(lead, n - 1));
        for (int group = 2; ; group++) {
            boolean[] stands = standsFor(n, keys, group);
            boolean last = group >= n;
            Plan plan = place(trackPx, n, group, stands, centres, pitchPx);
            if (plan != null || last) {
                return plan != null ? plan : spread(trackPx, n, group, stands, pitchPx);
            }
        }
    }

    /** The standing glyphs of a fold of {@code group}: the keys, the first letter, every group-th after, the last. */
    static boolean[] standsFor(int n, int keys, int group) {
        boolean[] stands = new boolean[n];
        for (int i = 0; i < keys; i++) stands[i] = true;
        for (int i = keys; i < n - 1; i += group) stands[i] = true;
        stands[n - 1] = true;
        // A standing letter too near the last glyph for both to have their room gives way to it.
        for (int i = n - 2; i > keys; i--) {
            if (stands[i]) {
                if (n - 1 - i < group) stands[i] = false;
                break;
            }
        }
        return stands;
    }

    /** The positions of {@code stands} kept {@code pitchPx} apart, or null when the track has not the room. */
    @Nullable
    private static Plan place(float trackPx, int n, int group, boolean[] stands, float[] centres, float pitchPx) {
        int[] at = indexesOf(stands);
        float margin = pitchPx * 0.5f;
        float[] pos = new float[at.length];
        float[] sep = new float[at.length];
        float need = 2f * margin;
        for (int k = 0; k + 1 < at.length; k++) {
            sep[k] = at[k + 1] - at[k] > 1 ? STANDING_ROOM * pitchPx : pitchPx;
            need += sep[k];
        }
        if (need > trackPx + 0.01f) return null;
        for (int k = 0; k < at.length; k++) {
            pos[k] = Math.max(centres[at[k]], k == 0 ? margin : pos[k - 1] + sep[k - 1]);
        }
        pos[at.length - 1] = Math.min(pos[at.length - 1], trackPx - margin);
        for (int k = at.length - 2; k >= 0; k--) pos[k] = Math.min(pos[k], pos[k + 1] - sep[k]);
        return build(group, n, stands, at, pos);
    }

    /** The fold of last resort, when no group fits: the standing glyphs shared out along the track evenly. */
    private static Plan spread(float trackPx, int n, int group, boolean[] stands, float pitchPx) {
        int[] at = indexesOf(stands);
        float[] pos = new float[at.length];
        float margin = Math.min(pitchPx * 0.5f, trackPx / (2f * at.length));
        float step = at.length == 1 ? 0f : (trackPx - 2f * margin) / (at.length - 1);
        for (int k = 0; k < at.length; k++) pos[k] = at.length == 1 ? trackPx / 2f : margin + step * k;
        return build(group, n, stands, at, pos);
    }

    private static Plan build(int group, int n, boolean[] stands, int[] at, float[] pos) {
        float[] along = new float[n];
        float[] dots = new float[n];
        for (int i = 0; i < n; i++) {
            along[i] = Float.NaN;
            dots[i] = Float.NaN;
        }
        for (int k = 0; k < at.length; k++) {
            along[at[k]] = pos[k];
            if (k + 1 < at.length && at[k + 1] - at[k] > 1) dots[at[k]] = (pos[k] + pos[k + 1]) / 2f;
        }
        return new Plan(group, stands, along, dots);
    }

    private static int[] indexesOf(boolean[] stands) {
        int count = 0;
        for (boolean stand : stands) if (stand) count++;
        int[] out = new int[count];
        int k = 0;
        for (int i = 0; i < stands.length; i++) if (stands[i]) out[k++] = i;
        return out;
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
