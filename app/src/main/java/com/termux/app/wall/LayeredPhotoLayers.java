package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.app.page.PageKind;

/**
 * Where each layer of a Layered photo sits on top of the wallpaper's pan: the layer policy, pure
 * and tested. A Layered photo has three layers, the background, the wallpaper clock and the
 * subject. {@link WallCanvas} keeps owning the pan; the answer here is added to it, in the pan's
 * own direction, and is zero on the home view. Slide depth, Wallpaper tilt and the unlock
 * entrance all read this one policy, and views and the renderer only apply its answer.
 *
 * <p>Slide depth is true layered parallax measured from the home view (ADR 0047): the subject
 * moves a fixed share further than its background, so the layers register exactly on Home page 1
 * and sit slightly parted elsewhere, continuous across the whole row with no jump when a swipe
 * commits. The policy also states the margin a canvas needs on each side for the most its layers
 * can move ({@link #marginsInto}), and where a canvas has less, holds the layers to the room it
 * has ({@link #holdInto}).
 *
 * <p>The three motions are summed per layer and each sum is held to its stated maximum
 * ({@link #MAX_X_FRACTION} of the width, {@link #MAX_Y_FRACTION} of the height), so only a thin
 * band of the filled background is ever shown. With animations off, or for any input that is not
 * a number, the answer is {@link #REST}.
 */
public final class LayeredPhotoLayers {

    /** What every layer sits at when nothing moves: no offset and the clock fully shown. */
    public static final LayeredPhotoLayers REST = new LayeredPhotoLayers(0f, 0f, 0f, 0f, 0f, 0f, 1f);

    /**
     * Slide depth: the subject's extra offset as a share of the pan, which is zero on the home
     * view and negative left of it. The background and the clock get none, so the clock moves at
     * the background's rate.
     */
    static final float SLIDE_DEPTH = 0.08f;

    /** Wallpaper tilt at full tilt, as a share of the screen's size: the subject... */
    static final float TILT_SUBJECT_FRACTION = 0.015f;
    /** ...and the background (and the clock with it), the opposite way and by less. */
    static final float TILT_BACKGROUND_FRACTION = 0.006f;

    /** The entrance's start: how far down, as a share of the height, the clock waits behind the subject. */
    static final float ENTRANCE_CLOCK_DROP_FRACTION = 0.08f;
    /** The entrance's start: how far, as a share of the width, subject and background are parted. */
    static final float ENTRANCE_PART_FRACTION = 0.01f;

    /** No offset of any layer exceeds this share of the screen's width. */
    static final float MAX_X_FRACTION = 0.06f;
    /** No offset of any layer exceeds this share of the screen's height. */
    static final float MAX_Y_FRACTION = 0.12f;

    public final float backgroundX;
    public final float backgroundY;
    public final float clockX;
    public final float clockY;
    public final float subjectX;
    public final float subjectY;
    /** The wallpaper clock's alpha, 0..1. */
    public final float clockAlpha;

    private LayeredPhotoLayers(float backgroundX, float backgroundY, float clockX, float clockY,
                               float subjectX, float subjectY, float clockAlpha) {
        this.backgroundX = backgroundX;
        this.backgroundY = backgroundY;
        this.clockX = clockX;
        this.clockY = clockY;
        this.subjectX = subjectX;
        this.subjectY = subjectY;
        this.clockAlpha = clockAlpha;
    }

    /**
     * The answer for one frame.
     *
     * @param panPx            the wallpaper's current pan ({@link WallCanvas#panPx}), signed,
     *                         zero on the home view
     * @param kind             the kind of page in front; tilt runs only on {@link PageKind#HOME}
     * @param tiltX            the tilt, -1..1, already smoothed by the caller
     * @param tiltY            likewise
     * @param entranceProgress 0 as the entrance starts, 1 once finished (the rest state)
     * @param animationsOn     false when the system's animations are off: the rest answer
     * @param screenWidthPx    the screen's size, for the maxima and the motions' scale
     * @param screenHeightPx   likewise
     */
    public static LayeredPhotoLayers answer(float panPx, @Nullable PageKind kind,
                                            float tiltX, float tiltY, float entranceProgress,
                                            boolean animationsOn, int screenWidthPx,
                                            int screenHeightPx) {
        if (!animationsOn || screenWidthPx <= 0 || screenHeightPx <= 0) return REST;
        float[] out = new float[OUT_SIZE];
        answerInto(panPx, kind, tiltX, tiltY, entranceProgress, animationsOn,
            screenWidthPx, screenHeightPx, out);
        return new LayeredPhotoLayers(out[OUT_BACKGROUND_X], out[OUT_BACKGROUND_Y],
            out[OUT_CLOCK_X], out[OUT_CLOCK_Y], out[OUT_SUBJECT_X], out[OUT_SUBJECT_Y],
            out[OUT_CLOCK_ALPHA]);
    }

    /** {@link #answerInto}'s slots: the background's offset... */
    public static final int OUT_BACKGROUND_X = 0;
    public static final int OUT_BACKGROUND_Y = 1;
    /** ...the clock's... */
    public static final int OUT_CLOCK_X = 2;
    public static final int OUT_CLOCK_Y = 3;
    /** ...the subject's... */
    public static final int OUT_SUBJECT_X = 4;
    public static final int OUT_SUBJECT_Y = 5;
    /** ...and the clock's alpha. */
    public static final int OUT_CLOCK_ALPHA = 6;
    /** The length of the array {@link #answerInto} writes. */
    public static final int OUT_SIZE = 7;

    /**
     * {@link #answer} written into {@code out} (at least {@link #OUT_SIZE} long) instead of a new
     * object, for the caller that asks on every frame of a slide; the same numbers either way.
     */
    public static void answerInto(float panPx, @Nullable PageKind kind,
                                  float tiltX, float tiltY, float entranceProgress,
                                  boolean animationsOn, int screenWidthPx, int screenHeightPx,
                                  @NonNull float[] out) {
        if (!animationsOn || screenWidthPx <= 0 || screenHeightPx <= 0) {
            writeRest(out);
            return;
        }
        float width = screenWidthPx;
        float height = screenHeightPx;

        float slide = finiteOrZero(panPx) * SLIDE_DEPTH;

        boolean tilting = kind == PageKind.HOME;
        float tx = tilting ? clampUnit(tiltX) : 0f;
        float ty = tilting ? clampUnit(tiltY) : 0f;

        // The unfinished share of the entrance, eased so it ends exactly at 0 and is monotonic.
        float eased = ease(clampUnit01(entranceProgress));
        float left = 1f - eased;

        float maxX = MAX_X_FRACTION * width;
        float maxY = MAX_Y_FRACTION * height;

        float partX = ENTRANCE_PART_FRACTION * width * left;
        float backgroundX = hold(-tx * TILT_BACKGROUND_FRACTION * width - partX, maxX);
        float backgroundY = hold(-ty * TILT_BACKGROUND_FRACTION * height, maxY);
        float subjectX = hold(slide + tx * TILT_SUBJECT_FRACTION * width + partX, maxX);
        float subjectY = hold(ty * TILT_SUBJECT_FRACTION * height, maxY);
        float clockY = hold(backgroundY + ENTRANCE_CLOCK_DROP_FRACTION * height * left, maxY);

        out[OUT_BACKGROUND_X] = backgroundX;
        out[OUT_BACKGROUND_Y] = backgroundY;
        out[OUT_CLOCK_X] = backgroundX;
        out[OUT_CLOCK_Y] = clockY;
        out[OUT_SUBJECT_X] = subjectX;
        out[OUT_SUBJECT_Y] = subjectY;
        out[OUT_CLOCK_ALPHA] = eased;
    }

    /**
     * The margin a canvas needs on each side for the most the layers can move, as shares of the
     * screen's width (left, right) and height (top, bottom), in {@link WallCanvas#LEFT} order: per
     * side, slide depth's share of that side's reach, the tilt and the entrance's parting that
     * move a layer toward it, held to the policy's maxima. A {@link WallCanvas.MarginRule}.
     *
     * @param reachLeftScreens  the sideways reach left of the home view, in screens
     * @param reachRightScreens likewise to the right
     */
    public static void marginsInto(float reachLeftScreens, float reachRightScreens,
                                   @NonNull float[] out) {
        float left = Math.max(0f, finiteOrZero(reachLeftScreens));
        float right = Math.max(0f, finiteOrZero(reachRightScreens));
        // Right of the screen shows when a layer moves left: the subject with a positive pan,
        // tilt and the entrance's parting; the background only by its tilt.
        out[WallCanvas.RIGHT] = Math.min(MAX_X_FRACTION, Math.max(
            SLIDE_DEPTH * right + TILT_SUBJECT_FRACTION + ENTRANCE_PART_FRACTION,
            TILT_BACKGROUND_FRACTION));
        // Left of it when a layer moves right: the subject with a negative pan and tilt; the
        // background by its tilt and the entrance's parting.
        out[WallCanvas.LEFT] = Math.min(MAX_X_FRACTION, Math.max(
            SLIDE_DEPTH * left + TILT_SUBJECT_FRACTION,
            TILT_BACKGROUND_FRACTION + ENTRANCE_PART_FRACTION));
        // Up and down only tilt moves a picture; the clock's entrance drop moves no picture.
        float vertical = Math.min(MAX_Y_FRACTION,
            Math.max(TILT_SUBJECT_FRACTION, TILT_BACKGROUND_FRACTION));
        out[WallCanvas.TOP] = vertical;
        out[WallCanvas.BOTTOM] = vertical;
    }

    /**
     * Holds the background and the subject in {@code out} ({@link #answerInto}'s slots) to the
     * room the canvas has past the screen on each side now, in px, so no layer's edge enters the
     * screen: an x offset moves a layer left (it needs room on the right), a y offset moves it down
     * (it needs room above). A side with no room does not move that way. The clock is no picture:
     * it keeps its own height and moves across with the background.
     *
     * @param roomLeftPx   the canvas left of the screen at this pan (its left extent plus the pan)
     * @param roomTopPx    above it
     * @param roomRightPx  right of it (its right extent less the pan)
     * @param roomBottomPx below it
     */
    public static void holdInto(@NonNull float[] out, float roomLeftPx, float roomTopPx,
                                float roomRightPx, float roomBottomPx) {
        float left = Math.max(0f, finiteOrZero(roomLeftPx));
        float top = Math.max(0f, finiteOrZero(roomTopPx));
        float right = Math.max(0f, finiteOrZero(roomRightPx));
        float bottom = Math.max(0f, finiteOrZero(roomBottomPx));
        out[OUT_BACKGROUND_X] = within(out[OUT_BACKGROUND_X], left, right);
        out[OUT_BACKGROUND_Y] = within(out[OUT_BACKGROUND_Y], bottom, top);
        out[OUT_SUBJECT_X] = within(out[OUT_SUBJECT_X], left, right);
        out[OUT_SUBJECT_Y] = within(out[OUT_SUBJECT_Y], bottom, top);
        out[OUT_CLOCK_X] = out[OUT_BACKGROUND_X];
    }

    /** {@code value} held to {@code -below..above}; negative zero comes out as zero. */
    private static float within(float value, float below, float above) {
        return Math.max(-below, Math.min(above, value)) + 0f;
    }

    /** Writes {@link #REST}'s numbers into {@code out}. */
    public static void writeRest(@NonNull float[] out) {
        out[OUT_BACKGROUND_X] = 0f;
        out[OUT_BACKGROUND_Y] = 0f;
        out[OUT_CLOCK_X] = 0f;
        out[OUT_CLOCK_Y] = 0f;
        out[OUT_SUBJECT_X] = 0f;
        out[OUT_SUBJECT_Y] = 0f;
        out[OUT_CLOCK_ALPHA] = 1f;
    }

    /** True when {@code out} holds {@link #REST}'s numbers: nothing is off its rest. */
    public static boolean isRest(@NonNull float[] out) {
        return out[OUT_BACKGROUND_X] == 0f && out[OUT_BACKGROUND_Y] == 0f
            && out[OUT_CLOCK_X] == 0f && out[OUT_CLOCK_Y] == 0f
            && out[OUT_SUBJECT_X] == 0f && out[OUT_SUBJECT_Y] == 0f
            && out[OUT_CLOCK_ALPHA] == 1f;
    }

    /** Smoothstep: 0 at 0 and exactly 1 at 1, rising throughout. */
    private static float ease(float p) {
        return p * p * (3f - 2f * p);
    }

    /** {@code value} held to +-{@code max}; the {@code + 0f} turns a negative zero into zero. */
    private static float hold(float value, float max) {
        return Math.max(-max, Math.min(max, value)) + 0f;
    }

    private static float clampUnit(float v) {
        return Float.isNaN(v) ? 0f : Math.max(-1f, Math.min(1f, v));
    }

    /** A progress that is not a number is a finished entrance. */
    private static float clampUnit01(float v) {
        return Float.isNaN(v) ? 1f : Math.max(0f, Math.min(1f, v));
    }

    private static float finiteOrZero(float v) {
        return Float.isNaN(v) || Float.isInfinite(v) ? 0f : v;
    }
}
