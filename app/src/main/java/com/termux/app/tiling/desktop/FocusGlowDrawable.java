package com.termux.app.tiling.desktop;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/**
 * One half of a window's focus cue, in its outline: the {@linkplain #GLOW glow}, a soft accent a few dp
 * deep hugging the edge, drawn beneath the content on the window's glass (so text is never tinted); or
 * the {@linkplain #RIM rim}, a thin lit line about 1dp in, strongest along the top and fading down the
 * sides, drawn over the content at the very edge.
 *
 * <p>Static, and built once per cue change: the gradients run over a unit height and each ring is a
 * clip of the box, filled through a vertical scale to the box's height, so a resize or a live drag
 * keeps the fade true and builds nothing. They are laid in the drawable's own coordinates.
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
    @NonNull private final Path mRing = new Path();
    @NonNull private final RectF mRect = new RectF();
    private final Shader[] mGlowShaders = new Shader[FocusGlow.GLOW_BAND_ALPHA.length];
    private Shader mRimShader;
    private Shader mHairShader;
    private float mRadius;
    private int mAccent;
    private float mStrength;
    private int mAlpha = 255;

    FocusGlowDrawable(float density, int parts) {
        mDensity = density;
        mParts = parts;
        mRing.setFillType(Path.FillType.EVEN_ODD);
    }

    /** Shows the cue at {@code strength} 0..1 in {@code accent} (0 hides it). */
    void setCue(int accent, float strength) {
        if (accent == mAccent && strength == mStrength) return;
        mAccent = accent;
        mStrength = strength;
        if (strength > 0f) build();
        invalidateSelf();
    }

    void setCornerRadius(float radius) {
        if (radius == mRadius) return;
        mRadius = radius;
        invalidateSelf();
    }

    /** Builds the unit-height gradients: only at a cue change, never in a draw or a move. */
    private void build() {
        if ((mParts & RIM) != 0) {
            mRimShader = new LinearGradient(0, 0, 0, 1f, FocusGlow.rim(mAccent, true, mStrength),
                FocusGlow.rim(mAccent, false, mStrength), Shader.TileMode.CLAMP);
            mHairShader = new LinearGradient(0, 0, 0, 1f, FocusGlow.hairline(mAccent, true, mStrength),
                FocusGlow.hairline(mAccent, false, mStrength), Shader.TileMode.CLAMP);
        }
        if ((mParts & GLOW) != 0) {
            for (int i = 0; i < mGlowShaders.length; i++) {
                mGlowShaders[i] = new LinearGradient(0, 0, 0, 1f, FocusGlow.glow(mAccent, i, true, mStrength),
                    FocusGlow.glow(mAccent, i, false, mStrength), Shader.TileMode.CLAMP);
            }
        }
    }

    @Override public void draw(@NonNull Canvas canvas) {
        if (mStrength <= 0f || mAlpha == 0) return;
        Rect b = getBounds();
        if (b.isEmpty()) return;
        int save = canvas.save();
        canvas.translate(b.left, b.top);
        mPaint.setAlpha(mAlpha);
        if ((mParts & GLOW) != 0 && mGlowShaders[0] != null) {
            float band = Math.max(1f, BAND_DP * mDensity);
            for (int i = 0; i < mGlowShaders.length; i++) {
                float centre = FocusGlow.glowInsetPx(i, band);
                drawRing(canvas, mGlowShaders[i], b.width(), b.height(), centre, band);
            }
        }
        if ((mParts & RIM) != 0 && mRimShader != null) {
            // The darker hairline between the outline and the lit line, so the edge reads on light grounds too.
            float gap = RIM_INSET_DP * mDensity;
            drawRing(canvas, mHairShader, b.width(), b.height(), gap / 2f, gap);
            float stroke = Math.max(1f, RIM_STROKE_DP * mDensity);
            drawRing(canvas, mRimShader, b.width(), b.height(), FocusGlow.rimInsetPx(RIM_INSET_DP * mDensity, stroke),
                stroke);
        }
        canvas.restoreToCount(save);
    }

    /** A ring {@code width} wide centred {@code centre} in from the outline, filled with {@code shader} over the box. */
    private void drawRing(@NonNull Canvas canvas, @NonNull Shader shader, float w, float h, float centre, float width) {
        float outer = FocusGlow.ringOuterPx(centre, width);
        float inner = FocusGlow.ringInnerPx(centre, width);
        mRing.reset();
        mRect.set(outer, outer, w - outer, h - outer);
        float ro = Math.max(0f, mRadius - outer);
        mRing.addRoundRect(mRect, ro, ro, Path.Direction.CW);
        mRect.set(inner, inner, w - inner, h - inner);
        float ri = Math.max(0f, mRadius - inner);
        mRing.addRoundRect(mRect, ri, ri, Path.Direction.CW);
        mPaint.setShader(shader);
        int save = canvas.save();
        canvas.clipPath(mRing);
        // The unit gradient is stretched to the box's height; the clip above is already in true px.
        canvas.scale(1f, h);
        canvas.drawRect(0f, 0f, w, 1f, mPaint);
        canvas.restoreToCount(save);
    }

    /** The cue's strength now, 0 when hidden. */
    float strength() {
        return mStrength;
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
