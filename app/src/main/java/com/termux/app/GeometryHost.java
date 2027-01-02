package com.termux.app;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.GeometryScheduler;

/**
 * The scheduler's window side. Static, and weak to the activity and to what it holds paused:
 * the scheduler's callbacks sit on the process-wide main looper (the hold's fail-safe is 500 ms
 * out), and a message still queued there must not keep a destroyed activity — its whole view
 * tree with it — reachable. {@link TermuxActivity#onDestroy} withdraws them as well.
 */
final class GeometryHost implements GeometryScheduler.Host {

    @NonNull private final java.lang.ref.WeakReference<TermuxActivity> mActivity;
    /** Where the scheduler posts: the main looper, frame work ahead of booked traversals. */
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    /** The pane controller whose grid this scheduler paused, so the resume reaches it. */
    @Nullable private java.lang.ref.WeakReference<com.termux.app.terminal.TerminalPaneController>
        mHeldPanes;

    GeometryHost(@NonNull TermuxActivity activity) {
        mActivity = new java.lang.ref.WeakReference<>(activity);
    }

    /** The pass the scheduler booked, waiting for the frame table's GEOMETRY step. */
    @Nullable private Runnable mBookedFrame;

    @Override public void postFrame(@NonNull Runnable frame) {
        // A step of the frame table, before the frame's layout: the pass's writes reach the
        // traversal that frame books instead of booking the next one.
        TermuxActivity activity = mActivity.get();
        if (activity == null) return;
        mBookedFrame = frame;
        activity.mFrames.requestFrame(com.termux.app.window.FrameStep.GEOMETRY);
    }

    /** The GEOMETRY step: runs the booked pass, once. */
    void runBookedFrame() {
        Runnable frame = mBookedFrame;
        mBookedFrame = null;
        if (frame != null) frame.run();
    }

    @Override public void postAfterLayout(@NonNull Runnable afterLayout) {
        // Ordinary: a booked traversal's barrier holds it until that layout has run.
        mHandler.post(afterLayout);
    }

    @Override public void postDelayed(@NonNull Runnable runnable, long delayMs) {
        mHandler.postDelayed(runnable, delayMs);
    }

    @Override public void removeCallbacks(@NonNull Runnable runnable) {
        if (mBookedFrame == runnable) mBookedFrame = null;
        mHandler.removeCallbacks(runnable);
    }

    @Override public void runPass(@NonNull GeometryScheduler.Reason reason) {
        TermuxActivity activity = mActivity.get();
        if (activity != null) activity.runAccessoryGeometryPass(reason);
    }

    @Override public void beginGridHold() {
        TermuxActivity activity = mActivity.get();
        com.termux.app.terminal.TerminalPaneController panes =
            activity == null ? null : activity.mPaneController;
        mHeldPanes = panes == null ? null : new java.lang.ref.WeakReference<>(panes);
        if (panes != null) panes.beginHostSurfaceResize();
    }

    @Override public void finishGridHold() {
        com.termux.app.terminal.TerminalPaneController panes =
            mHeldPanes == null ? null : mHeldPanes.get();
        mHeldPanes = null;
        if (panes != null) panes.finishHostSurfaceResizeKeepingBottom();
    }

    @Override public long layoutInputsKey() {
        TermuxActivity activity = mActivity.get();
        return activity == null ? 0L : activity.geometryInputsKey();
    }

    @Override public boolean isAlive() {
        TermuxActivity activity = mActivity.get();
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}
