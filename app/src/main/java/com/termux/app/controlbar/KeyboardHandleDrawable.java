package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;

/**
 * The keyboard's grab handle ({@link KeyboardHandle}): a short glass bar centred in its bounds,
 * drawn as the window pill at rest (TilingTabStrip): the ink as a translucent fill, a rim and a
 * lit top edge. While a finger is down on it ({@link #setPressed}) it glows in the accent. It
 * draws only when asked: nothing repaints at rest.
 */
public final class KeyboardHandleDrawable extends Drawable {

    /** The rest fill's alpha over the ink, as the window pill's dim glass. */
    static final int GLASS_ALPHA = 0x33;
    /** The glow round the pressed bar: its spread in dp and its alpha over the accent. */
    static final float GLOW_DP = 3f;
    static final int GLOW_ALPHA = 0x59;

    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDensity;
    private final int mRim;
    private final int mEdge;
    private int mInk = 0xFFFFFFFF;
    private int mAccent = 0xFF8AB4F8;
    private boolean mPressed;
    /** The drawable's own alpha ({@link #setAlpha}), multiplied into each colour drawn. */
    private int mAlpha = 0xFF;

    public KeyboardHandleDrawable(@NonNull Context context) {
        mDensity = context.getResources().getDisplayMetrics().density;
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mRim = spec.rim;
        mEdge = spec.edge;
    }

    /** The scheme's ink for the glass and the accent the press glows in; redraws only on a change. */
    public void setInks(int ink, int accent) {
        if (mInk == ink && mAccent == accent) return;
        mInk = ink;
        mAccent = accent;
        invalidateSelf();
    }

    /** A finger is down on the handle ({@code pressed}) or let go. */
    public void setPressed(boolean pressed) {
        if (mPressed == pressed) return;
        mPressed = pressed;
        invalidateSelf();
    }

    /** A host that wears this drawable as a view's art lights it with the view's pressed state. */
    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean pressed = false;
        for (int attr : state) {
            if (attr == android.R.attr.state_pressed) pressed = true;
        }
        setPressed(pressed);
        return false;
    }

    public boolean pressed() {
        return mPressed;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float w = KeyboardHandle.BAR_WIDTH_DP * mDensity;
        float h = KeyboardHandle.BAR_HEIGHT_DP * mDensity;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float left = cx - w / 2f;
        float top = cy - h / 2f;
        float right = cx + w / 2f;
        float bottom = cy + h / 2f;
        float r = h / 2f;
        mPaint.setStyle(Paint.Style.FILL);
        if (mPressed) {
            float glow = GLOW_DP * mDensity;
            mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mAccent, GLOW_ALPHA)));
            canvas.drawRoundRect(left - glow, top - glow, right + glow, bottom + glow, r + glow,
                r + glow, mPaint);
            mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mAccent, 0xFF)));
            canvas.drawRoundRect(left, top, right, bottom, r, r, mPaint);
            return;
        }
        mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mInk, GLASS_ALPHA)));
        canvas.drawRoundRect(left, top, right, bottom, r, r, mPaint);
        float stroke = Math.max(1f, PhysicalSurface.RIM_DP * mDensity * 0.5f);
        float s2 = stroke / 2f;
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(stroke);
        mPaint.setColor(scaled(mRim));
        canvas.drawRoundRect(left + s2, top + s2, right - s2, bottom - s2, r - s2, r - s2, mPaint);
        // The lit edge along its top half.
        int save = canvas.save();
        canvas.clipRect(left, top, right, cy);
        mPaint.setColor(scaled(mEdge));
        canvas.drawRoundRect(left + s2, top + s2, right - s2, bottom - s2, r - s2, r - s2, mPaint);
        canvas.restoreToCount(save);
        mPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void setAlpha(int alpha) {
        if (mAlpha == alpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    /** {@code color} with this drawable's alpha multiplied into its own; no allocation. */
    private int scaled(int color) {
        if (mAlpha == 0xFF) return color;
        int a = (color >>> 24) * mAlpha / 0xFF;
        return (color & 0x00FFFFFF) | (a << 24);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
