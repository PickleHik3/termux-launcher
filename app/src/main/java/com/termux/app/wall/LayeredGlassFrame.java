package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Which picture glass's shared frame is cut from while a Layered photo is the wallpaper (ADR 0047
 * section 8, ticket 473): pure and tested; the blur cache and the Layered photo apply its answer.
 *
 * <p>Glass samples one stored, pre-blurred frame slid by the pan. On Home page 1 the layers
 * register and that frame is the photo. On every other page they sit parted, so when the row
 * rests there the frame is cut again from the picture as it is composed on that page. A composed
 * frame is named by a <em>key</em>: the layer offsets the wallpaper's own view draws at rest,
 * rounded to whole screen pixels and packed into a long, with the picture of the widget behind the
 * subject while one stands there (ADR 0064: on Home page 1 too, and anew at most each minute).
 * {@link #FLAT} names the photo itself.
 * The offsets come from {@link LayeredPhotoLayers}, read from the one array the view was handed,
 * so glass and the view cannot disagree about where the subject stands.</p>
 *
 * <p>During a slide glass keeps the frame it had; a re-cut starts only at rest, only once the
 * photo's own frame for that radius is in hand, and never while a Glass drag holds the bakes.</p>
 */
public final class LayeredGlassFrame {

    private LayeredGlassFrame() {}

    /** The photo itself: the layers register (Home page 1), animations are off, or no layers. */
    public static final long FLAT = 0L;

    /** {@link #decide}: serve the composed frame held for the radius rather than the photo's. */
    public static final int SERVE_COMPOSED = 1;
    /** {@link #decide}: start cutting the wanted composed frame for the radius. */
    public static final int RECUT = 2;
    /** {@link #decide}: the composed frame held for the radius is let go; the photo's is served. */
    public static final int DROP_COMPOSED = 4;

    /** Each layer offset takes 12 signed bits (+-2047 px, far past the policy's maxima)... */
    private static final int FIELD_BITS = 12;
    private static final long FIELD_MASK = 0xFFFL;
    /** ...above the widget behind's 16 ({@link #behindStamp}). */
    private static final int BEHIND_BITS = 16;
    private static final long BEHIND_MASK = 0xFFFFL;

    /**
     * Glass takes the newest picture of the widget behind the subject this long after a minute
     * turns: past the widget's own once-a-second recording of the new minute.
     */
    public static final long BEHIND_SLACK_MS = 1_100L;
    private static final long MINUTE_MS = 60_000L;
    private static final int OFFSET_MAX = (1 << (FIELD_BITS - 1)) - 1;

    /**
     * The composed frame a rest state wants, from the layer offsets in
     * {@link LayeredPhotoLayers#answerInto}'s slots: {@link #FLAT} when animations are off or the
     * offsets round to nothing, else the background's and the subject's offsets packed.
     */
    public static long keyFor(@NonNull float[] offsets, boolean animationsOn) {
        return keyFor(offsets, animationsOn, 0);
    }

    /**
     * {@link #keyFor(float[], boolean)} with the widget behind the subject: {@code behindStamp} is
     * {@link #behindStamp}, 0 with nothing there. The widget is drawn into the composed frame even
     * where the layers register (Home page 1) and with animations off, so a stamp makes the key
     * composed there too, and a new picture names a new frame: a re-cut, eased in like any.
     */
    public static long keyFor(@NonNull float[] offsets, boolean animationsOn, int behindStamp) {
        long behind = behindStamp & BEHIND_MASK;
        if (!animationsOn) return behind;
        int backgroundX = px(offsets[LayeredPhotoLayers.OUT_BACKGROUND_X]);
        int backgroundY = px(offsets[LayeredPhotoLayers.OUT_BACKGROUND_Y]);
        int subjectX = px(offsets[LayeredPhotoLayers.OUT_SUBJECT_X]);
        int subjectY = px(offsets[LayeredPhotoLayers.OUT_SUBJECT_Y]);
        return pack(backgroundX, backgroundY, subjectX, subjectY) | behind;
    }

    /**
     * The widget behind's part of the key: 0 with nothing there, else a flag and which of its
     * pictures glass takes ({@code picture}, counted by the wallpaper), in 15 bits: it repeats long
     * after any frame cut for it has been cut again.
     */
    public static int behindStamp(boolean present, int picture) {
        if (!present) return 0;
        return 0x8000 | (picture & 0x7FFF);
    }

    /** The widget behind's stamp {@code key} was cut for; 0 when nothing stands there. */
    public static int behindStamp(long key) {
        return (int) (key & BEHIND_MASK);
    }

    /** True when {@code key} names a frame with the widget behind the subject drawn into it. */
    public static boolean hasBehind(long key) {
        return behindStamp(key) != 0;
    }

    /** How long from {@code wallMs} until glass next takes a new picture of the widget behind. */
    public static long msToNextBehindRecut(long wallMs) {
        long into = Math.floorMod(wallMs, MINUTE_MS);
        return MINUTE_MS - into + BEHIND_SLACK_MS;
    }

    /** The background's x offset {@code key} was cut for, in screen px (added to the pan). */
    public static int backgroundX(long key) {
        return field(key, 3);
    }

    /** The background's y offset {@code key} was cut for, in screen px (down the screen). */
    public static int backgroundY(long key) {
        return field(key, 2);
    }

    /** The subject's x offset {@code key} was cut for, in screen px (added to the pan). */
    public static int subjectX(long key) {
        return field(key, 1);
    }

    /** The subject's y offset {@code key} was cut for, in screen px (down the screen). */
    public static int subjectY(long key) {
        return field(key, 0);
    }

    /**
     * True when {@code a} and {@code b} name the same rest, the layers parted alike and the widget
     * behind there in both or in neither, whatever picture of it each was cut with: the older one
     * is never wanted again.
     */
    public static boolean samePlace(long a, long b) {
        return (a & ~BEHIND_MASK) == (b & ~BEHIND_MASK) && hasBehind(a) == hasBehind(b);
    }

    /** What the whole widget behind counts for beside the layers' offsets, in px: more than any of them. */
    private static final float BEHIND_WEIGHT_PX = 256f;

    /**
     * How far the layers standing as {@code now}, with {@code behind} of the widget there (0 to 1), have
     * come from the rest {@code from} toward the rest {@code to}: 0 at {@code from}, 1 at {@code to},
     * below 0 or past 1 off that way; the layers' offsets and the widget's share projected onto the
     * line between the two rests. {@link Float#NaN} when the two name the same place. Which picture of
     * the widget each has is not a place: it is left out.
     */
    public static float along(long from, long now, float behind, long to) {
        float fromBehind = hasBehind(from) ? BEHIND_WEIGHT_PX : 0f;
        float eb = (hasBehind(to) ? BEHIND_WEIGHT_PX : 0f) - fromBehind;
        float ex = eb * eb;
        float dot = (behind * BEHIND_WEIGHT_PX - fromBehind) * eb;
        for (int i = 0; i < 4; i++) {
            int e = field(to, i) - field(from, i);
            int d = field(now, i) - field(from, i);
            ex += (float) e * e;
            dot += (float) d * e;
        }
        return ex == 0f ? Float.NaN : dot / ex;
    }

    /**
     * The square of how far the layers standing as {@code now}, with {@code behind} of the widget there,
     * lie off the line from the rest {@code from} toward {@code to}, at {@link #along} {@code s}: the
     * one rest a slide heads for is the one whose line the layers follow.
     */
    public static float offLine(long from, long now, float behind, long to, float s) {
        float fromBehind = hasBehind(from) ? BEHIND_WEIGHT_PX : 0f;
        float toBehind = hasBehind(to) ? BEHIND_WEIGHT_PX : 0f;
        float db = behind * BEHIND_WEIGHT_PX - (fromBehind + s * (toBehind - fromBehind));
        float off = db * db;
        for (int i = 0; i < 4; i++) {
            float at = field(from, i) + s * (field(to, i) - field(from, i));
            float d = field(now, i) - at;
            off += d * d;
        }
        return off;
    }

    /** True when a frame cut for {@code heldKey} is not the one {@code wantedKey} asks for. */
    public static boolean isStale(long heldKey, long wantedKey) {
        return heldKey != wantedKey;
    }

    /**
     * What one radius's request is answered with, as {@link #SERVE_COMPOSED}, {@link #RECUT} and
     * {@link #DROP_COMPOSED} flags; none of them means the photo's own frame, as without layers.
     *
     * @param wantedKey   the composed frame the row's rest wants, or {@link #FLAT}
     * @param moving      true from the row's first move until it rests again: glass keeps what it has
     * @param hasComposed true while a composed frame is held for the radius
     * @param heldKey     the key that held frame was cut for; ignored without one
     * @param flatReady   true while the photo's own frame for the radius is resident
     */
    public static int decide(long wantedKey, boolean moving, boolean hasComposed, long heldKey,
                             boolean flatReady) {
        if (wantedKey == FLAT) {
            if (!hasComposed) return 0;
            // Back where the layers register: the photo's frame, once it is in hand. Until then,
            // and while the row still moves, glass keeps the composed frame it has.
            if (moving || !flatReady) return SERVE_COMPOSED;
            return DROP_COMPOSED;
        }
        if (hasComposed && !isStale(heldKey, wantedKey)) return SERVE_COMPOSED;
        int answer = hasComposed ? SERVE_COMPOSED : 0;
        if (!moving && flatReady) answer |= RECUT;
        return answer;
    }

    private static int px(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return 0;
        long rounded = Math.round(value);
        return (int) Math.max(-OFFSET_MAX, Math.min(OFFSET_MAX, rounded)) + 0;
    }

    private static long pack(int backgroundX, int backgroundY, int subjectX, int subjectY) {
        return ((backgroundX & FIELD_MASK) << (BEHIND_BITS + 3 * FIELD_BITS))
            | ((backgroundY & FIELD_MASK) << (BEHIND_BITS + 2 * FIELD_BITS))
            | ((subjectX & FIELD_MASK) << (BEHIND_BITS + FIELD_BITS))
            | ((subjectY & FIELD_MASK) << BEHIND_BITS);
    }

    private static int field(long key, int index) {
        int raw = (int) ((key >>> (BEHIND_BITS + index * FIELD_BITS)) & FIELD_MASK);
        // The field's 12 bits, sign-extended.
        return (raw << (32 - FIELD_BITS)) >> (32 - FIELD_BITS);
    }
}
