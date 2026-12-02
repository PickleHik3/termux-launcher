package com.termux.app.launcher.drawer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;

/**
 * The round clear button in Terl's drawer capsule: a faint wash circle with a cross, standing
 * where the section switch stands while a query shows. A view of its own so it has its
 * own spoken label ("Clear search") and its own click; it draws in the capsule's ink.
 */
public final class AppDrawerCapsuleClearView extends View {

    /** The ink the cross and the wash are drawn in: the capsule's, read at draw time. */
    public interface InkSource {
        int ink();
    }

    /** The wash under the cross, as the switch's body: the ink at about 8%. */
    private static final int WASH_ALPHA = 20;
    /** The cross: 18dp of a 24dp box, 2dp strokes, as the board's glyph. */
    private static final float CROSS_DP = 6f;
    private static final float STROKE_DP = 2f;

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF mRect = new android.graphics.RectF();
    private float mSheetCornerPx = -1f;
    private final float mDensity;
    @Nullable private InkSource mInkSource;

    public AppDrawerCapsuleClearView(@NonNull Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        // Never focusable: focus away from the terminal is focus away from the keyboard's target.
        setFocusable(false);
        setFocusableInTouchMode(false);
        setClickable(true);
        setWillNotDraw(false);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeCap(Paint.Cap.ROUND);
        mStroke.setStrokeWidth(STROKE_DP * mDensity);
        setContentDescription(context.getString(R.string.app_drawer_search_clear));
    }

    /** The sheet's corner the clear button is concentric with, through the capsule; negative: round. */
    public void setSheetCornerPx(float sheetCornerPx) {
        float next = sheetCornerPx < 0f ? -1f : sheetCornerPx;
        if (mSheetCornerPx == next) return;
        mSheetCornerPx = next;
        invalidate();
    }

    public void setInkSource(@Nullable InkSource source) {
        mInkSource = source;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        int ink = mInkSource != null ? mInkSource.ink() : Color.WHITE;
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float r = Math.min(w, h) * 0.5f;
        mFill.setColor(ColorUtils.setAlphaComponent(ink,
            Math.round(Color.alpha(ink) * WASH_ALPHA / 255f)));
        float corner = mSheetCornerPx < 0f ? r
            : Math.min(r, AppDrawerCapsuleLayout.controlRadiusPx(mSheetCornerPx, h, mDensity));
        mRect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f);
        canvas.drawRoundRect(mRect, corner, corner, mFill);
        float arm = CROSS_DP * mDensity;
        mStroke.setColor(ink);
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, mStroke);
        canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, mStroke);
    }

    @Override
    public void setFocusable(int focusable) {
        super.setFocusable(NOT_FOCUSABLE);
    }
}
