package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The status popover's line (#494): three dashed guides and the reading's samples joined, in the
 * accent. {@link Sparkline} works out the points; this draws them. Made once with the popover;
 * {@link #setLine} copies the samples into its own arrays, so a draw allocates nothing.
 */
final class SparklineView extends View {

    /** The line's stroke and the guides' dash, dp. */
    private static final float STROKE_DP = 2f;
    private static final float DASH_ON_DP = 3f;
    private static final float DASH_OFF_DP = 4f;
    /** The guides' ink alpha, of 255 (the board's 0.16). */
    private static final int GUIDE_ALPHA = 41;

    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mGuide = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mPath = new Path();
    @NonNull private final float[] mValues = new float[Math.max(ReadingHistory.CAPACITY,
        StatusPopoverPage.FORECAST_HOURS + 1)];
    @NonNull private final float[] mPoints = new float[2 * mValues.length];
    private int mCount;
    private float mLow;
    private float mHigh = 100f;

    SparklineView(@NonNull Context context, int ink, int accent) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeWidth(STROKE_DP * density);
        mLine.setStrokeJoin(Paint.Join.ROUND);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        mLine.setColor(accent);
        mGuide.setStyle(Paint.Style.STROKE);
        mGuide.setStrokeWidth(Math.max(1f, density));
        mGuide.setColor(ColorUtils.setAlphaComponent(ink, GUIDE_ALPHA));
        mGuide.setPathEffect(new DashPathEffect(new float[] {DASH_ON_DP * density, DASH_OFF_DP * density}, 0f));
    }

    /** The samples to draw, oldest first, between {@code low} (the bottom) and {@code high} (the top). */
    void setLine(@NonNull float[] values, int count, float low, float high) {
        mCount = Math.min(count, mValues.length);
        System.arraycopy(values, 0, mValues, 0, mCount);
        mLow = low;
        mHigh = high;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float stroke = mLine.getStrokeWidth();
        for (int i = 1; i <= 3; i++) {
            float y = h * i / 4f;
            canvas.drawLine(0f, y, w, y, mGuide);
        }
        if (mCount <= 0) return;
        // The line keeps half its stroke clear of every edge, so its round ends are never cut.
        int n = Sparkline.points(mValues, mCount, mLow, mHigh, w - stroke, h - stroke, mPoints);
        mPath.rewind();
        for (int i = 0; i < n; i++) {
            float x = mPoints[2 * i] + stroke / 2f;
            float y = mPoints[2 * i + 1] + stroke / 2f;
            if (i == 0) mPath.moveTo(x, y);
            else mPath.lineTo(x, y);
        }
        canvas.drawPath(mPath, mLine);
    }
}
