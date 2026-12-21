package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.app.page.PageKind;

/**
 * Where each layer of a Layered photo sits on top of the wallpaper's pan: the layer policy, pure
 * and tested. A Layered photo has three layers, the background, the widget behind the subject and the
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
 * <p>Parallax (Wallpaper tilt) moves the three layers as one rig: each by the same tilt in the
 * same direction, weighted by how near it stands ({@link #NEAR_BACKGROUND}, {@link #NEAR_BEHIND},
 * {@link #NEAR_SUBJECT}), so the subject leads, the widget behind follows between, and the background
 * moves least. The strength the user chose scales the whole rig; where the canvas has too little
 * room, {@link #holdInto} scales the rig as one, so no layer stops while the others go on. The
 * motion's weight (how it lags and settles) is {@link LayeredTiltMotion}'s; this policy places
 * the layers for wherever the motion stands.
 *
 * <p>The motions are summed per layer and each sum is held to its stated maximum
 * ({@link #MAX_X_FRACTION} of the width, {@link #MAX_Y_FRACTION} of the height), so only a thin
 * band of the filled background is ever shown. With animations off, or for any input that is not
 * a number, the answer is {@link #REST}.
 */
public final class LayeredPhotoLayers {

    /** What every layer sits at when nothing moves: no offset and the widget behind fully shown. */
    public static final LayeredPhotoLayers REST = new LayeredPhotoLayers(0f, 0f, 0f, 0f, 0f, 0f, 1f);

    /**
     * Slide depth: the subject's extra offset as a share of the pan, which is zero on the home
     * view and negative left of it. The background and the widget behind get none, so on a slide the widget
     * moves at the background's rate.
     */
    static final float SLIDE_DEPTH = 0.08f;

    /**
     * Parallax at full tilt and full strength: how far, as a share of the screen's size, the
     * nearest layer (the subject) moves. Each layer moves this times its nearness. Full strength
     * moves the subject as far as the tilt did before the strength existed.
     */
    static final float TILT_TRAVEL_FRACTION = 0.015f;
    /** How near each layer stands, 0..1: the background moves least... */
    static final float NEAR_BACKGROUND = 0.3f;
    /** ...the widget behind the subject between... */
    static final float NEAR_BEHIND = 0.6f;
    /** ...and the subject the full travel. */
    static final float NEAR_SUBJECT = 1f;
    /** The strength a policy question without one is asked at: the full travel. */
    public static final float FULL_STRENGTH = 1f;

    /** The entrance's start: how far down, as a share of the height, the widget behind waits behind the subject. */
    static final float ENTRANCE_BEHIND_DROP_FRACTION = 0.08f;
    /** The entrance's start: how far, as a share of the width, subject and background are parted. */
    static final float ENTRANCE_PART_FRACTION = 0.01f;

    /** No offset of any layer exceeds this share of the screen's width. */
    static final float MAX_X_FRACTION = 0.06f;
    /** No offset of any layer exceeds this share of the screen's height. */
    static final float MAX_Y_FRACTION = 0.12f;

    public final float backgroundX;
    public final float backgroundY;
    public final float behindX;
    public final float behindY;
    public final float subjectX;
    public final float subjectY;
    /** The widget behind the subject's alpha, 0..1. */
    public final float behindAlpha;

    private LayeredPhotoLayers(float backgroundX, float backgroundY, float behindX, float behindY,
                               float subjectX, float subjectY, float behindAlpha) {
        this.backgroundX = backgroundX;
        this.backgroundY = backgroundY;
        this.behindX = behindX;
        this.behindY = behindY;
        this.subjectX = subjectX;
        this.subjectY = subjectY;
        this.behindAlpha = behindAlpha;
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
        return answer(panPx, kind, tiltX, tiltY, FULL_STRENGTH, entranceProgress, animationsOn,
            screenWidthPx, screenHeightPx);
    }

    /** {@link #answer} with the parallax strength the user chose, 0..1. */
    public static LayeredPhotoLayers answer(float panPx, @Nullable PageKind kind,
                                            float tiltX, float tiltY, float strength,
                                            float entranceProgress, boolean animationsOn,
                                            int screenWidthPx, int screenHeightPx) {
        if (!animationsOn || screenWidthPx <= 0 || screenHeightPx <= 0) return REST;
        float[] out = new float[OUT_SIZE];
        answerInto(panPx, kind, tiltX, tiltY, strength, entranceProgress, animationsOn,
            screenWidthPx, screenHeightPx, out);
        return new LayeredPhotoLayers(out[OUT_BACKGROUND_X], out[OUT_BACKGROUND_Y],
            out[OUT_BEHIND_X], out[OUT_BEHIND_Y], out[OUT_SUBJECT_X], out[OUT_SUBJECT_Y],
            out[OUT_BEHIND_ALPHA]);
    }

    /** {@link #answerInto}'s slots: the background's offset... */
    public static final int OUT_BACKGROUND_X = 0;
    public static final int OUT_BACKGROUND_Y = 1;
    /** ...the widget behind's... */
    public static final int OUT_BEHIND_X = 2;
    public static final int OUT_BEHIND_Y = 3;
    /** ...the subject's... */
    public static final int OUT_SUBJECT_X = 4;
    public static final int OUT_SUBJECT_Y = 5;
    /** ...the widget behind's alpha... */
    public static final int OUT_BEHIND_ALPHA = 6;
    /**
     * ...and the rig's tilt, px: how far a layer of nearness 1 is moved by parallax, which every
     * layer's offset holds its nearness's share of. {@link #holdInto} scales it as one.
     */
    public static final int OUT_RIG_X = 7;
    public static final int OUT_RIG_Y = 8;
    /** The length of the array {@link #answerInto} writes. */
    public static final int OUT_SIZE = 9;

    /**
     * {@link #answer} written into {@code out} (at least {@link #OUT_SIZE} long) instead of a new
     * object, for the caller that asks on every frame of a slide; the same numbers either way.
     */
    public static void answerInto(float panPx, @Nullable PageKind kind,
                                  float tiltX, float tiltY, float entranceProgress,
                                  boolean animationsOn, int screenWidthPx, int screenHeightPx,
                                  @NonNull float[] out) {
        answerInto(panPx, kind, tiltX, tiltY, FULL_STRENGTH, entranceProgress, animationsOn,
            screenWidthPx, screenHeightPx, out);
    }

    /** {@link #answerInto} with the parallax strength the user chose, 0..1. */
    public static void answerInto(float panPx, @Nullable PageKind kind,
                                  float tiltX, float tiltY, float strength, float entranceProgress,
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
        float amount = clampUnit01Strength(strength);
        // The rig: how far parallax moves a layer of nearness 1, in px, this frame.
        float rigX = tilting ? clampUnit(tiltX) * TILT_TRAVEL_FRACTION * amount * width : 0f;
        float rigY = tilting ? clampUnit(tiltY) * TILT_TRAVEL_FRACTION * amount * height : 0f;

        // The unfinished share of the entrance, eased so it ends exactly at 0 and is monotonic.
        float eased = ease(clampUnit01(entranceProgress));
        float left = 1f - eased;

        float maxX = MAX_X_FRACTION * width;
        float maxY = MAX_Y_FRACTION * height;

        float partX = ENTRANCE_PART_FRACTION * width * left;
        out[OUT_BACKGROUND_X] = hold(NEAR_BACKGROUND * rigX - partX, maxX);
        out[OUT_BACKGROUND_Y] = hold(NEAR_BACKGROUND * rigY, maxY);
        out[OUT_SUBJECT_X] = hold(slide + NEAR_SUBJECT * rigX + partX, maxX);
        out[OUT_SUBJECT_Y] = hold(NEAR_SUBJECT * rigY, maxY);
        // The widget behind rides the background's slide and drops in on the entrance; parallax moves it
        // by its own nearness.
        out[OUT_BEHIND_X] = hold(-partX + NEAR_BEHIND * rigX, maxX);
        out[OUT_BEHIND_Y] = hold(NEAR_BEHIND * rigY + ENTRANCE_BEHIND_DROP_FRACTION * height * left, maxY);
        out[OUT_BEHIND_ALPHA] = eased;
        out[OUT_RIG_X] = rigX + 0f;
        out[OUT_RIG_Y] = rigY + 0f;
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
        // Parallax at full strength, either way: every layer moves with the tilt, the subject most.
        float tilt = TILT_TRAVEL_FRACTION * NEAR_SUBJECT;
        float tiltBackground = TILT_TRAVEL_FRACTION * NEAR_BACKGROUND;
        out[WallCanvas.RIGHT] = Math.min(MAX_X_FRACTION, Math.max(
            SLIDE_DEPTH * right + tilt + ENTRANCE_PART_FRACTION, tiltBackground));
        // Left of it when a layer moves right: the subject with a negative pan and tilt; the
        // background by its tilt and the entrance's parting.
        out[WallCanvas.LEFT] = Math.min(MAX_X_FRACTION, Math.max(
            SLIDE_DEPTH * left + tilt, tiltBackground + ENTRANCE_PART_FRACTION));
        // Up and down only tilt moves a picture; the widget behind's entrance drop moves no picture.
        float vertical = Math.min(MAX_Y_FRACTION, Math.max(tilt, tiltBackground));
        out[WallCanvas.TOP] = vertical;
        out[WallCanvas.BOTTOM] = vertical;
    }

    /**
     * Holds the background and the subject in {@code out} ({@link #answerInto}'s slots) to the
     * room the canvas has past the screen on each side now, in px, so no layer's edge enters the
     * screen: an x offset moves a layer left (it needs room on the right), a y offset moves it down
     * (it needs room above). The parallax rig is held as one: where a layer would run out of room,
     * the rig's tilt is scaled down for every layer, the widget behind with them, so the layers stop
     * together; what does not come from the tilt (a slide, the entrance) is held layer by layer.
     * A side with no room does not move that way.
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
        float rigX = out[OUT_RIG_X];
        float rigY = out[OUT_RIG_Y];
        // What each picture holds besides the rig: a slide, the entrance's parting.
        float restBackgroundX = out[OUT_BACKGROUND_X] - NEAR_BACKGROUND * rigX;
        float restSubjectX = out[OUT_SUBJECT_X] - NEAR_SUBJECT * rigX;
        float restBackgroundY = out[OUT_BACKGROUND_Y] - NEAR_BACKGROUND * rigY;
        float restSubjectY = out[OUT_SUBJECT_Y] - NEAR_SUBJECT * rigY;
        // The most of the rig every picture has room for, the same share for all of them.
        float shareX = rigShare(restBackgroundX, NEAR_BACKGROUND * rigX, restSubjectX, NEAR_SUBJECT * rigX,
            left, right);
        float shareY = rigShare(restBackgroundY, NEAR_BACKGROUND * rigY, restSubjectY, NEAR_SUBJECT * rigY,
            bottom, top);
        float heldRigX = rigX * shareX;
        float heldRigY = rigY * shareY;
        // What still does not fit (a slide past the room, which no share of the rig brings in) is
        // held layer by layer.
        out[OUT_BACKGROUND_X] = within(restBackgroundX + NEAR_BACKGROUND * heldRigX, left, right);
        out[OUT_BACKGROUND_Y] = within(restBackgroundY + NEAR_BACKGROUND * heldRigY, bottom, top);
        out[OUT_SUBJECT_X] = within(restSubjectX + NEAR_SUBJECT * heldRigX, left, right);
        out[OUT_SUBJECT_Y] = within(restSubjectY + NEAR_SUBJECT * heldRigY, bottom, top);
        out[OUT_BEHIND_X] = out[OUT_BEHIND_X] - NEAR_BEHIND * (rigX - heldRigX) + 0f;
        out[OUT_BEHIND_Y] = out[OUT_BEHIND_Y] - NEAR_BEHIND * (rigY - heldRigY) + 0f;
        out[OUT_RIG_X] = heldRigX + 0f;
        out[OUT_RIG_Y] = heldRigY + 0f;
    }

    /**
     * The largest share, 0..1, of the rig that keeps both pictures inside {@code -below..above}:
     * picture {@code i} stands at {@code rest_i + share * move_i}. A picture no share keeps inside
     * (its slide alone is past the room) does not limit the others; where the two disagree, the
     * smaller share is taken, the layers moving less.
     */
    private static float rigShare(float restA, float moveA, float restB, float moveB, float below, float above) {
        float highest = 1f;
        boolean limited = false;
        for (int i = 0; i < 2; i++) {
            float rest = i == 0 ? restA : restB;
            float move = i == 0 ? moveA : moveB;
            float from;
            float to;
            if (move == 0f) {
                if (rest < -below || rest > above) continue;
                from = 0f;
                to = 1f;
            } else {
                float a = (-below - rest) / move;
                float b = (above - rest) / move;
                from = Math.max(0f, Math.min(a, b));
                to = Math.min(1f, Math.max(a, b));
                if (from > to) continue;
            }
            highest = Math.min(highest, to);
            limited = true;
        }
        if (!limited) return 1f;
        return Math.max(0f, highest);
    }

    /** {@code value} held to {@code -below..above}; negative zero comes out as zero. */
    private static float within(float value, float below, float above) {
        return Math.max(-below, Math.min(above, value)) + 0f;
    }

    /** Writes {@link #REST}'s numbers into {@code out}. */
    public static void writeRest(@NonNull float[] out) {
        out[OUT_BACKGROUND_X] = 0f;
        out[OUT_BACKGROUND_Y] = 0f;
        out[OUT_BEHIND_X] = 0f;
        out[OUT_BEHIND_Y] = 0f;
        out[OUT_SUBJECT_X] = 0f;
        out[OUT_SUBJECT_Y] = 0f;
        out[OUT_BEHIND_ALPHA] = 1f;
        out[OUT_RIG_X] = 0f;
        out[OUT_RIG_Y] = 0f;
    }

    /** True when {@code out} holds {@link #REST}'s numbers: nothing is off its rest. */
    public static boolean isRest(@NonNull float[] out) {
        return out[OUT_BACKGROUND_X] == 0f && out[OUT_BACKGROUND_Y] == 0f
            && out[OUT_BEHIND_X] == 0f && out[OUT_BEHIND_Y] == 0f
            && out[OUT_SUBJECT_X] == 0f && out[OUT_SUBJECT_Y] == 0f
            && out[OUT_BEHIND_ALPHA] == 1f;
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

    /** A strength that is not a number is the full one; held to 0..1. */
    private static float clampUnit01Strength(float v) {
        return Float.isNaN(v) ? FULL_STRENGTH : Math.max(0f, Math.min(1f, v));
    }

    /** A progress that is not a number is a finished entrance. */
    private static float clampUnit01(float v) {
        return Float.isNaN(v) ? 1f : Math.max(0f, Math.min(1f, v));
    }

    private static float finiteOrZero(float v) {
        return Float.isNaN(v) || Float.isInfinite(v) ? 0f : v;
    }
}
