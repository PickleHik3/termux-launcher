package com.termux.app.wayland;

import androidx.annotation.NonNull;

/**
 * Whether the Linux windows ask for the display's faster refresh
 * ({@link com.termux.app.window.TopRefreshMode}): from the second of two frames within
 * {@link #ANIMATION_GAP_MS} until {@link #IDLE_MS} pass with none, so the display runs fast only
 * while one animates. A lone frame (a cursor's blink, a clock's tick) asks nothing. Main thread.
 */
final class LinuxRefreshVote {

    /** How long after the last frame the ask stays: a pause in a scroll keeps the rate. */
    static final long IDLE_MS = 500;

    /** Frames closer than this are an animation; a cursor blinks every 500 ms or so. */
    static final long ANIMATION_GAP_MS = 100;

    interface Sink {
        void wantTopRefresh(boolean on);
    }

    interface Clock {
        long nowMs();
        void postDelayed(@NonNull Runnable r, long delayMs);
        void cancel(@NonNull Runnable r);
    }

    @NonNull private final Sink sink;
    @NonNull private final Clock clock;
    private final Runnable check = this::check;
    private long lastFrameMs;
    private boolean framed;
    private boolean on;

    LinuxRefreshVote(@NonNull Sink sink, @NonNull Clock clock) {
        this.sink = sink;
        this.clock = clock;
    }

    /** A Linux window's frame reached its view. */
    void onFrame() {
        long now = clock.nowMs();
        boolean animating = framed && now - lastFrameMs < ANIMATION_GAP_MS;
        lastFrameMs = now;
        framed = true;
        if (on || !animating) return;
        on = true;
        sink.wantTopRefresh(true);
        clock.postDelayed(check, IDLE_MS);
    }

    /** No Linux window is left to animate (the controller ends): the ask goes now. */
    void stop() {
        clock.cancel(check);
        if (!on) return;
        on = false;
        sink.wantTopRefresh(false);
    }

    private void check() {
        long idle = clock.nowMs() - lastFrameMs;
        if (idle < IDLE_MS) {
            clock.postDelayed(check, IDLE_MS - idle);
            return;
        }
        on = false;
        sink.wantTopRefresh(false);
    }
}
