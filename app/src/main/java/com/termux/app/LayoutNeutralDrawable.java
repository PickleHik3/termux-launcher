package com.termux.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Drawable delegate whose pixels participate in rendering but never in wrap-content sizing. */
final class LayoutNeutralDrawable extends Drawable
        implements com.termux.app.chrome.GlassWash.Washed {
    @NonNull private final Drawable mSource;

    LayoutNeutralDrawable(@NonNull Drawable source) {
        mSource = source;
    }

    /** The material this stands in for, for whoever scans a background for what it draws. */
    @NonNull
    Drawable source() {
        return mSource;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        mSource.setBounds(getBounds());
        mSource.draw(canvas);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        mSource.setBounds(bounds);
    }

    @Override
    public void setAlpha(int alpha) {
        mSource.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mSource.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override public void setWash(float share) { com.termux.app.chrome.GlassWash.apply(mSource, share); }

    @Override public int getIntrinsicWidth() { return 0; }
    @Override public int getIntrinsicHeight() { return 0; }
    @Override public int getMinimumWidth() { return 0; }
    @Override public int getMinimumHeight() { return 0; }

    @Override
    public int getOpacity() {
        return mSource.getOpacity();
    }
}
