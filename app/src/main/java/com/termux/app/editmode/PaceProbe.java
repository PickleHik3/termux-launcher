package com.termux.app.editmode;

import android.os.Handler;
import android.os.Looper;
import android.view.FrameMetrics;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Measures what an apply costs, from the window's frames: {@link #armed} at the moment an apply is
 * issued, then the worst total duration (vsync to buffer swap, from {@link FrameMetrics}) of the
 * next {@link #FRAMES} frames to finish at or after it is reported as one sample. That is the main
 * thread's input, layout and draw plus the RenderThread's sync and swap, so a glass re-blur that
 * lands inside the frame counts.
 *
 * <p>It does not see work off the frame: a bake on a worker that lands frames later, the terminal
 * process reacting to a resize, a GPU that finishes after the swap (before API 29 the metrics end
 * there), and an apply that invalidates nothing (no frame, no sample). A 60 Hz panel's frames are
 * at least 16 ms, so the fast bar sits above that.
 *
 * <p>The listener is on the window only between {@link #attach} and {@link #detach} (one drag),
 * delivers on the main thread, and allocates nothing per frame. Main thread only.
 */
final class PaceProbe {

    interface Sink {
        void sample(long ms);
    }

    /** Frames an apply is read over: the one it landed in and the next, which carries the RenderThread's share. */
    static final int FRAMES = 2;

    private final Sink mSink;
    @Nullable private Handler mMain;
    @Nullable private Window mWindow;
    private long mArmedAtNs;
    private int mLeft;
    private long mWorstNs;

    private final Window.OnFrameMetricsAvailableListener mListener =
        (window, metrics, dropped) -> frame(
            metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
                + metrics.getMetric(FrameMetrics.TOTAL_DURATION),
            metrics.getMetric(FrameMetrics.TOTAL_DURATION));

    PaceProbe(@NonNull Sink sink) {
        mSink = sink;
    }

    /** Starts listening on {@code window}; a null window measures nothing. */
    void attach(@Nullable Window window) {
        detach();
        if (window == null) return;
        if (mMain == null) mMain = new Handler(Looper.getMainLooper());
        mWindow = window;
        window.addOnFrameMetricsAvailableListener(mListener, mMain);
    }

    void detach() {
        Window window = mWindow;
        mWindow = null;
        mLeft = 0;
        mArmedAtNs = 0;
        if (window != null) window.removeOnFrameMetricsAvailableListener(mListener);
    }

    /** An apply is issued at {@code nowNs} ({@code System.nanoTime}); one already being read is not restarted. */
    void armed(long nowNs) {
        if (mLeft > 0) return;
        mArmedAtNs = nowNs;
        mLeft = FRAMES;
        mWorstNs = 0;
    }

    /** A frame that ended at {@code endNs} took {@code totalNs}. */
    void frame(long endNs, long totalNs) {
        if (mLeft == 0 || endNs < mArmedAtNs) return;
        if (totalNs > mWorstNs) mWorstNs = totalNs;
        if (--mLeft == 0) mSink.sample(mWorstNs / 1_000_000L);
    }
}
