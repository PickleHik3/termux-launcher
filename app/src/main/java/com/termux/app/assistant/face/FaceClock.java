package com.termux.app.assistant.face;

/**
 * Time and scheduling for {@link FaceDirector}. The app uses {@link PipelineFaceClock}; tests drive
 * a fake one. A runnable is either a frame task (at most one, runs on the next display frame) or
 * a delayed task; {@link #cancel} removes either.
 */
public interface FaceClock {
    /** Monotonic milliseconds. */
    long nowMs();

    /** Runs {@code r} once on the next display frame. */
    void postFrame(Runnable r);

    void postDelayed(Runnable r, long delayMs);

    /** Removes {@code r} whether it is a pending frame or a pending delayed task. */
    void cancel(Runnable r);
}
