package com.termux.app.assistant.face;

/** A one-shot lid or gaze move played from the ready face. Only BLINK exists on the mini. */
public enum FaceGesture {
    BLINK(31), DOUBLE_BLINK(46), GLANCE(63);

    /** Length in 60 Hz ticks, including the LED settling tail. */
    public final int ticks;

    FaceGesture(int ticks) {
        this.ticks = ticks;
    }

    public double durationSeconds() {
        return ticks / (double) FaceTimeline.FPS;
    }
}
