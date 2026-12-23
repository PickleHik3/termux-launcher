package com.termux.app.overview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tiling.Windows;

/**
 * A window's panes in Overview, laid out as its split stands ({@link WindowShapeGeometry}): the
 * pane in front filled with the accent, the others as faint outlines. A window of more than
 * {@link WindowShapeGeometry#MAX_PANES} panes shows its pane count instead. Nothing is allocated
 * while drawing.
 */
final class WindowShapeView extends View {

    private static final float GAP_DP = 3f;
    private static final float CORNER_DP = 3f;
    private static final float STROKE_DP = 1f;
    private static final float CUP_DP = 14f;
    private static final int FAINT_ALPHA = 0x66;
    private static final int TINT_ALPHA = 0x1F;

    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mRect = new RectF();
    @NonNull private float[] mRects = new float[0];
    private final float mDensity;
    private final int mInk;
    private final int mAccent;
    private final int mOnAccent;
    @Nullable private Windows.Shape mShape;
    /** The pane count a window past three panes shows, made when the shape is set. */
    @NonNull private String mCount = "";
    private long mLit = Windows.NONE;
    private long mAwake = Windows.NONE;
    /** The wake lock's sign; null until a pane here holds it. */
    @Nullable private Drawable mCup;
    private boolean mFitted;

    WindowShapeView(@NonNull Context context, int ink, int accent) {
        super(context);
        mInk = ink;
        mAccent = accent;
        mOnAccent = androidx.core.graphics.ColorUtils.calculateLuminance(accent) > 0.4 ? 0xFF000000 : 0xFFFFFFFF;
        mDensity = context.getResources().getDisplayMetrics().density;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(STROKE_DP * mDensity);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setFakeBoldText(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Shows {@code shape} with pane {@code lit} in front. */
    void setShape(@NonNull Windows.Shape shape, long lit) {
        mShape = shape;
        mLit = lit;
        mCount = Integer.toString(shape.ids.length);
        if (mRects.length < shape.ids.length * 4) mRects = new float[shape.ids.length * 4];
        mFitted = false;
        invalidate();
    }

    /** Marks pane {@code pane} as holding the wake lock; false when this view does not draw that pane. */
    boolean setAwake(long pane) {
        Windows.Shape shape = mShape;
        boolean drawn = false;
        if (shape != null && WindowShapeGeometry.drawn(shape)) for (long id : shape.ids) drawn |= id == pane;
        long marked = drawn ? pane : Windows.NONE;
        if (marked != mAwake) {
            mAwake = marked;
            if (drawn && mCup == null) {
                mCup = androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.ic_ms_local_cafe).mutate();
            }
            invalidate();
        }
        return drawn;
    }

    /** The pane at ({@code x}, {@code y}) in this view; {@link com.termux.app.tiling.TilingStack#NO_PANE} for none. */
    long paneAt(float x, float y) {
        Windows.Shape shape = mShape;
        return shape == null ? com.termux.app.tiling.TilingStack.NO_PANE
            : WindowShapeGeometry.paneAt(shape, getWidth(), getHeight(), x, y);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mFitted = false;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Windows.Shape shape = mShape;
        if (shape == null || getWidth() <= 0 || getHeight() <= 0) return;
        float corner = CORNER_DP * mDensity;
        if (!WindowShapeGeometry.drawn(shape)) {
            // Too many panes to draw small: the window's outline and its count.
            float inset = mStroke.getStrokeWidth();
            mRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            mStroke.setColor(withAlpha(mInk, FAINT_ALPHA));
            canvas.drawRoundRect(mRect, corner, corner, mStroke);
            mText.setColor(mInk);
            mText.setTextSize(Math.min(getHeight() * 0.42f, 22f * mDensity));
            float baseline = getHeight() / 2f - (mText.descent() + mText.ascent()) / 2f;
            canvas.drawText(mCount, getWidth() / 2f, baseline, mText);
            return;
        }
        if (!mFitted) {
            WindowShapeGeometry.fit(shape, getWidth(), getHeight(), GAP_DP * mDensity, mRects);
            mFitted = true;
        }
        for (int i = 0; i < shape.ids.length; i++) {
            mRect.set(mRects[i * 4], mRects[i * 4 + 1], mRects[i * 4 + 2], mRects[i * 4 + 3]);
            boolean lit = shape.ids[i] == mLit;
            mFill.setColor(lit ? mAccent : withAlpha(mInk, TINT_ALPHA));
            canvas.drawRoundRect(mRect, corner, corner, mFill);
            if (!lit) {
                mStroke.setColor(withAlpha(mInk, FAINT_ALPHA));
                canvas.drawRoundRect(mRect, corner, corner, mStroke);
            }
            if (mCup != null && shape.ids[i] == mAwake) {
                float half = Math.min(CUP_DP * mDensity, Math.min(mRect.width(), mRect.height())) / 2f;
                mCup.setBounds(Math.round(mRect.centerX() - half), Math.round(mRect.centerY() - half),
                    Math.round(mRect.centerX() + half), Math.round(mRect.centerY() + half));
                mCup.setTint(lit ? mOnAccent : mInk);
                mCup.draw(canvas);
            }
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
