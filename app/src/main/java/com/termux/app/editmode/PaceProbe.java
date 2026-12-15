package com.termux.app.editmode;

import android.os.Handler;
import android.os.Looper;
import android.view.FrameMetrics;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Measures what an apply costs, from the window's frames: {@link #armed} once an apply has written,
 * then the worst total duration (vsync to buffer swap, from {@link FrameMetrics}) of the next
 * {@link #FRAMES} frames that carry it is reported as one sample. That is the main thread's input,
 * layout and draw plus the RenderThread's sync and swap, so a glass re-blur that lands inside the
 * frame counts.
 *
 * <p>A frame carries the apply when its main-thread part (input, animation, layout, draw) ended at
 * or after the arm: a frame still on the RenderThread whose main-thread work finished before the
 * apply is the thumb's or the last tick's, not the apply's. A live tick's own frame passes, because
 * the tick runs inside that frame's input stage. A frame that began more than {@link #ARM_LIMIT_MS}
 * after the arm is not the apply's either: an apply that drew nothing is dropped, not credited with
 * the next frames that come. When at least one frame carried the apply but the second never came
 * (a settled apply on a still screen draws once, and the next frame waits for the finger), the
 * worst frame seen is the sample, at the limit, at the lift, or when the next apply arms; no frame
 * at all gives no sample.
 *
 * <p>It does not see work off the frame: a bake on a worker that lands frames later, the terminal
 * process reacting to a resize, a GPU that finishes after the swap (before API 29 the metrics end
 * there), an apply that invalidates nothing (no frame, no sample), and, for an apply that runs
 * outside a frame (a pause's, a lift's) on an idle screen, the work before its first invalidate,
 * which sits in no frame's duration: such a sample under-reads, which can only return a settled
 * setting to live early, where it falls again within a drag or two. A 60 Hz panel's frames are
 * at least 16 ms, so the fast bar sits above that.
 *
 * <p>The listener is on the window from {@link #attach} until {@link #detach}, or, after
 * {@link #release} (the lift), until the last apply has been read or {@link #ARM_LIMIT_MS} has
 * passed, whichever is first: the lift's own apply is the one a drag with no pause has to give.
 * It delivers on the main thread and allocates nothing per frame. Main thread only.
 */
final class PaceProbe {

    interface Sink {
        void sample(long ms);
    }

    /** Frames an apply is read over: the one it landed in and the next, which carries the RenderThread's share. */
    static final int FRAMES = 2;
    /**
     * How long after its arm an apply may still be read, and how long a lifted drag's listener may
     * stay: twice {@link SliderPace#STALL_MS}, the frame that carries an apply starting at most a
     * stalled frame after it.
     */
    static final long ARM_LIMIT_MS = 2 * SliderPace.STALL_MS;

    private static final long MS = 1_000_000L;

    private final Sink mSink;
    @Nullable private Handler mMain;
    @Nullable private Window mWindow;
    private boolean mListening;
    private boolean mReleased;
    private long mArmedAtNs;
    private int mLeft;
    private long mWorstNs;

    private final Runnable mDetach = this::detach;
    private final Runnable mExpire = () -> {
        reportPartial();
        detach();
    };

    private final Window.OnFrameMetricsAvailableListener mListener =
        (window, metrics, dropped) -> {
            long start = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP);
            long mainEnd = start
                + metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)
                + metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION)
                + metrics.getMetric(FrameMetrics.ANIMATION_DURATION)
                + metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)
                + metrics.getMetric(FrameMetrics.DRAW_DURATION);
            frame(start, mainEnd, metrics.getMetric(FrameMetrics.TOTAL_DURATION));
        };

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
        mListening = true;
    }

    /** Whether the listener is on a window; for tests. */
    @androidx.annotation.VisibleForTesting
    boolean isListening() {
        return mListening;
    }

    /** Stops listening at once and forgets an apply still being read. */
    void detach() {
        Window window = mWindow;
        boolean listening = mListening;
        mWindow = null;
        mListening = false;
        mReleased = false;
        mLeft = 0;
        mArmedAtNs = 0;
        if (mMain != null) {
            mMain.removeCallbacks(mDetach);
            mMain.removeCallbacks(mExpire);
        }
        if (window == null || !listening) return;
        try {
            window.removeOnFrameMetricsAvailableListener(mListener);
        } catch (IllegalArgumentException e) {
            // The window never kept the listener (no hardware renderer): nothing to remove.
        }
    }

    /**
     * The drag is over: with no apply being read, stops listening now; otherwise keeps listening
     * until that apply has been read or {@link #ARM_LIMIT_MS} after its arm, then stops.
     */
    void release(long nowNs) {
        if (!mListening) return;
        if (mLeft == 0) {
            detach();
            return;
        }
        if (nowNs - mArmedAtNs >= ARM_LIMIT_MS * MS) {
            reportPartial();
            detach();
            return;
        }
        mReleased = true;
        if (mMain != null) {
            mMain.removeCallbacks(mDetach);
            mMain.removeCallbacks(mExpire);
            mMain.postDelayed(mExpire, Math.max(0, ARM_LIMIT_MS - (nowNs - mArmedAtNs) / MS));
        }
    }

    /** An apply wrote at {@code nowNs} ({@code System.nanoTime}); one already being read is not restarted. */
    void armed(long nowNs) {
        if (mReleased) return;
        if (mLeft > 0) {
            if (nowNs - mArmedAtNs < ARM_LIMIT_MS * MS) return;
            reportPartial();
        }
        mArmedAtNs = nowNs;
        mLeft = FRAMES;
        mWorstNs = 0;
    }

    /**
     * A frame began at {@code startNs}, its main-thread part ended at {@code mainEndNs}, and it
     * took {@code totalNs} in all.
     */
    void frame(long startNs, long mainEndNs, long totalNs) {
        if (mLeft == 0) return;
        if (startNs - mArmedAtNs > ARM_LIMIT_MS * MS) {
            reportPartial();
            finishRelease();
            return;
        }
        if (mainEndNs < mArmedAtNs) return;
        if (totalNs > mWorstNs) mWorstNs = totalNs;
        if (--mLeft == 0) {
            mSink.sample(mWorstNs / MS);
            finishRelease();
        }
    }

    /** The read ends with what it has: one counted frame is a sample, none is not. */
    private void reportPartial() {
        boolean counted = mLeft > 0 && mLeft < FRAMES;
        mLeft = 0;
        if (counted) mSink.sample(mWorstNs / MS);
    }

    /** A lifted drag's last read is done: the listener goes (off this callback). */
    private void finishRelease() {
        if (mReleased && mMain != null) mMain.post(mDetach);
    }
}
