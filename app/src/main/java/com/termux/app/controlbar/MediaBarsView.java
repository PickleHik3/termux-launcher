package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The Media tab's live bars: {@link MediaBars#COUNT} rounded bars across the tab following the
 * sound ({@link SoundLevels}). The capture runs only while {@link #setLive live} and on screen, at most
 * {@link MediaBars#RATE_MILLIHZ} mHz (a third of that in lazy mode); only this view repaints per capture. Without the microphone grant, on a
 * device that refuses the capture, or while paused, the bars rest flat at a low line and nothing
 * repaints.
 */
final class MediaBarsView extends View {

    /** The air between bars and the resting line's height, dp. */
    private static final float GAP_DP = 4f;
    private static final float REST_DP = 3f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float[] mShown = new float[MediaBars.COUNT];
    private final float mDensity;
    private boolean mLive;
    private boolean mLazy;
    private final SoundLevels.Listener mSound = levels -> {
        System.arraycopy(levels, 0, mShown, 0, mShown.length);
        invalidate();
    };

    MediaBarsView(@NonNull Context context, int ink) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mPaint.setColor(ink);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether the bars should follow the sound: the Media tab is shown and something plays. */
    void setLive(boolean live) {
        if (mLive == live) return;
        mLive = live;
        sync();
    }

    /** Whether lazy mode cuts the capture rate; a running capture is restarted at the new rate. */
    void setLazy(boolean lazy) {
        if (mLazy == lazy) return;
        mLazy = lazy;
        sync();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sync();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        sync();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        sync();
    }

    /** Captures exactly while live, attached and shown in a visible pane. */
    private void sync() {
        boolean want = MediaBars.captures(mLive, isAttachedToWindow(), getWindowVisibility() == VISIBLE,
            isShown());
        if (want) start();
        else stop();
    }

    private void start() {
        // No prompt: without the grant the bars simply rest.
        SoundLevels.listen(getContext(), mSound, mLazy);
    }

    private void stop() {
        SoundLevels.stop(mSound);
        boolean raised = false;
        for (int i = 0; i < mShown.length; i++) {
            if (mShown[i] != 0f) raised = true;
            mShown[i] = 0f;
        }
        if (raised) invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int count = mShown.length;
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0f || height <= 0f) return;
        float gap = GAP_DP * mDensity;
        float bar = (width - gap * (count - 1)) / count;
        if (bar <= 0f) return;
        float rest = Math.min(height, REST_DP * mDensity);
        float cy = getPaddingTop() + height / 2f;
        float x = getPaddingLeft();
        for (int i = 0; i < count; i++) {
            float h = rest + (height - rest) * mShown[i];
            float radius = Math.min(bar, h) / 2f;
            mRect.set(x, cy - h / 2f, x + bar, cy + h / 2f);
            canvas.drawRoundRect(mRect, radius, radius, mPaint);
            x += bar + gap;
        }
    }
}
