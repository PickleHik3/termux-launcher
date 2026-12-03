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
 * Two frame slots, filled in post order: the bar's {@link FaceDirector} and the page's {@link
 * BotDirector} share the one step, which runs every pending slot. Build it on the UI thread with
 * the activity's pipeline.
 */
public final class PipelineFaceClock implements FaceClock {
    private final FramePipeline pipeline;
    private final Handler handler = new Handler(Looper.getMainLooper());
    static final int SLOTS = 2;
    private final Runnable[] targets = new Runnable[SLOTS];
    private final Runnable step = () -> {
        // Take both before running either: a task that posts again fills a free slot for the
        // next frame and is not run twice in this one.
        Runnable first = targets[0];
        Runnable second = targets[1];
        targets[0] = null;
        targets[1] = null;
        if (first != null) first.run();
        if (second != null) second.run();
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
        boolean held = false;
        for (int i = 0; i < SLOTS; i++) held |= targets[i] == r;
        if (!held) {
            for (int i = 0; i < SLOTS; i++) {
                if (targets[i] == null) {
                    targets[i] = r;
                    held = true;
                    break;
                }
            }
        }
        // A third client has no slot (a bug in the caller): it is dropped, not queued.
        if (held) pipeline.requestFrame(FrameStep.ASSISTANT_FACE);
    }

    @Override
    public void postDelayed(Runnable r, long delayMs) {
        handler.postDelayed(r, delayMs);
    }

    @Override
    public void cancel(Runnable r) {
        for (int i = 0; i < SLOTS; i++) {
            if (targets[i] == r) targets[i] = null;
        }
        handler.removeCallbacks(r);
    }
}
