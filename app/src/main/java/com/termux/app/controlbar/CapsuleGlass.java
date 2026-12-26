package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Draws a capsule in {@link CapsuleLook}: the tint, a faint sheen in the top band inside the
 * outline, and the fine border. The sheen's gradient (white to clear over its band) is built once
 * per band depth, not per frame; its strength is the paint's alpha. Allocates nothing per draw.
 */
final class CapsuleGlass {
    private float mDensity;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mClip = new Path();
    @NonNull private final RectF mInner = new RectF();
    @Nullable private LinearGradient mShader;
    private float mShaderBand = -1f;
    private boolean mSheenOn = true;

    CapsuleGlass(float density) {
        mBorder.setStyle(Paint.Style.STROKE);
        setDensity(density);
    }

    void setDensity(float density) {
        mDensity = density;
        mBorder.setStrokeWidth(CapsuleLook.BORDER_DP * density);
    }

    /** The equipment the capsules are pieces of while a screen effect is on. */
    @Nullable private com.termux.app.chrome.RetroCaseSkin mSkin;

    void setSkin(@Nullable com.termux.app.chrome.RetroCaseSkin skin) {
        mSkin = skin;
    }

    /** Whether the sheen is drawn (off under battery saver and the system's contrast ask). */
    void setSheen(boolean on) {
        mSheenOn = on;
    }

    boolean sheen() {
        return mSheenOn;
    }

    /** The capsule whole: {@code backing} (already carrying its tint), the sheen and the border. */
    void draw(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int backing,
              @ColorInt int ink, @NonNull CapsuleLook.Role role) {
        if (mSkin == null || !mSkin.hides()) {
            drawFill(canvas, rect, radius, backing);
            drawFinish(canvas, rect, radius, ink, role);
        }
        if (mSkin == null) return;
        if (role == CapsuleLook.Role.STATUS) mSkin.drawDisplay(canvas, rect, radius);
        else mSkin.drawWell(canvas, rect, radius);
    }

    /** The tint alone, for a caller that lays its own colour over it before {@link #drawFinish}. */
    void drawFill(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int backing) {
        mFill.setColor(backing);
        canvas.drawRoundRect(rect, radius, radius, mFill);
    }

    /** The sheen's gradient for a band {@code band} deep, built again only when the depth moves. */
    private void sheenShader(float band) {
        if (mShader == null || band != mShaderBand) {
            mShader = new LinearGradient(0f, 0f, 0f, band, 0xFFFFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP);
            mShaderBand = band;
            mSheen.setShader(mShader);
        }
    }

    /** The sheen and the border over what the capsule holds so far. */
    void drawFinish(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int ink,
                    @NonNull CapsuleLook.Role role) {
        float stroke = mBorder.getStrokeWidth();
        int alpha = CapsuleLook.sheenAlpha(role, mSheenOn);
        float band = CapsuleLook.sheenBandPx(rect.height(), mDensity);
        if (alpha > 0 && band > 0f) {
            sheenShader(band);
            mSheen.setAlpha(alpha);
            mInner.set(rect.left + stroke, rect.top + stroke, rect.right - stroke, rect.bottom - stroke);
            mClip.reset();
            float inner = Math.max(0f, radius - stroke);
            mClip.addRoundRect(mInner, inner, inner, Path.Direction.CW);
            int saved = canvas.save();
            canvas.clipPath(mClip);
            canvas.translate(mInner.left, mInner.top);
            canvas.drawRect(0f, 0f, mInner.width(), band, mSheen);
            canvas.restoreToCount(saved);
        }
        mBorder.setColor(ColorUtils.setAlphaComponent(ink, CapsuleLook.borderAlpha()));
        mInner.set(rect.left + stroke / 2f, rect.top + stroke / 2f, rect.right - stroke / 2f,
            rect.bottom - stroke / 2f);
        float edge = Math.max(0f, radius - stroke / 2f);
        canvas.drawRoundRect(mInner, edge, edge, mBorder);
    }
}
