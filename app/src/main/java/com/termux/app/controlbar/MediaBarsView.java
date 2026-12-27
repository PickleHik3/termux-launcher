package com.termux.app.controlbar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.audiofx.Visualizer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

/**
 * The Media tab's live bars: {@link MediaBars#COUNT} rounded bars across the tab following the
 * output mix (a {@link Visualizer} on session 0, which hears Android players and the Linux sound
 * server's output alike). The capture runs only while {@link #setLive live} and on screen, at most
 * {@link MediaBars#RATE_MILLIHZ} mHz (a third of that in lazy mode); only this view repaints per capture. Without the microphone grant, on a
 * device that refuses the capture, or while paused, the bars rest flat at a low line and nothing
 * repaints.
 */
final class MediaBarsView extends View {

    private static final String LOG_TAG = "MediaBarsView";
    /** The capture size asked for; clamped into what the device offers. */
    private static final int CAPTURE_SIZE = 1024;
    /** The air between bars and the resting line's height, dp. */
    private static final float GAP_DP = 4f;
    private static final float REST_DP = 3f;
    /** The smallest change of a level worth a repaint. */
    private static final float STILL = 0.004f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float[] mTarget = new float[MediaBars.COUNT];
    private final float[] mShown = new float[MediaBars.COUNT];
    private final MediaBars.Range mRange = new MediaBars.Range();
    private final float mDensity;
    @Nullable private Visualizer mVisualizer;
    private boolean mLive;
    private boolean mLazy;

    private final Visualizer.OnDataCaptureListener mCapture = new Visualizer.OnDataCaptureListener() {
        @Override public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {}

        @Override public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
            if (visualizer != mVisualizer || fft == null) return;
            onCapture(fft);
        }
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
        stop();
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
        if (mVisualizer != null) return;
        Context context = getContext();
        // No prompt: without the grant the bars simply rest.
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Visualizer visualizer = null;
        try {
            visualizer = new Visualizer(0);
            int[] range = Visualizer.getCaptureSizeRange();
            int size = Math.max(range[0], Math.min(range[1], CAPTURE_SIZE));
            visualizer.setCaptureSize(size);
            int rate = MediaBars.captureRateMilliHz(mLazy, Visualizer.getMaxCaptureRate());
            if (visualizer.setDataCaptureListener(mCapture, rate, false, true) != Visualizer.SUCCESS
                || visualizer.setEnabled(true) != Visualizer.SUCCESS) {
                visualizer.release();
                return;
            }
            mVisualizer = visualizer;
        } catch (Throwable throwable) {
            // Some devices refuse the output mix: the bars stay flat.
            Logger.logWarn(LOG_TAG, "No capture of the output: " + throwable.getMessage());
            if (visualizer != null) {
                try {
                    visualizer.release();
                } catch (Throwable ignored) {
                }
            }
            mVisualizer = null;
        }
    }

    private void stop() {
        Visualizer visualizer = mVisualizer;
        mVisualizer = null;
        if (visualizer != null) {
            try {
                visualizer.setEnabled(false);
            } catch (Throwable ignored) {
            }
            try {
                visualizer.release();
            } catch (Throwable ignored) {
            }
        }
        mRange.reset();
        boolean raised = false;
        for (int i = 0; i < mShown.length; i++) {
            if (mShown[i] != 0f) raised = true;
            mShown[i] = 0f;
        }
        if (raised) invalidate();
    }

    private void onCapture(@NonNull byte[] fft) {
        MediaBars.levels(fft, fft.length, mTarget);
        mRange.spread(mTarget);
        boolean moved = false;
        for (int i = 0; i < mShown.length; i++) {
            float next = MediaBars.ease(mShown[i], mTarget[i]);
            if (Math.abs(next - mShown[i]) > STILL) moved = true;
            mShown[i] = next < STILL ? 0f : next;
        }
        if (moved) invalidate();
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
