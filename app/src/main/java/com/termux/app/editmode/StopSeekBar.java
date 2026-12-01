package com.termux.app.editmode;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.SeekBar;

import androidx.annotation.NonNull;

/**
 * A slider whose track carries a tick at each stop (#498: Blur's eight). The ticks stand under the
 * track's fill and the thumb, 2 by 6 dp, where each stop sits along the track (mirrored right to
 * left). Drawing allocates nothing.
 */
final class StopSeekBar extends SeekBar {

    private static final float TICK_WIDTH_DP = 2f;
    private static final float TICK_HEIGHT_DP = 6f;

    @NonNull private final float[] mTicks;
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mTick = new RectF();
    private final float mHalfWidth;
    private final float mHalfHeight;

    /** @param ticks each tick's place along the track, 0 to 1 */
    StopSeekBar(@NonNull Context context, @NonNull float[] ticks, int colour, float density) {
        super(context);
        mTicks = ticks.clone();
        mPaint.setColor(colour);
        mHalfWidth = TICK_WIDTH_DP * density / 2f;
        mHalfHeight = TICK_HEIGHT_DP * density / 2f;
    }

    @Override
    protected synchronized void onDraw(@NonNull Canvas canvas) {
        float left = getPaddingLeft();
        float right = getWidth() - getPaddingRight();
        float centre = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (float at : mTicks) {
            float x = left + (rtl ? 1f - at : at) * (right - left);
            mTick.set(x - mHalfWidth, centre - mHalfHeight, x + mHalfWidth, centre + mHalfHeight);
            canvas.drawRoundRect(mTick, mHalfWidth, mHalfWidth, mPaint);
        }
        // The track, its fill and the thumb over the ticks.
        super.onDraw(canvas);
    }
}
