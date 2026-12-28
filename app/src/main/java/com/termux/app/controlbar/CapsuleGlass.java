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

    /** How much of the glass is left as the equipment comes in: all of it with none worn, none under the whole of it. */
    float glassLeft() {
        return mSkin == null ? 1f : 1f - mSkin.share();
    }

    /** Whether the sheen is drawn (off under battery saver and the system's contrast ask). */
    void setSheen(boolean on) {
        mSheenOn = on;
    }

    boolean sheen() {
        return mSheenOn;
    }

    /** What a case shows round the display that stands where a reading's capsule does, dp: the capsule reaches the bar's end. */
    private static final float DISPLAY_IN_X_DP = 2f;
    private static final float DISPLAY_IN_Y_DP = 3f;
    /** The same over and under a reading that fills its line: a number over its meter, a ring. */
    private static final float DISPLAY_FULL_IN_Y_DP = 1f;

    /**
     * The capsule whole: {@code backing} (already carrying its tint), the sheen and the border; under a
     * case, a reading's display, higher where what it shows fills its line ({@code fullLine}).
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int backing,
              @ColorInt int ink, @NonNull CapsuleLook.Role role, boolean fullLine) {
        if (glassLeft() > 0f) {
            drawFill(canvas, rect, radius, backing);
            drawFinish(canvas, rect, radius, ink, role);
        }
        // Tools and places stand on the case's slab itself; a reading glows on its display.
        if (mSkin == null || role != CapsuleLook.Role.STATUS) return;
        mInner.set(rect);
        float inY = (fullLine ? DISPLAY_FULL_IN_Y_DP : DISPLAY_IN_Y_DP) * mDensity;
        mInner.inset(DISPLAY_IN_X_DP * mDensity, inY);
        mSkin.drawDisplay(canvas, mInner, Math.max(0f, radius - inY));
    }

    /** {@link #draw(Canvas, RectF, float, int, int, CapsuleLook.Role, boolean)} for what stands on one line. */
    void draw(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int backing,
              @ColorInt int ink, @NonNull CapsuleLook.Role role) {
        draw(canvas, rect, radius, backing, ink, role, false);
    }

    /** The tint alone, for a caller that lays its own colour over it before {@link #drawFinish}. */
    void drawFill(@NonNull Canvas canvas, @NonNull RectF rect, float radius, @ColorInt int backing) {
        mFill.setColor(backing);
        mFill.setAlpha(Math.round((backing >>> 24) * glassLeft()));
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
        int alpha = Math.round(CapsuleLook.sheenAlpha(role, mSheenOn) * glassLeft());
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
        mBorder.setColor(ColorUtils.setAlphaComponent(ink, Math.round(CapsuleLook.borderAlpha() * glassLeft())));
        mInner.set(rect.left + stroke / 2f, rect.top + stroke / 2f, rect.right - stroke / 2f,
            rect.bottom - stroke / 2f);
        float edge = Math.max(0f, radius - stroke / 2f);
        canvas.drawRoundRect(mInner, edge, edge, mBorder);
    }
}
