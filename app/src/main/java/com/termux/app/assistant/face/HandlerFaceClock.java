package com.termux.app.assistant.face;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;

/** {@link FaceClock} on the main looper: uptime for time, Choreographer for frames. Build it on the UI thread. */
public final class HandlerFaceClock implements FaceClock {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Choreographer choreographer = Choreographer.getInstance();
    private Runnable frameTask;
    private final Choreographer.FrameCallback callback = frameTimeNanos -> {
        Runnable r = frameTask;
        frameTask = null;
        if (r != null) r.run();
    };

    @Override
    public long nowMs() {
        return SystemClock.uptimeMillis();
    }

    @Override
    public void postFrame(Runnable r) {
        if (frameTask != null && frameTask != r) choreographer.removeFrameCallback(callback);
        frameTask = r;
        choreographer.postFrameCallback(callback);
    }

    @Override
    public void postDelayed(Runnable r, long delayMs) {
        handler.postDelayed(r, delayMs);
    }

    @Override
    public void cancel(Runnable r) {
        if (r == frameTask) {
            frameTask = null;
            choreographer.removeFrameCallback(callback);
        }
        handler.removeCallbacks(r);
    }
}
