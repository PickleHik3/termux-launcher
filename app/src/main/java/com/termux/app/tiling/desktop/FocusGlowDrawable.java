package com.termux.app.tiling.desktop;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/**
 * A window's focus cue, laid over its glass inside its outline: a thin lit rim about 1dp in, strongest
 * along the top and fading down the sides, and a soft accent glow a few dp deep hugging the edge. It
 * is translucent and kept to the edge so the content is neither tinted nor dimmed. Static: it is
 * redrawn only when its window's focus or look changes; the shaders are built then, never per draw.
 */
final class FocusGlowDrawable extends Drawable {

    static final float RIM_INSET_DP = 1f;
    static final float RIM_STROKE_DP = 1f;
    static final float BAND_DP = 2.5f;

    private final float mDensity;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader[] mGlowShaders = new Shader[FocusGlow.GLOW_BAND_ALPHA.length];
    private Shader mRimShader;
    private float mRadius;
    private int mAccent;
    private float mStrength;
    /** The content's rect in this drawable's coordinates: the glow stays out of it, on the glass. */
    @NonNull private final Rect mContent = new Rect();
    private boolean mHasContent;
    /** The titlebar's band, kept clear too. */
    @NonNull private final Rect mBand = new Rect();
    private boolean mHasBand;
    /** The height the shaders were built for (0: none). */
    private int mBuiltHeight;
    /** A live drag or resize: the shaders built are kept (the fade is a touch off) until it settles. */
    private boolean mLive;
    private int mAlpha = 255;

    FocusGlowDrawable(float density) {
        mDensity = density;
        mPaint.setStyle(Paint.Style.STROKE);
    }

    /** Shows the cue at {@code strength} 0..1 in {@code accent} (0 hides it). */
    void setCue(int accent, float strength) {
        if (accent == mAccent && strength == mStrength) return;
        mAccent = accent;
        mStrength = strength;
        mBuiltHeight = 0;
        if (!getBounds().isEmpty()) build(getBounds().height());
        invalidateSelf();
    }

    /** Keeps the glow out of {@code left..right, top..bottom} (the window's content); an empty rect clears it. */
    void setContent(int left, int top, int right, int bottom) {
        if (left >= right || top >= bottom) {
            mHasContent = false;
            return;
        }
        mHasContent = true;
        mContent.set(left, top, right, bottom);
    }

    /** Keeps the glow out of the titlebar's band too; an empty rect clears it. */
    void setBand(int left, int top, int right, int bottom) {
        mHasBand = left < right && top < bottom;
        if (mHasBand) mBand.set(left, top, right, bottom);
    }

    /** During a live drag or resize the shaders are not rebuilt per height; settling rebuilds once. */
    void setLive(boolean live) {
        if (mLive == live) return;
        mLive = live;
        if (!live && mBuiltHeight != getBounds().height() && !getBounds().isEmpty()) {
            build(getBounds().height());
            invalidateSelf();
        }
    }

    void setCornerRadius(float radius) {
        if (radius == mRadius) return;
        mRadius = radius;
        invalidateSelf();
    }

    @Override protected void onBoundsChange(Rect bounds) {
        if (bounds.isEmpty() || mStrength <= 0f) return;
        if (mLive && mBuiltHeight > 0) return;
        if (mBuiltHeight != bounds.height()) build(bounds.height());
    }

    /** Builds the gradients for {@code height}: at a layout, a cue change or a drag settling, never in a draw. */
    private void build(int height) {
        if (mStrength <= 0f) return;
        float h = Math.max(1, height);
        mRimShader = new LinearGradient(0, 0, 0, h, FocusGlow.rim(mAccent, true, mStrength),
            FocusGlow.rim(mAccent, false, mStrength), Shader.TileMode.CLAMP);
        for (int i = 0; i < mGlowShaders.length; i++) {
            mGlowShaders[i] = new LinearGradient(0, 0, 0, h, FocusGlow.glow(mAccent, i, true, mStrength),
                FocusGlow.glow(mAccent, i, false, mStrength), Shader.TileMode.CLAMP);
        }
        mBuiltHeight = height;
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (mStrength <= 0f || mAlpha == 0 || mRimShader == null) return;
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float band = Math.max(1f, BAND_DP * mDensity);
        mPaint.setAlpha(mAlpha);
        mPaint.setStrokeWidth(band);
        int save = canvas.save();
        if (mHasContent) canvas.clipOutRect(mContent);
        if (mHasBand) canvas.clipOutRect(mBand);
        for (int i = 0; i < mGlowShaders.length; i++) {
            float inset = band * (i + 0.5f);
            float r = Math.max(0f, mRadius - inset);
            mPaint.setShader(mGlowShaders[i]);
            canvas.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, r, r, mPaint);
        }
        canvas.restoreToCount(save);
        float stroke = Math.max(1f, RIM_STROKE_DP * mDensity);
        float inset = RIM_INSET_DP * mDensity + stroke / 2f;
        float r = Math.max(0f, mRadius - inset);
        mPaint.setShader(mRimShader);
        mPaint.setStrokeWidth(stroke);
        canvas.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, r, r, mPaint);
    }

    @Override public void setAlpha(int alpha) {
        if (alpha == mAlpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter colorFilter) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
