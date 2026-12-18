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

    private final int mLeftPx;
    private final int mTopPx;
    private final int mRightPx;
    private final int mBottomPx;

    FlushGlass(@NonNull Drawable glass, @NonNull ControlBarPlacement.FlushEdge edge, int extraPx) {
        this(glass, edge == ControlBarPlacement.FlushEdge.LEFT ? extraPx : 0,
            edge == ControlBarPlacement.FlushEdge.TOP ? extraPx : 0,
            edge == ControlBarPlacement.FlushEdge.RIGHT ? extraPx : 0,
            edge == ControlBarPlacement.FlushEdge.BOTTOM ? extraPx : 0);
    }

    /** Laid past each edge by its own amount: square on every edge given more than the corner. */
    FlushGlass(@NonNull Drawable glass, int leftPx, int topPx, int rightPx, int bottomPx) {
        super(glass);
        mLeftPx = Math.max(0, leftPx);
        mTopPx = Math.max(0, topPx);
        mRightPx = Math.max(0, rightPx);
        mBottomPx = Math.max(0, bottomPx);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        Drawable glass = getDrawable();
        if (glass == null) return;
        glass.setBounds(bounds.left - mLeftPx, bounds.top - mTopPx, bounds.right + mRightPx,
            bounds.bottom + mBottomPx);
    }
}
