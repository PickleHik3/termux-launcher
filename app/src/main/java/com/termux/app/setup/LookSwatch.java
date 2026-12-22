package com.termux.app.setup;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.termux.app.look.TrmxLookSource;
import com.termux.app.look.TrmxProperty;

/**
 * A Look in small: a picture with shapes in it, and a pane of the Look's glass over half of it. What
 * shows of the shapes through the pane is its Blur and Opacity. Drawn from the Look's own numbers,
 * with nothing sampled or kept.
 */
final class LookSwatch extends Drawable {

    private static final float CORNER_DP = 10f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mAt = new RectF();
    private final RectF mPane = new RectF();
    private final android.graphics.Path mClip = new android.graphics.Path();
    private final int mFrom, mTo, mShape, mGlass, mRim;
    private final float mThrough;
    private final float mCorner;
    private final float mLine;
    @Nullable private Shader mGround;

    LookSwatch(@NonNull View view, @Nullable TrmxLookSource.Look look) {
        int surface = SetupUi.surface(view);
        int accent = SetupUi.accent(view);
        mFrom = accent;
        mTo = MaterialColors.getColor(view, com.google.android.material.R.attr.colorTertiary, accent);
        mShape = ColorUtils.setAlphaComponent(SetupUi.onSurface(view), 150);
        int opacity = look == null ? 100 : look.opacity;
        int tint = look == null ? 0 : look.tintPercent;
        mGlass = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(surface, accent, tint / 100f),
            Math.round(opacity * 2.55f));
        // Blur takes the shapes away before the Opacity covers them.
        mThrough = look == null ? 0f
            : Math.max(0f, 1f - look.blur / (TrmxProperty.BLUR.clamp(Integer.MAX_VALUE) * 0.5f));
        mRim = ColorUtils.setAlphaComponent(SetupUi.onSurface(view), look == null ? 60 : 40 + look.shine);
        mCorner = SetupUi.dp(view.getContext(), CORNER_DP);
        mLine = Math.max(1f, SetupUi.dp(view.getContext(), 1));
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        mAt.set(bounds);
        mPane.set(mAt.left + mAt.width() * 0.34f, mAt.top + mAt.height() * 0.2f,
            mAt.right - mAt.width() * 0.08f, mAt.bottom - mAt.height() * 0.2f);
        mClip.reset();
        mClip.addRoundRect(mAt, mCorner, mCorner, android.graphics.Path.Direction.CW);
        mGround = new LinearGradient(mAt.left, mAt.top, mAt.right, mAt.bottom, mFrom, mTo, Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(mClip);
        ground(canvas, mAt);
        shapes(canvas, 1f);
        canvas.save();
        canvas.clipRect(mPane);
        ground(canvas, mPane);
        shapes(canvas, mThrough);
        canvas.restore();
        mPaint.setColor(mGlass);
        canvas.drawRoundRect(mPane, mCorner / 2f, mCorner / 2f, mPaint);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(mLine);
        mPaint.setColor(mRim);
        canvas.drawRoundRect(mPane, mCorner / 2f, mCorner / 2f, mPaint);
        mPaint.setStyle(Paint.Style.FILL);
        canvas.restoreToCount(save);
    }

    private void ground(@NonNull Canvas canvas, @NonNull RectF at) {
        mPaint.setColor(0xFF000000);
        mPaint.setShader(mGround);
        canvas.drawRect(at, mPaint);
        mPaint.setShader(null);
    }

    private void shapes(@NonNull Canvas canvas, float strength) {
        if (strength <= 0f) return;
        mPaint.setColor(ColorUtils.setAlphaComponent(mShape, Math.round(150 * strength)));
        float r = mAt.height() * 0.17f;
        for (int i = 0; i < 6; i++)
            canvas.drawCircle(mAt.left + mAt.width() * (0.08f + 0.17f * i),
                mAt.top + mAt.height() * (i % 2 == 0 ? 0.32f : 0.7f), r, mPaint);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
