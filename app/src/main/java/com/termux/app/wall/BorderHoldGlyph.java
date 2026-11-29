package com.termux.app.wall;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;

/**
 * The small {@code <} or {@code >} a border hold shows at its border as it fills ({@link
 * BorderHold}): a chevron in the rim's accent that grows and brightens with the hold and points the
 * way the row will page. One instance per owner; it keeps its paint and path, so drawing it
 * allocates nothing. The size and alpha are pure functions of the strength so they are tested
 * without a canvas.
 */
public final class BorderHoldGlyph {

    /** The chevron's height at full, in dp. */
    public static final float SIZE_DP = 28f;
    /** Its size when it first shows, as a share of full. */
    static final float MIN_SCALE = 0.6f;
    /** How far its tip stands from the border, in dp. */
    public static final float INSET_DP = 10f;
    static final float STROKE_DP = 3f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    public BorderHoldGlyph() {
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** The chevron's size for a hold's {@code strength}: it grows from {@link #MIN_SCALE} to full. */
    static float scale(float strength) {
        float s = strength < 0f ? 0f : strength > 1f ? 1f : strength;
        return MIN_SCALE + (1f - MIN_SCALE) * s;
    }

    /** Its alpha, 0..255, for a hold's {@code strength}. */
    static int alpha(float strength) {
        float s = strength < 0f ? 0f : strength > 1f ? 1f : strength;
        return Math.round(255f * s);
    }

    /**
     * Draws the glyph for {@code side} (LEFT points {@code <}, RIGHT {@code >}) on the border at
     * {@code edgeX}, centred on {@code centreY}, in {@code color} at {@code strength}.
     */
    public void draw(@NonNull Canvas canvas, @NonNull BorderDrag.Border side, float edgeX,
                     float centreY, float strength, float density, int color) {
        int dir = BorderHold.steps(side);
        if (dir == 0 || strength <= 0f) return;
        float scale = scale(strength);
        float half = SIZE_DP * density * scale / 2f;
        float inset = INSET_DP * density;
        // Left: the tip points left, standing inset into the screen from the edge; right mirrors it.
        float tipX = edgeX - dir * inset;
        float backX = tipX - dir * half * 0.6f;
        mPath.rewind();
        mPath.moveTo(backX, centreY - half);
        mPath.lineTo(tipX, centreY);
        mPath.lineTo(backX, centreY + half);
        mPaint.setColor(color);
        mPaint.setAlpha(Math.round(alpha(strength) * (android.graphics.Color.alpha(color) / 255f)));
        mPaint.setStrokeWidth(STROKE_DP * density);
        canvas.drawPath(mPath, mPaint);
    }

    // ---- the tiling desktop's row of three, stood clear of the thumb ------------------------------

    /** How many chevrons the row has. */
    public static final int ROW_COUNT = 3;
    /** One row chevron's height, in dp: readable at a glance. */
    public static final float ROW_SIZE_DP = 22f;
    /** The distance between two chevrons' middles along the edge, in dp. */
    public static final float ROW_PITCH_DP = 30f;
    /** How far the row's tips stand from the held edge, in dp. */
    public static final float ROW_INSET_DP = 16f;
    /** A finger nearer than this to the row's spot sends the row to its far side, in dp. */
    public static final float ROW_AVOID_DP = 72f;

    /**
     * Where the row's middle stands along the held edge, in px: at {@code middle} unless the finger
     * ({@code finger}) is within {@code avoidPx} of it, when the row moves to the other side of the
     * finger, {@code avoidPx} from it (the side {@code middle} lies on; the opposite one when that
     * leaves {@code [min, max]}). Never under the thumb.
     */
    public static float rowCentre(float middle, float finger, float avoidPx, float min, float max) {
        float c = middle;
        if (Math.abs(middle - finger) < avoidPx) {
            float dir = middle >= finger ? 1f : -1f;
            c = finger + dir * avoidPx;
            if (c > max || c < min) c = finger - dir * avoidPx;
        }
        return c < min ? min : c > max ? max : c;
    }

    /**
     * Chevron {@code index}'s alpha, 0..255, at hold {@code fill}: each takes a third of the fill,
     * the nearest to the finger first ({@code index} counts from it), so they light in sequence
     * from progress alone.
     */
    public static int rowAlpha(int index, float fill) {
        float f = fill < 0f ? 0f : fill > 1f ? 1f : fill;
        float a = f * ROW_COUNT - index;
        a = a < 0f ? 0f : a > 1f ? 1f : a;
        return Math.round(255f * a);
    }

    /**
     * Draws the row for the edge {@code side} of a window whose tips stand off {@code edge} (x for
     * LEFT and RIGHT, y for TOP and BOTTOM), centred at {@code centre} along the edge. Chevrons
     * point the way the hold steps. {@code fingerBefore}: the finger lies before the row along the
     * edge, so the first chevron is the lowest-coordinate one. Allocation-free.
     */
    public void drawRow(@NonNull Canvas canvas, @NonNull BorderDrag.Border side, float edge,
                        float centre, boolean fingerBefore, float fill, float density, int color) {
        boolean sideways = side == BorderDrag.Border.LEFT || side == BorderDrag.Border.RIGHT;
        int dir = sideways ? BorderHold.steps(side) : BorderHold.verticalSteps(side);
        if (dir == 0 || fill <= 0f) return;
        float half = ROW_SIZE_DP * density / 2f;
        float tip = edge - dir * ROW_INSET_DP * density;
        float back = tip - dir * half * 0.6f;
        float pitch = ROW_PITCH_DP * density;
        mPaint.setColor(color);
        mPaint.setStrokeWidth(STROKE_DP * density);
        for (int i = 0; i < ROW_COUNT; i++) {
            int slot = fingerBefore ? i : ROW_COUNT - 1 - i;
            int alpha = Math.round(rowAlpha(i, fill) * (android.graphics.Color.alpha(color) / 255f));
            if (alpha <= 0) continue;
            float at = centre + (slot - (ROW_COUNT - 1) / 2f) * pitch;
            mPath.rewind();
            if (sideways) {
                mPath.moveTo(back, at - half);
                mPath.lineTo(tip, at);
                mPath.lineTo(back, at + half);
            } else {
                mPath.moveTo(at - half, back);
                mPath.lineTo(at, tip);
                mPath.lineTo(at + half, back);
            }
            mPaint.setAlpha(alpha);
            canvas.drawPath(mPath, mPaint);
        }
    }
}
