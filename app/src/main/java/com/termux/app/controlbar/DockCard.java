package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * The card the Dock's plates stand in, as last placed: its size and its four corners. A
 * plate in one of the card's corners runs with the card's arc there ({@link
 * ConcentricCorner#facingPx}); {@link ControlBarView} sets it when the bar is placed or its corner
 * set, and the drawers read it as they draw. Allocates nothing per draw.
 */
final class DockCard {
    private float mDensity;
    private float mWidthPx;
    private float mHeightPx;
    /** Top-left, top-right, bottom-right, bottom-left: a flush side is square. */
    @NonNull private final float[] mCard = new float[4];
    @NonNull private final float[] mRadii = new float[8];
    @NonNull private final float[] mInset = new float[8];
    @NonNull private final Path mPath = new Path();

    DockCard(float density) {
        mDensity = density;
    }

    /** Whether the plates pass the corners as they scroll. */
    private boolean mPassing;

    void setPassing(boolean passing) {
        mPassing = passing;
    }

    void setDensity(float density) {
        mDensity = density;
    }

    /**
     * The card as placed, square on its {@code flush} side; nothing before the first call, so
     * every plate keeps its own corner.
     */
    void set(float widthPx, float heightPx, float topCornerPx, float bottomCornerPx,
             @NonNull ControlBarPlacement.FlushEdge flush) {
        mWidthPx = widthPx;
        mHeightPx = heightPx;
        for (int i = 0; i < 8; i++) mInset[i] = i < 4 ? topCornerPx : bottomCornerPx;
        flush.squareIn(mInset);
        for (int i = 0; i < 4; i++) mCard[i] = mInset[2 * i];
    }

    /**
     * {@code rect}'s corners into the radii {@link #draw} and {@link #path} use, {@code ownPx} away
     * from the card's corners; returns whether any corner is not {@code ownPx}, so a caller can keep
     * its plain round rect. While the plates scroll past the corners each keeps its own.
     */
    boolean corners(@NonNull RectF rect, float ownPx) {
        return !mPassing && cornersAtRest(rect, ownPx);
    }

    /** {@link #corners} for a piece that is cut to nothing else: the first and the last of a scroll run with the arc too. */
    boolean cornersAtRest(@NonNull RectF rect, float ownPx) {
        if (mWidthPx <= 0f || mHeightPx <= 0f) return false;
        return ConcentricCorner.facingPx(rect.left, rect.top, rect.right, rect.bottom, mWidthPx, mHeightPx,
            mCard[0], mCard[1], mCard[2], mCard[3], ownPx, mDensity, mRadii);
    }

    /** Corner {@code index} (top-left, top-right, bottom-right, bottom-left) as last worked out (tests). */
    float corner(int index) {
        return mRadii[2 * index];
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
