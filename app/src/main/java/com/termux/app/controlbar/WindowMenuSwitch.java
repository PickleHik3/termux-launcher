package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The window menu's switch at a row's end: a track with a round thumb at its end while on. It
 * only shows the state; the row is the control. Preallocated paints, no work in draw.
 */
final class WindowMenuSwitch extends Drawable {

    static final float WIDTH_DP = 44f;
    static final float HEIGHT_DP = 26f;
    private static final float THUMB_DP = 20f;
    private static final int OFF_ALPHA = 0x38;

    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBox = new RectF();
    private final float mDensity;
    private final boolean mOn;

    WindowMenuSwitch(float density, boolean on, int accent, int ink) {
        mDensity = density;
        mOn = on;
        mTrack.setColor(on ? accent : ColorUtils.setAlphaComponent(ink, OFF_ALPHA));
        mThumb.setColor(0xFFFFFFFF);
        setBounds(0, 0, Math.round(WIDTH_DP * density), Math.round(HEIGHT_DP * density));
    }

    boolean isOn() {
        return mOn;
    }

    /** The thumb's centre across a track {@code width} wide and {@code height} tall: at the end while on. */
    static float thumbCentreX(float width, float height, boolean on, float thumb) {
        float inset = (height - thumb) / 2f;
        return on ? width - inset - thumb / 2f : inset + thumb / 2f;
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.round(WIDTH_DP * mDensity);
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round(HEIGHT_DP * mDensity);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        float width = getBounds().width();
        float height = getBounds().height();
        mBox.set(getBounds());
        canvas.drawRoundRect(mBox, height / 2f, height / 2f, mTrack);
        float thumb = THUMB_DP * mDensity;
        canvas.drawCircle(getBounds().left + thumbCentreX(width, height, mOn, thumb),
            getBounds().top + height / 2f, thumb / 2f, mThumb);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(ColorFilter filter) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
