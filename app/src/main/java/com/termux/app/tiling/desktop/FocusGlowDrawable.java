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
 * One half of a window's focus cue, in its outline: the {@linkplain #GLOW glow}, a soft accent a few dp
 * deep hugging the edge, drawn beneath the content on the window's glass (so text is never tinted); or
 * the {@linkplain #RIM rim}, a thin lit line about 1dp in, strongest along the top and fading down the
 * sides, drawn over the content at the very edge. Static: redrawn only when its window's focus or look
 * changes; the shaders are built at a cue change, a layout or a drag settling, never in a draw. They
 * are laid in the drawable's own coordinates, so the box may stand anywhere in its canvas.
 */
final class FocusGlowDrawable extends Drawable {

    /** Which half a drawable draws. */
    static final int GLOW = 1;
    static final int RIM = 2;

    static final float RIM_INSET_DP = 1f;
    static final float RIM_STROKE_DP = 1f;
    static final float BAND_DP = 2.5f;

    private final float mDensity;
    private final int mParts;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader[] mGlowShaders = new Shader[FocusGlow.GLOW_BAND_ALPHA.length];
    private Shader mRimShader;
    private float mRadius;
    private int mAccent;
    private float mStrength;
    /** The height the shaders were built for (0: none). */
    private int mBuiltHeight;
    /** A live drag or resize: the shaders built are kept (the fade is a touch off) until it settles. */
    private boolean mLive;
    private int mAlpha = 255;

    FocusGlowDrawable(float density, int parts) {
        mDensity = density;
        mParts = parts;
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

    /** During a live drag or resize the shaders are not rebuilt per height; settling rebuilds once. */
    void setLive(boolean live) {
        if (mLive == live) return;
        mLive = live;
        if (!live && mBuiltHeight != getBounds().height() && !getBounds().isEmpty()) {
            build(getBounds().height());
            invalidateSelf();
        }
    }

    /** Ends a live drag whose box is discarded: nothing is rebuilt for it (the next drag seeds its own). */
    void dismiss() {
        mLive = false;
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
        if ((mParts & RIM) != 0) {
            mRimShader = new LinearGradient(0, 0, 0, h, FocusGlow.rim(mAccent, true, mStrength),
                FocusGlow.rim(mAccent, false, mStrength), Shader.TileMode.CLAMP);
        }
        if ((mParts & GLOW) != 0) {
            for (int i = 0; i < mGlowShaders.length; i++) {
                mGlowShaders[i] = new LinearGradient(0, 0, 0, h, FocusGlow.glow(mAccent, i, true, mStrength),
                    FocusGlow.glow(mAccent, i, false, mStrength), Shader.TileMode.CLAMP);
            }
        }
        mBuiltHeight = height;
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (mStrength <= 0f || mAlpha == 0) return;
        Rect b = getBounds();
        if (b.isEmpty() || mBuiltHeight == 0) return;
        float w = b.width();
        float h = b.height();
        // The shaders start at the box's own top: draw in its coordinates.
        int save = canvas.save();
        canvas.translate(b.left, b.top);
        mPaint.setAlpha(mAlpha);
        if ((mParts & GLOW) != 0) {
            float band = Math.max(1f, BAND_DP * mDensity);
            mPaint.setStrokeWidth(band);
            for (int i = 0; i < mGlowShaders.length; i++) {
                float inset = FocusGlow.glowInsetPx(i, band);
                float r = Math.max(0f, mRadius - inset);
                mPaint.setShader(mGlowShaders[i]);
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, r, r, mPaint);
            }
        }
        if ((mParts & RIM) != 0) {
            float stroke = Math.max(1f, RIM_STROKE_DP * mDensity);
            float inset = FocusGlow.rimInsetPx(RIM_INSET_DP * mDensity, stroke);
            float r = Math.max(0f, mRadius - inset);
            mPaint.setShader(mRimShader);
            mPaint.setStrokeWidth(stroke);
            canvas.drawRoundRect(inset, inset, w - inset, h - inset, r, r, mPaint);
        }
        canvas.restoreToCount(save);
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
