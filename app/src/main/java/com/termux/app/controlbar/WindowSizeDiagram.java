package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * A window size tile's picture: an outlined screen with the share the window takes filled from
 * its start. Drawn from preallocated paints; the values are set once per card.
 */
final class WindowSizeDiagram extends View {

    static final float WIDTH_DP = 48f;
    static final float HEIGHT_DP = 32f;
    private static final float STROKE_DP = 1.5f;
    private static final float INSET_DP = 3f;
    private static final float OUTER_RADIUS_DP = 8f;
    private static final float FILL_RADIUS_DP = 4f;
    private static final int OUTLINE_ALPHA = 0x80;

    private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBox = new RectF();
    private final float mDensity;
    private final float mShare;

    WindowSizeDiagram(@NonNull Context context, float share, int ink, int accent) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mShare = share;
        mOutline.setStyle(Paint.Style.STROKE);
        mOutline.setStrokeWidth(STROKE_DP * mDensity);
        mOutline.setColor(ColorUtils.setAlphaComponent(ink, OUTLINE_ALPHA));
        mFill.setColor(accent);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The fill's right edge across a box {@code width} wide, inside {@code inset} on both sides. */
    static float fillRight(float width, float inset, float share) {
        return inset + (width - 2f * inset) * Math.max(0f, Math.min(1f, share));
    }

    /** The share of the box the diagram fills. */
    float share() {
        return mShare;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Math.round(WIDTH_DP * mDensity), Math.round(HEIGHT_DP * mDensity));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float half = STROKE_DP * mDensity / 2f;
        mBox.set(half, half, getWidth() - half, getHeight() - half);
        canvas.drawRoundRect(mBox, OUTER_RADIUS_DP * mDensity, OUTER_RADIUS_DP * mDensity, mOutline);
        float inset = INSET_DP * mDensity;
        mBox.set(inset, inset, fillRight(getWidth(), inset, mShare), getHeight() - inset);
        canvas.drawRoundRect(mBox, FILL_RADIUS_DP * mDensity, FILL_RADIUS_DP * mDensity, mFill);
    }
}
