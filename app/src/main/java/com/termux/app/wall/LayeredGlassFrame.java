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
 * rounded to whole screen pixels and packed into a long. {@link #FLAT} names the photo itself.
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

    private static final int FIELD_BITS = 16;
    private static final long FIELD_MASK = 0xFFFFL;

    /**
     * The composed frame a rest state wants, from the layer offsets in
     * {@link LayeredPhotoLayers#answerInto}'s slots: {@link #FLAT} when animations are off or the
     * offsets round to nothing, else the background's and the subject's offsets packed.
     */
    public static long keyFor(@NonNull float[] offsets, boolean animationsOn) {
        if (!animationsOn) return FLAT;
        int backgroundX = px(offsets[LayeredPhotoLayers.OUT_BACKGROUND_X]);
        int backgroundY = px(offsets[LayeredPhotoLayers.OUT_BACKGROUND_Y]);
        int subjectX = px(offsets[LayeredPhotoLayers.OUT_SUBJECT_X]);
        int subjectY = px(offsets[LayeredPhotoLayers.OUT_SUBJECT_Y]);
        return pack(backgroundX, backgroundY, subjectX, subjectY);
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
     * @param bakesHeld   true while a Glass drag holds the bakes: nothing is cut
     */
    public static int decide(long wantedKey, boolean moving, boolean hasComposed, long heldKey,
                             boolean flatReady, boolean bakesHeld) {
        if (wantedKey == FLAT) {
            if (!hasComposed) return 0;
            // Back where the layers register: the photo's frame, once it is in hand. Until then,
            // and while the row still moves, glass keeps the composed frame it has.
            if (moving || !flatReady) return SERVE_COMPOSED;
            return DROP_COMPOSED;
        }
        if (hasComposed && !isStale(heldKey, wantedKey)) return SERVE_COMPOSED;
        int answer = hasComposed ? SERVE_COMPOSED : 0;
        if (!moving && !bakesHeld && flatReady) answer |= RECUT;
        return answer;
    }

    private static int px(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return 0;
        long rounded = Math.round(value);
        return (int) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, rounded)) + 0;
    }

    private static long pack(int backgroundX, int backgroundY, int subjectX, int subjectY) {
        return ((backgroundX & FIELD_MASK) << (3 * FIELD_BITS))
            | ((backgroundY & FIELD_MASK) << (2 * FIELD_BITS))
            | ((subjectX & FIELD_MASK) << FIELD_BITS)
            | (subjectY & FIELD_MASK);
    }

    private static int field(long key, int index) {
        return (short) ((key >>> (index * FIELD_BITS)) & FIELD_MASK);
    }
}
