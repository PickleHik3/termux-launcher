package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * The card the Dock's plates stand in, as last placed: its size and its top and bottom corners. A
 * plate in one of the card's corners runs with the card's arc there ({@link
 * ConcentricCorner#facingPx}); {@link ControlBarView} sets it when the bar is placed or its corner
 * set, and the drawers read it as they draw. Allocates nothing per draw.
 */
final class DockCard {
    private final float mDensity;
    private float mWidthPx;
    private float mHeightPx;
    private float mTopCornerPx;
    private float mBottomCornerPx;
    @NonNull private final float[] mRadii = new float[8];
    @NonNull private final float[] mInset = new float[8];
    @NonNull private final Path mPath = new Path();

    DockCard(float density) {
        mDensity = density;
    }

    /** The card as placed; nothing before the first call, so every plate keeps its own corner. */
    void set(float widthPx, float heightPx, float topCornerPx, float bottomCornerPx) {
        mWidthPx = widthPx;
        mHeightPx = heightPx;
        mTopCornerPx = topCornerPx;
        mBottomCornerPx = bottomCornerPx;
    }

    /**
     * {@code rect}'s corners into the radii {@link #draw} and {@link #path} use, {@code ownPx} away
     * from the card's corners; returns whether any corner is not {@code ownPx}, so a caller can keep
     * its plain round rect.
     */
    boolean corners(@NonNull RectF rect, float ownPx) {
        if (mWidthPx <= 0f || mHeightPx <= 0f) return false;
        return ConcentricCorner.facingPx(rect.left, rect.top, rect.right, rect.bottom, mWidthPx, mHeightPx,
            mTopCornerPx, mBottomCornerPx, ownPx, mDensity, mRadii);
    }

    /** Corner {@code index} (top-left, top-right, bottom-right, bottom-left) as last worked out (tests). */
    float corner(int index) {
        return mRadii[2 * index];
    }

    /** The largest of the corners last worked out ({@link #corners}). */
    float largest() {
        float most = 0f;
        for (int i = 0; i < 8; i += 2) most = Math.max(most, mRadii[i]);
        return most;
    }

    /**
     * {@code rect} drawn with {@code paint}: its corners as {@link #corners} last worked them out,
     * each {@code insetPx} less (a border inside the plate).
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF rect, float insetPx, @NonNull Paint paint) {
        canvas.drawPath(path(rect, insetPx), paint);
    }

    /** The path of {@link #draw}, reused: valid until the next call. */
    @NonNull
    Path path(@NonNull RectF rect, float insetPx) {
        for (int i = 0; i < 8; i++) mInset[i] = Math.max(0f, mRadii[i] - insetPx);
        mPath.reset();
        mPath.addRoundRect(rect, mInset, Path.Direction.CW);
        return mPath;
    }
}
