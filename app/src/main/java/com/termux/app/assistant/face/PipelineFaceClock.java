package com.termux.app.assistant.face;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;

/**
 * {@link FaceClock} on the window's frame pipeline: frames run as its {@link
 * FrameStep#ASSISTANT_FACE} step (no frame hook of its own), delayed tasks on the main looper.
 * Build it on the UI thread with the activity's pipeline.
 */
public final class PipelineFaceClock implements FaceClock {
    private final FramePipeline pipeline;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable target;
    private final Runnable step = () -> {
        Runnable r = target;
        target = null;
        if (r != null) r.run();
    };

    public PipelineFaceClock(@NonNull FramePipeline pipeline) {
        this.pipeline = pipeline;
        pipeline.bind(FrameStep.ASSISTANT_FACE, step);
    }

    @Override
    public long nowMs() {
        return SystemClock.uptimeMillis();
    }

    @Override
    public void postFrame(Runnable r) {
        target = r;
        pipeline.requestFrame(FrameStep.ASSISTANT_FACE);
    }

    @Override
    public void postDelayed(Runnable r, long delayMs) {
        handler.postDelayed(r, delayMs);
    }

    @Override
    public void cancel(Runnable r) {
        if (r == target) target = null;
        handler.removeCallbacks(r);
    }
}
