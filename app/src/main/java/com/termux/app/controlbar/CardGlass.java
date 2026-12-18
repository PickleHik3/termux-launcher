package com.termux.app.controlbar;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

import androidx.annotation.NonNull;

/**
 * The top bar's glass as one card of it, split round the camera ({@link TopBarCamera}): the glass
 * laid from {@code fromPx} to {@code toPx} of the bar's width, where it rounds and rims itself.
 * Unlike an inset drawable it reports no padding, so wearing it never asks the bar for a layout.
 */
final class CardGlass extends DrawableWrapper {

    private final int mFromPx;
    private final int mToPx;

    CardGlass(@NonNull Drawable glass, int fromPx, int toPx) {
        super(glass);
        mFromPx = Math.max(0, fromPx);
        mToPx = Math.max(mFromPx, toPx);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        Drawable glass = getDrawable();
        if (glass == null) return;
        int left = Math.min(bounds.right, bounds.left + mFromPx);
        int right = Math.max(left, Math.min(bounds.right, bounds.left + mToPx));
        glass.setBounds(left, bounds.top, right, bounds.bottom);
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        padding.set(0, 0, 0, 0);
        return false;
    }
}
