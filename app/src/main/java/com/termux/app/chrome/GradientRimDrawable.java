package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

/**
 * The gradient rim: a rounded stroke whose colour runs diagonally from {@code start} at the
 * top-left to {@code end} at the bottom-right, over the drawable's bounds. Fills nothing. Its
 * outline is the rounded rect, so it can stand in for the hairline as a capsule's background.
 *
 * <p>Moving it makes no new gradient: one is stretched over the bounds, so a card that is drawn into
 * a new rectangle every frame (the app drawer's, {@link #overGlass}) wears the same rim.</p>
 */
public final class GradientRimDrawable extends Drawable implements GlassTop.Topped {

    private float mRadiusPx;
    private final float mStrokePx;
    private final int mStart;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final LinearGradient mShader;
    private final Matrix mShaderMatrix = new Matrix();
    /** The gradient's own ends, and where they go: the bounds' top-left and bottom-right. */
    private static final float[] UNIT = {0f, 0f, 1f, 0f};
    private final float[] mEnds = new float[4];

    GradientRimDrawable(float radiusPx, float strokePx, int start, int end) {
        mRadiusPx = radiusPx;
        mStrokePx = Math.max(1f, strokePx);
        mStart = start;
        mShader = new LinearGradient(0f, 0f, 1f, 0f, start, end, Shader.TileMode.CLAMP);
        mPaint.setShader(mShader);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(mStrokePx);
    }

    /** The rim every surface wears over its glass ({@link GlassSurfaceFactory#rimDrawable}). */
    @NonNull
    public static GradientRimDrawable overGlass(float radiusPx, float density) {
        return new GradientRimDrawable(radiusPx, Math.max(1, Math.round(density)),
            GlassTokens.RIM_OVER_GLASS_START, GlassTokens.RIM_OVER_GLASS_END);
    }

    /** The corners of a card whose radius moves with it. */
    public void setRadiusPx(float radiusPx) {
        if (mRadiusPx == radiusPx) return;
        mRadiusPx = radiusPx;
        invalidateSelf();
    }

    /** The corner radius it strokes, in px. */
    float radiusPx() {
        return mRadiusPx;
    }

    /** The colour at the top-left end of the gradient. */
    @VisibleForTesting
    int startColor() {
        return mStart;
    }

    /** The top edge's distance below the bounds' own ({@link GlassTop}). */
    private int mTopPx;

    @Override
    public void setGlassTopPx(int topPx) {
        if (mTopPx == topPx) return;
        mTopPx = topPx;
        shade();
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        shade();
    }

    private void shade() {
        Rect bounds = getBounds();
        mEnds[0] = bounds.left;
        mEnds[1] = bounds.top + mTopPx;
        mEnds[2] = bounds.right;
        mEnds[3] = bounds.bottom;
        mShaderMatrix.setPolyToPoly(UNIT, 0, mEnds, 0, 2);
        mShader.setLocalMatrix(mShaderMatrix);
        // The paint holds the shader as it was when set: hand it the moved one.
        mPaint.setShader(mShader);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        float half = mStrokePx / 2f;
        mRect.set(bounds.left + half, bounds.top + mTopPx + half, bounds.right - half, bounds.bottom - half);
        float radius = Math.max(0f, mRadiusPx - half);
        canvas.drawRoundRect(mRect, radius, radius, mPaint);
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        outline.setRoundRect(getBounds(), mRadiusPx);
    }

    @Override public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
