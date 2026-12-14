package com.termux.app.chrome.surface;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Draws a {@link PhysicalSurface.Spec}: the two shadow layers, the opaque fill, the lit top edge
 * and the rim. The surface stands inside the drawable's bounds, inset by the spec's
 * {@link PhysicalSurface.Spec#shadowInsets() shadow insets}, so the shadow is drawn within the
 * bounds and no parent clip cuts it. Paths are built on a bounds change, never per draw.
 *
 * <p>The shadow is {@code Paint.setShadowLayer} on the fill's own shape, which hardware canvases
 * honour for shapes from API 28; on API 26 and 27 the surface is shadowless (accepted, as for the
 * flip clock). CSS's spread has no counterpart there, so each layer's spread is folded into its blur.
 */
public final class PhysicalSurfaceDrawable extends Drawable {

    /** Android's blur radius to Gaussian sigma: sigma = radius * 0.57735 + 0.5 (Skia's convention). */
    private static final float BLUR_SIGMA_SCALE = 0.57735f;

    @NonNull private final PhysicalSurface.Spec mSpec;
    private final float mRadiusPx;
    private final float mDensity;
    @NonNull private final float[] mInsetsPx;

    private final Paint mFarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mNearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF mSurface = new RectF();
    private final RectF mRimRect = new RectF();
    private final Path mSurfacePath = new Path();
    private final Path mBelowEdgePath = new Path();

    public PhysicalSurfaceDrawable(@NonNull PhysicalSurface.Spec spec, float radiusPx, float density) {
        mSpec = spec;
        mRadiusPx = Math.max(0f, radiusPx);
        mDensity = density;
        float[] insets = spec.shadowInsets();
        mInsetsPx = new float[insets.length];
        for (int i = 0; i < insets.length; i++) mInsetsPx[i] = insets[i] * density;
        mFillPaint.setColor(spec.fill);
        mEdgePaint.setColor(spec.edge);
        mRimPaint.setColor(spec.rim);
        mRimPaint.setStyle(Paint.Style.STROKE);
        mRimPaint.setStrokeWidth(PhysicalSurface.RIM_DP * density);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            shadow(mFarPaint, spec.far);
            shadow(mNearPaint, spec.near);
        }
    }

    private void shadow(@NonNull Paint paint, @NonNull PhysicalSurface.Shadow layer) {
        // The caster is the fill itself, so the fill drawn after covers it and only the shadow shows.
        paint.setColor(mSpec.fill);
        float sigma = (layer.blurDp + layer.spreadDp) * mDensity / 2f;
        float radius = Math.max(0.5f, (sigma - 0.5f) / BLUR_SIGMA_SCALE);
        paint.setShadowLayer(radius, 0f, layer.offsetYDp * mDensity, layer.color);
    }

    /** The spec this drawable draws. */
    @NonNull
    public PhysicalSurface.Spec spec() {
        return mSpec;
    }

    /** Where the surface stands inside the bounds, for tests and outlines. */
    @NonNull
    public RectF surface() {
        return new RectF(mSurface);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        mSurface.set(bounds.left + mInsetsPx[0], bounds.top + mInsetsPx[1],
            bounds.right - mInsetsPx[2], bounds.bottom - mInsetsPx[3]);
        if (mSurface.width() < 0f) mSurface.right = mSurface.left;
        if (mSurface.height() < 0f) mSurface.bottom = mSurface.top;
        float radius = radius();
        mSurfacePath.reset();
        mSurfacePath.addRoundRect(mSurface, radius, radius, Path.Direction.CW);
        // The lit edge is the band of the shape its own copy, moved down by the edge, leaves bare.
        mBelowEdgePath.reset();
        mBelowEdgePath.addRoundRect(mSurface, radius, radius, Path.Direction.CW);
        mBelowEdgePath.offset(0f, PhysicalSurface.EDGE_DP * mDensity);
        float half = mRimPaint.getStrokeWidth() / 2f;
        mRimRect.set(mSurface);
        mRimRect.inset(half, half);
    }

    private float radius() {
        return Math.min(mRadiusPx, Math.min(mSurface.width(), mSurface.height()) / 2f);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mSurface.isEmpty()) return;
        float radius = radius();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            canvas.drawRoundRect(mSurface, radius, radius, mFarPaint);
            canvas.drawRoundRect(mSurface, radius, radius, mNearPaint);
        }
        canvas.drawRoundRect(mSurface, radius, radius, mFillPaint);
        int save = canvas.save();
        canvas.clipPath(mSurfacePath);
        canvas.clipOutPath(mBelowEdgePath);
        canvas.drawRect(mSurface, mEdgePaint);
        canvas.restoreToCount(save);
        float rimRadius = Math.max(0f, radius - mRimPaint.getStrokeWidth() / 2f);
        canvas.drawRoundRect(mRimRect, rimRadius, rimRadius, mRimPaint);
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        Rect rect = new Rect();
        mSurface.round(rect);
        outline.setRoundRect(rect, radius());
    }

    @Override
    public void setAlpha(int alpha) {
        // The surface is solid by contract: no alpha.
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        // Its colours are the theme's; no filter.
    }

    @Override
    public int getOpacity() {
        // Opaque in its surface, but the shadow margin round it is not.
        return PixelFormat.TRANSLUCENT;
    }
}
