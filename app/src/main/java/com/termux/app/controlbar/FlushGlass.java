package com.termux.app.controlbar;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

import androidx.annotation.NonNull;

/**
 * The bar's glass when it stands flush on a screen edge (Docked): the glass is cut for rounded
 * corners all round, so it is laid {@code extraPx} past the bar on that edge, which puts its
 * rounded corners there beyond the bar's edge where the bar's outline clips them. What shows has
 * square corners on the flush edge and the card's own radius elsewhere.
 */
final class FlushGlass extends DrawableWrapper {

    @NonNull private final ControlBarPlacement.FlushEdge mEdge;
    private final int mExtraPx;

    FlushGlass(@NonNull Drawable glass, @NonNull ControlBarPlacement.FlushEdge edge, int extraPx) {
        super(glass);
        mEdge = edge;
        mExtraPx = Math.max(0, extraPx);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        Drawable glass = getDrawable();
        if (glass == null) return;
        int extra = mExtraPx;
        glass.setBounds(
            bounds.left - (mEdge == ControlBarPlacement.FlushEdge.LEFT ? extra : 0),
            bounds.top - (mEdge == ControlBarPlacement.FlushEdge.TOP ? extra : 0),
            bounds.right + (mEdge == ControlBarPlacement.FlushEdge.RIGHT ? extra : 0),
            bounds.bottom + (mEdge == ControlBarPlacement.FlushEdge.BOTTOM ? extra : 0));
    }
}
