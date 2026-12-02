package com.termux.app.launcher.drawer;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ChromeShade;

/**
 * The keyboard highlight: a soft glass plate, a low-alpha wash in the chrome's ink from
 * {@link ChromeShade}, no outline. It ignores its own bounds and draws in {@link #setInner}'s
 * rectangle, so the cell can hug its content while the background stays the whole view.
 */
final class AppDrawerGlassBeadDrawable extends Drawable {

    private static final int WASH_SEED = 0x26FFFFFF;
    private static final int WASH_FLOOR = 0x26;
    private static final int WASH_REST = 0x08FFFFFF;

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private float mRadiusPx;
    private int mLeft;
    private int mTop;
    private int mRight;
    private int mBottom;

    AppDrawerGlassBeadDrawable(float density) {
        resolveColors();
    }

    /** Re-reads the chrome's tokens: its polarity moves with a theme or wallpaper change. */
    void resolveColors() {
        int wash = ChromeShade.stateFill(WASH_SEED, WASH_REST);
        // The plate has no lit edge to carry it: never fainter than the wash the bead had.
        if (android.graphics.Color.alpha(wash) < WASH_FLOOR) {
            wash = (wash & 0x00FFFFFF) | (WASH_FLOOR << 24);
        }
        mFill.setColor(wash);
        invalidateSelf();
    }

    /** Sets where the bead is drawn, in the view's own pixels; compares before it rebuilds. */
    void setInner(int left, int top, int right, int bottom, float radiusPx) {
        if (mLeft == left && mTop == top && mRight == right && mBottom == bottom
            && mRadiusPx == radiusPx) return;
        mLeft = left;
        mTop = top;
        mRight = right;
        mBottom = bottom;
        mRadiusPx = radiusPx;
        invalidateSelf();
    }

    int innerLeft() { return mLeft; }
    int innerTop() { return mTop; }
    int innerRight() { return mRight; }
    int innerBottom() { return mBottom; }
    float radiusPx() { return mRadiusPx; }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mRight <= mLeft || mBottom <= mTop) return;
        mRect.set(mLeft, mTop, mRight, mBottom);
        canvas.drawRoundRect(mRect, mRadiusPx, mRadiusPx, mFill);
    }

    /** The colours carry their own alpha and the cell fades through the view's, so this is a no-op. */
    @Override public void setAlpha(int alpha) {}

    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mFill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
