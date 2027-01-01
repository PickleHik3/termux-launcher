package com.termux.app.window;

import android.os.SystemClock;
import android.view.Choreographer;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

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
    /** The step of the beat that small things which move on their own share: 30 a second. */
    public static final long SHARED_MS = 33L;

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

    /**
     * Books the step for the shared beat's first step {@code inMs} after {@code frameMs} or later, and for the next one where
     * that is less than a step away; 0 for the next frame. What is booked so moves in the same frames as all else that is.
     */
    public void bookShared(long frameMs, long inMs) {
        book(frameMs, inMs <= 0L ? 0L : sharedIn(frameMs, inMs));
    }

    /** From {@code frameMs} to that step. A frame that runs a step may come a little before its time. */
    @VisibleForTesting
    static long sharedIn(long frameMs, long inMs) {
        // In thirds of a ms a step is 100: with whole ones the beat would drift against the display's frames.
        long step = inMs <= SHARED_MS ? 3L * (frameMs + SLACK_MS) / 100L + 1L : (3L * (frameMs + inMs) + 99L) / 100L;
        return (step * 100L + 2L) / 3L - frameMs;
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
