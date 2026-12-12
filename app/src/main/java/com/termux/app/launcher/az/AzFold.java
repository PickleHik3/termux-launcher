package com.termux.app.launcher.az;

import androidx.annotation.Nullable;

/**
 * How the A-Z item draws its letters when its cells are too few for all of them at a readable
 * pitch (az-engine spec, decision 2): every {@code group}-th letter stands, the letters between
 * them are one dot, and the letters a thumb is near fan out to the pitch that reads, so the finger
 * always sees the letter it is on. One position map ({@link Plan#posOf} and its inverse
 * {@link Plan#indexOf}) serves the drawing and the touch, so a touch on a drawn letter picks it.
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

    /**
     * Slots past the fan's radius over which a hidden letter fades back out ({@link #reveal}):
     * short, so a letter shows only where the lens has parted it from its neighbours.
     */
    public static final float FAN_FALLOFF = 1.5f;

    /**
     * The most the fan magnifies the letters under the thumb: enough that those of a three-cell
     * item part to the pitch that reads.
     */
    public static final float MAX_FAN_GAIN = 3.5f;

    /** The gap, in pitches, from which a folded letter the fan reaches shows whole. */
    public static final float PARTED = 0.8f;
    /**
     * The gap, in pitches, under which a folded letter stays hidden: a capital is about this wide,
     * so a letter fading in never touches the one beside it (pong 2026-12-12: at A, a fading E
     * was drawn into F at half a pitch).
     */
    static final float UNPARTED = 0.7f;

    private AzFold() {}

    /**
     * The fan as a lens on the track: a glyph {@code xPx} from the finger at rest is drawn
     * {@code lens(xPx)} from it. Inside {@code radiusPx} distances grow by {@code gain}; over the
     * next {@code radiusPx} the growth eases back to none, and past that a glyph only moves out by
     * what the lens added. One increasing function of the resting distance, so order holds, the
     * glyph nearest the finger stays nearest, and nothing past the lens is squeezed: the far glyphs
     * move out, and those pushed past the item's end fade ({@link #edgeFade}).
     */
    public static float lens(float xPx, float gain, float radiusPx) {
        float r = Math.abs(xPx);
        float m = Math.max(1f, gain);
        float a = Math.max(0f, radiusPx);
        float y;
        if (r <= a) {
            y = m * r;
        } else if (r <= 2f * a) {
            float into = r - a;
            float slope = m - (m - 1f) * into / a;
            y = m * a + into * (m + slope) / 2f;
        } else {
            y = m * a + a * (m + 1f) / 2f + (r - 2f * a);
        }
        return xPx < 0f ? -y : y;
    }

    /**
     * How much of a glyph drawn at {@code posPx} stands inside a track of {@code trackPx}, 0 to 1:
     * whole from half a pitch in from either end (where the end glyphs rest), none once its centre
     * is a quarter pitch in. The fan pushes the end glyphs towards the item's ends; they fade out
     * before their bodies reach it, so nothing is drawn over what stands beside the item.
     */
    public static float edgeFade(float posPx, float trackPx, float pitchPx) {
        if (!(pitchPx > 0f)) return 1f;
        float inside = Math.min(posPx, trackPx - posPx);
        float gone = pitchPx * EDGE_GONE;
        return Math.max(0f, Math.min(1f, (inside - gone) / (pitchPx * 0.5f - gone)));
    }

    /** How far in from the item's end, in pitches, a glyph pushed towards it has faded out. */
    static final float EDGE_GONE = 0.25f;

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
        private final float mTrack;
        /** The standing glyphs' indexes and drawn places: the knots of the position map. */
        private final int[] mKnotIndex;
        private final float[] mKnotPos;

        Plan(int group, boolean[] stands, float[] along, float[] dots, float trackPx) {
            mGroup = group;
            mStands = stands;
            mAlong = along;
            mDots = dots;
            mTrack = AzLetterTrack.trackLengthPx(trackPx);
            int[] at = indexesOf(stands);
            mKnotIndex = at;
            mKnotPos = new float[at.length];
            for (int k = 0; k < at.length; k++) mKnotPos[k] = along[at[k]];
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

        // ---- The position map: one answer to "where is glyph u" and "which glyph is at p". ----
        // Piecewise linear and strictly increasing through the standing glyphs' places; the hidden
        // glyphs between two standing ones are spread evenly. Unfolded, every glyph stands at its
        // slot's centre, so the map is the even track. Past the first and last standing glyph the
        // map goes on at the end segment's slope.

        /** The drawn place of (fractional) glyph index {@code u} along the track, px. */
        public float posOf(float u) {
            int m = mKnotIndex.length;
            if (m < 2) return mTrack / Math.max(1, mStands.length) * (u + 0.5f);
            int k = 0;
            while (k < m - 2 && u > mKnotIndex[k + 1]) k++;
            float di = mKnotIndex[k + 1] - mKnotIndex[k];
            return mKnotPos[k] + (mKnotPos[k + 1] - mKnotPos[k]) * ((u - mKnotIndex[k]) / di);
        }

        /** The (fractional) glyph index at {@code posPx} along the track: the inverse of {@link #posOf}. */
        public float indexOf(float posPx) {
            int m = mKnotIndex.length;
            if (m < 2) return posPx / (mTrack / Math.max(1, mStands.length)) - 0.5f;
            int k = 0;
            while (k < m - 2 && posPx > mKnotPos[k + 1]) k++;
            float dp = mKnotPos[k + 1] - mKnotPos[k];
            if (!(dp > 0f)) return mKnotIndex[k];
            return mKnotIndex[k] + (mKnotIndex[k + 1] - mKnotIndex[k]) * ((posPx - mKnotPos[k]) / dp);
        }

        /** The glyph whose touch range {@code posPx} is in, clamped to the glyphs there are. */
        public int pickIndex(float posPx) {
            int n = mStands.length;
            int i = (int) Math.floor(indexOf(posPx) + 0.5f);
            return Math.max(0, Math.min(Math.max(0, n - 1), i));
        }

        /**
         * {@code posPx} turned into the place the even track would have the same glyph at, so
         * {@link AzLetterTrack}'s hysteresis (written for even slots) works in mapped space.
         */
        public float evenAlong(float posPx) {
            int n = Math.max(1, mStands.length);
            return (indexOf(posPx) + 0.5f) * (mTrack / n);
        }

        /**
         * How many px one glyph step spans beside index {@code u}, over the fan's radius: the
         * tighter side's, so a wide step on one side (the ☆ to A) does not hide a folded run on
         * the other from the fan.
         */
        public float localPitchPx(float u) {
            float right = (posOf(u + FAN_RADIUS) - posOf(u)) / FAN_RADIUS;
            float left = (posOf(u) - posOf(u - FAN_RADIUS)) / FAN_RADIUS;
            return Math.min(left, right);
        }

        /**
         * Where glyph {@code index} is drawn while a finger is on fractional glyph {@code finger}:
         * its resting place seen through the fan's {@link #lens} centred on the finger
         * ({@code strength}, 0 to 1, is how far the fan has opened).
         */
        public float fannedPosOf(int index, float finger, float pitchPx, float strength) {
            return fannedAt(posOf(index), finger, pitchPx, strength);
        }

        /**
         * How much of glyph {@code index} shows while a finger is on {@code finger}, 0 to 1: a
         * standing glyph wholly; a folded one as far as the fan reaches it ({@link #reveal}) and as
         * far as the lens has parted it from the glyphs beside it, whole only from
         * {@link #PARTED} of a pitch, so no two glyphs shown whole overprint.
         */
        public float shown(int index, float finger, float pitchPx, float strength) {
            if (stands(index)) return 1f;
            float s = Math.max(0f, Math.min(1f, strength));
            float reach = reveal(index - finger) * s;
            if (reach <= 0f || !(pitchPx > 0f)) return 0f;
            float at = fannedPosOf(index, finger, pitchPx, s);
            float gap = Float.MAX_VALUE;
            if (index > 0) gap = at - fannedPosOf(index - 1, finger, pitchPx, s);
            if (index + 1 < mStands.length) gap = Math.min(gap, fannedPosOf(index + 1, finger, pitchPx, s) - at);
            float parted = (gap / pitchPx - UNPARTED) / (PARTED - UNPARTED);
            return reach * Math.max(0f, Math.min(1f, parted));
        }

        /**
         * How much of the dot after standing glyph {@code index} shows at the item's ends while a
         * finger is on {@code finger}: its own {@link #edgeFade}, and no more than the fainter of
         * the two glyphs it sits between, so it leaves with them.
         */
        public float dotFade(int index, float finger, float pitchPx, float strength) {
            float dot = dotAlong(index);
            if (Float.isNaN(dot)) return 0f;
            int next = index + 1;
            while (next < mStands.length && !mStands[next]) next++;
            float fade = edgeFade(fannedAt(dot, finger, pitchPx, strength), mTrack, pitchPx);
            fade = Math.min(fade, edgeFade(fannedPosOf(index, finger, pitchPx, strength), mTrack, pitchPx));
            if (next < mStands.length)
                fade = Math.min(fade, edgeFade(fannedPosOf(next, finger, pitchPx, strength), mTrack, pitchPx));
            return fade;
        }

        /**
         * How much of the dot after standing glyph {@code index} is drawn while a finger is on
         * {@code finger}, 0 to 1. The dot stands for the hidden letters up to the next standing
         * glyph, so it gives way as the fan reaches it and as any of those letters shows: it is
         * never drawn among letters the fan has parted (pong 2026-12-12, a faint dot left between
         * C and D with the thumb on A). It also leaves the item's ends with its letters
         * ({@link #dotFade}).
         */
        public float dotShown(int index, float finger, float pitchPx, float strength) {
            float dot = dotAlong(index);
            if (Float.isNaN(dot)) return 0f;
            float s = Math.max(0f, Math.min(1f, strength));
            float shown = reveal(indexOf(dot) - finger) * s;
            for (int j = index + 1; j < mStands.length && !mStands[j]; j++)
                shown = Math.max(shown, shown(j, finger, pitchPx, s));
            return Math.min(1f - shown, dotFade(index, finger, pitchPx, s));
        }

        /** {@link #fannedPosOf} for any resting place along the track, px (a dot's). */
        public float fannedAt(float restPx, float finger, float pitchPx, float strength) {
            // A finger past the end glyphs (in the item's margin) is on the end glyph.
            float t = Math.max(0f, Math.min(Math.max(0, mStands.length - 1), finger));
            float centre = posOf(t);
            float gain = 1f + (fanGain(t, pitchPx) - 1f) * Math.max(0f, Math.min(1f, strength));
            return centre + lens(restPx - centre, gain, FAN_RADIUS * localPitchPx(t));
        }

        /** How much the fan stretches the glyph steps around {@code t}, 1 (none) to {@link #MAX_FAN_GAIN}. */
        public float fanGain(float t, float pitchPx) {
            float local = Math.max(0.01f, localPitchPx(t));
            return Math.max(1f, Math.min(MAX_FAN_GAIN, pitchPx / local));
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
        if (n <= 2 || !(pitchPx > 0f) || slot >= pitchPx) return new Plan(1, all, centres, noDots, trackPx);
        int keys = Math.max(0, Math.min(lead, n - 1));
        for (int group = 2; ; group++) {
            boolean[] stands = standsFor(n, keys, group);
            boolean last = group >= n;
            Plan plan = place(trackPx, n, group, stands, pitchPx);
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

    /** How much farther in than half a pitch the end glyphs of a fold stand, in pitches, when there is room. */
    static final float END_INSET_MORE = 0.25f;

    /**
     * The positions of {@code stands}, at least {@code pitchPx} apart and evenly shared along the
     * track, or null when the track has not the room.
     */
    @Nullable
    private static Plan place(float trackPx, int n, int group, boolean[] stands, float pitchPx) {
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
        // The room left over goes to the two ends first, up to the inset, then to every gap alike:
        // the standing glyphs keep one rhythm from end to end at any width.
        float inset = margin + Math.min((trackPx - need) / 2f, pitchPx * END_INSET_MORE);
        float gaps = need - 2f * margin;
        float grow = gaps > 0f ? (trackPx - 2f * inset) / gaps : 1f;
        for (int k = 0; k < at.length; k++) pos[k] = k == 0 ? inset : pos[k - 1] + sep[k - 1] * grow;
        return build(group, n, stands, at, pos, trackPx);
    }

    /** The fold of last resort, when no group fits: the standing glyphs shared out along the track evenly. */
    private static Plan spread(float trackPx, int n, int group, boolean[] stands, float pitchPx) {
        int[] at = indexesOf(stands);
        float[] pos = new float[at.length];
        float margin = Math.min(pitchPx * 0.5f, trackPx / (2f * at.length));
        float step = at.length == 1 ? 0f : (trackPx - 2f * margin) / (at.length - 1);
        for (int k = 0; k < at.length; k++) pos[k] = at.length == 1 ? trackPx / 2f : margin + step * k;
        return build(group, n, stands, at, pos, trackPx);
    }

    private static Plan build(int group, int n, boolean[] stands, int[] at, float[] pos, float trackPx) {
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
        return new Plan(group, stands, along, dots, trackPx);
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
}
