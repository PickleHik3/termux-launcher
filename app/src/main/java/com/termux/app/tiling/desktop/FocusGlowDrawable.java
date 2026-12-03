package com.termux.app.tiling.desktop;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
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
    private boolean mStale = true;
    @NonNull private final Matrix mScale = new Matrix();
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
        mStale = true;
        invalidateSelf();
    }

    void setCornerRadius(float radius) {
        if (radius == mRadius) return;
        mRadius = radius;
        invalidateSelf();
    }

    /** The gradients run over a unit height and are scaled to the bounds at draw, so a resize rebuilds nothing. */
    private void build() {
        float h = 1f;
        mRimShader = new LinearGradient(0, 0, 0, h, FocusGlow.rim(mAccent, true, mStrength),
            FocusGlow.rim(mAccent, false, mStrength), Shader.TileMode.CLAMP);
        for (int i = 0; i < mGlowShaders.length; i++) {
            mGlowShaders[i] = new LinearGradient(0, 0, 0, h, FocusGlow.glow(mAccent, i, true, mStrength),
                FocusGlow.glow(mAccent, i, false, mStrength), Shader.TileMode.CLAMP);
        }
        mStale = false;
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (mStrength <= 0f || mAlpha == 0) return;
        Rect b = getBounds();
        if (b.isEmpty()) return;
        if (mStale) build();
        mScale.setScale(1f, Math.max(1f, b.height()));
        mScale.postTranslate(0f, b.top);
        float band = Math.max(1f, BAND_DP * mDensity);
        mPaint.setAlpha(mAlpha);
        mPaint.setStrokeWidth(band);
        for (int i = 0; i < mGlowShaders.length; i++) {
            float inset = band * (i + 0.5f);
            float r = Math.max(0f, mRadius - inset);
            mGlowShaders[i].setLocalMatrix(mScale);
            mPaint.setShader(mGlowShaders[i]);
            canvas.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, r, r, mPaint);
        }
        float stroke = Math.max(1f, RIM_STROKE_DP * mDensity);
        float inset = RIM_INSET_DP * mDensity + stroke / 2f;
        float r = Math.max(0f, mRadius - inset);
        mRimShader.setLocalMatrix(mScale);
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
