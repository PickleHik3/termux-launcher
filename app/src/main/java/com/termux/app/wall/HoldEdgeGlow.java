package com.termux.app.wall;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * The glow of the tiling desktop's border hold: the held window's whole edge on the held side, as a
 * stroke following its rounded outline, lit in the accent from the finger outward along the edge
 * in both directions and full exactly when the hold fires. One instance per owner; it keeps its
 * paints, path and measure, so drawing allocates nothing. The extent and the finger's place on the
 * outline are pure functions, tested without a canvas.
 */
public final class HoldEdgeGlow {

    /** The bright core's breadth, in dp. */
    static final float CORE_DP = 3f;
    /** The soft halo's breadth, in dp. */
    static final float HALO_DP = 9f;
    /** How strong a refused hold's dim, unfilled edge shows, as a share of full. */
    public static final float REFUSED_ALPHA = 0.3f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mOutline = new Path();
    private final Path mLit = new Path();
    private final PathMeasure mMeasure = new PathMeasure();
    private final RectF mOval = new RectF();
    private final float[] mSpan = new float[2];

    public HoldEdgeGlow() {
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** The length of the outline of an edge of {@code extent} px with corners of {@code radius}. */
    public static float outlineLength(float extent, float radius) {
        float r = clampRadius(extent, radius);
        return extent - 2f * r + (float) Math.PI * r;
    }

    /** Where {@code pos} px along the edge (0 at its start) falls on the outline, in px of path. */
    public static float pathOffset(float pos, float extent, float radius) {
        float r = clampRadius(extent, radius);
        float p = pos < 0f ? 0f : pos > extent ? extent : pos;
        float arc = (float) Math.PI / 2f * r;
        if (p < r) return r == 0f ? 0f : p / r * arc;
        if (p > extent - r) return outlineLength(extent, radius) - (extent - p) / r * arc;
        return arc + (p - r);
    }

    /**
     * The lit stretch of the outline at hold {@code fill}: it grows from the finger's place
     * ({@code finger}, px along the edge) outward both ways and covers the whole outline exactly at
     * fill 1. Written to {@code out} as {start, end} in px of path.
     */
    @NonNull
    public static float[] span(float finger, float extent, float radius, float fill, @NonNull float[] out) {
        float length = outlineLength(extent, radius);
        float at = pathOffset(finger, extent, radius);
        float f = fill < 0f ? 0f : fill > 1f ? 1f : fill;
        float reach = f * Math.max(at, length - at);
        out[0] = Math.max(0f, at - reach);
        out[1] = Math.min(length, at + reach);
        return out;
    }

    private static float clampRadius(float extent, float radius) {
        return Math.max(0f, Math.min(radius, extent / 2f));
    }

    /**
     * Draws the edge of {@code rect} on {@code side}, lit from {@code finger} (x or y of the
     * finger, whichever runs along that edge) to {@code fill}, at {@code alpha} (0..1) in
     * {@code color}, {@code widen} times the usual breadth (a flash widens it).
     */
    public void draw(@NonNull Canvas canvas, @NonNull RectF rect, float radius,
                     @NonNull BorderDrag.Border side, float finger, float fill, float alpha,
                     float widen, float density, int color) {
        boolean sideways = side == BorderDrag.Border.LEFT || side == BorderDrag.Border.RIGHT;
        if (!sideways && side != BorderDrag.Border.TOP && side != BorderDrag.Border.BOTTOM) return;
        if (alpha <= 0f || fill <= 0f) return;
        float extent = sideways ? rect.height() : rect.width();
        float along = finger - (sideways ? rect.top : rect.left);
        buildOutline(rect, clampRadius(extent, radius), side);
        mMeasure.setPath(mOutline, false);
        span(along, extent, radius, fill, mSpan);
        if (mSpan[1] <= mSpan[0]) return;
        mLit.rewind();
        mMeasure.getSegment(mSpan[0], mSpan[1], mLit, true);
        int base = android.graphics.Color.alpha(color);
        mPaint.setColor(color);
        mPaint.setStrokeWidth(HALO_DP * density * widen);
        mPaint.setAlpha(Math.round(base * alpha * 0.35f));
        canvas.drawPath(mLit, mPaint);
        mPaint.setStrokeWidth(CORE_DP * density * widen);
        mPaint.setAlpha(Math.round(base * alpha));
        canvas.drawPath(mLit, mPaint);
    }

    /** The outline of {@code side}: start to end along the edge, round the corners at both ends. */
    private void buildOutline(@NonNull RectF b, float r, @NonNull BorderDrag.Border side) {
        Path p = mOutline;
        p.rewind();
        RectF o = mOval;
        float d = 2f * r;
        switch (side) {
            case LEFT:
                p.moveTo(b.left + r, b.top);
                o.set(b.left, b.top, b.left + d, b.top + d);
                p.arcTo(o, 270f, -90f);
                p.lineTo(b.left, b.bottom - r);
                o.set(b.left, b.bottom - d, b.left + d, b.bottom);
                p.arcTo(o, 180f, -90f);
                break;
            case RIGHT:
                p.moveTo(b.right - r, b.top);
                o.set(b.right - d, b.top, b.right, b.top + d);
                p.arcTo(o, 270f, 90f);
                p.lineTo(b.right, b.bottom - r);
                o.set(b.right - d, b.bottom - d, b.right, b.bottom);
                p.arcTo(o, 0f, 90f);
                break;
            case TOP:
                p.moveTo(b.left, b.top + r);
                o.set(b.left, b.top, b.left + d, b.top + d);
                p.arcTo(o, 180f, 90f);
                p.lineTo(b.right - r, b.top);
                o.set(b.right - d, b.top, b.right, b.top + d);
                p.arcTo(o, 270f, 90f);
                break;
            default:
                p.moveTo(b.left, b.bottom - r);
                o.set(b.left, b.bottom - d, b.left + d, b.bottom);
                p.arcTo(o, 180f, -90f);
                p.lineTo(b.right - r, b.bottom);
                o.set(b.right - d, b.bottom - d, b.right, b.bottom);
                p.arcTo(o, 90f, -90f);
                break;
        }
    }
}
