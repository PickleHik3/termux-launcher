package com.termux.app.window;

import android.os.SystemClock;
import android.view.Choreographer;

import androidx.annotation.NonNull;

/**
 * A beat slower than the display's for one small thing that moves on its own: each step is booked for a
 * time after a frame and runs on the display's frame that falls there, so the steps are evenly apart and
 * the frames between them cost nothing. One step at a time; main thread.
 */
public final class FrameBeat {

    /** What a beat runs, with its frame's time on the uptime clock. */
    public interface Step {
        void on(long frameMs);
    }

    /** Less than a frame at 120 Hz, so a delay never runs past the frame it is meant for. */
    private static final long SLACK_MS = 4L;

    @NonNull private final Step mStep;
    @NonNull private final Choreographer.FrameCallback mFrame = this::run;
    private boolean mBooked;

    public FrameBeat(@NonNull Step step) {
        mStep = step;
    }

    /** Books the step for the frame {@code inMs} after {@code frameMs}, in place of the one booked; 0 for the next frame. */
    public void book(long frameMs, long inMs) {
        cancel();
        mBooked = true;
        long due = inMs <= 0L ? 0L : Math.max(0L, frameMs + inMs - SLACK_MS - SystemClock.uptimeMillis());
        Choreographer.getInstance().postFrameCallbackDelayed(mFrame, due);
    }

    public void cancel() {
        if (mBooked) Choreographer.getInstance().removeFrameCallback(mFrame);
        mBooked = false;
    }

    public boolean isBooked() {
        return mBooked;
    }

    private void run(long frameTimeNanos) {
        mBooked = false;
        mStep.on(frameTimeNanos / 1_000_000L);
    }
}
