package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The status popover's usage line (#494): three dashed guides, the reading's samples joined in the
 * accent over a soft fill that fades to nothing at the floor, and a dot on the newest; with scale
 * labels, 100%, 50% and 0% stand at the guides' ends. {@link Sparkline} works out the points; this
 * draws them. Made once with the popover; {@link #setLine} copies the samples into its own arrays,
 * and the fill's gradient is made again only when the height changes, so a draw allocates nothing.
 */
final class SparklineView extends View {

    /** The line's stroke, the guides' dash and the newest sample's dot, dp. */
    private static final float STROKE_DP = 1.75f;
    private static final float DASH_ON_DP = 3f;
    private static final float DASH_OFF_DP = 4f;
    private static final float DOT_DP = 2.75f;
    /** The scale labels' size, sp, and their air from the guides, dp. */
    private static final float SCALE_SP = 8f;
    private static final float SCALE_GAP_DP = 6f;
    /** The guides' ink alpha, of 255 (the board's 0.16). */
    private static final int GUIDE_ALPHA = 41;
    /** The fill's alpha at the line, of 255 (the board's 0.27); it fades to none at the floor. */
    private static final int FILL_ALPHA = 69;
    private static final String[] SCALE = {"100%", "50%", "0%"};

    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mGuide = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mScale = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mPath = new Path();
    @NonNull private final Path mArea = new Path();
    @NonNull private final float[] mValues = new float[ReadingHistory.CAPACITY];
    @NonNull private final float[] mPoints = new float[2 * mValues.length];
    private final int mAccent;
    private final float mDensity;
    private int mCount;
    private boolean mScaleShown;
    private float mScaleWidth;
    private int mFillHeight = -1;

    SparklineView(@NonNull Context context, int ink, int dim, int accent) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mAccent = accent;
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeWidth(STROKE_DP * mDensity);
        mLine.setStrokeJoin(Paint.Join.ROUND);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        mLine.setColor(accent);
        mGuide.setStyle(Paint.Style.STROKE);
        mGuide.setStrokeWidth(Math.max(1f, mDensity));
        mGuide.setColor(ColorUtils.setAlphaComponent(ink, GUIDE_ALPHA));
        mGuide.setPathEffect(new DashPathEffect(new float[] {DASH_ON_DP * mDensity, DASH_OFF_DP * mDensity}, 0f));
        mFill.setStyle(Paint.Style.FILL);
        mDot.setStyle(Paint.Style.FILL);
        mDot.setColor(accent);
        mScale.setColor(dim);
        mScale.setTextAlign(Paint.Align.RIGHT);
        mScale.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SCALE_SP,
            context.getResources().getDisplayMetrics()));
    }

    /** Whether 100%, 50% and 0% stand at the guides' right ends. */
    void setScaleShown(boolean shown) {
        if (mScaleShown == shown) return;
        mScaleShown = shown;
        float widest = 0f;
        if (shown) for (String label : SCALE) widest = Math.max(widest, mScale.measureText(label));
        mScaleWidth = shown ? widest + SCALE_GAP_DP * mDensity : 0f;
        invalidate();
    }

    /** The samples to draw, oldest first, as percents. */
    void setLine(@NonNull float[] values, int count) {
        int n = Math.min(count, mValues.length);
        boolean same = n == mCount;
        for (int i = 0; same && i < n; i++) same = mValues[i] == values[i];
        if (same) return;
        mCount = n;
        System.arraycopy(values, 0, mValues, 0, n);
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float h = getHeight();
        float w = getWidth() - mScaleWidth;
        float stroke = mLine.getStrokeWidth();
        float dot = DOT_DP * mDensity;
        // The guides stand at the line's top, middle and floor, inset by the dot so nothing is cut.
        float top = dot;
        float floor = h - dot;
        for (int i = 0; i < 3; i++) {
            float y = top + (floor - top) * i / 2f;
            canvas.drawLine(0f, y, w, y, mGuide);
            if (mScaleShown) {
                canvas.drawText(SCALE[i], getWidth(), y - (mScale.ascent() + mScale.descent()) / 2f, mScale);
            }
        }
        if (mCount <= 0) return;
        int n = Sparkline.points(mValues, mCount, 0f, 100f, w - dot - stroke / 2f, floor - top, mPoints);
        mPath.rewind();
        mArea.rewind();
        float x = 0f;
        float y = 0f;
        for (int i = 0; i < n; i++) {
            x = mPoints[2 * i] + stroke / 2f;
            y = mPoints[2 * i + 1] + top;
            if (i == 0) {
                mPath.moveTo(x, y);
                mArea.moveTo(x, floor);
                mArea.lineTo(x, y);
            } else {
                mPath.lineTo(x, y);
                mArea.lineTo(x, y);
            }
        }
        mArea.lineTo(x, floor);
        mArea.close();
        if (mFillHeight != getHeight()) {
            mFillHeight = getHeight();
            mFill.setShader(new LinearGradient(0f, top, 0f, floor,
                ColorUtils.setAlphaComponent(mAccent, FILL_ALPHA), ColorUtils.setAlphaComponent(mAccent, 0),
                Shader.TileMode.CLAMP));
        }
        canvas.drawPath(mArea, mFill);
        canvas.drawPath(mPath, mLine);
        canvas.drawCircle(x, y, dot, mDot);
    }
}
