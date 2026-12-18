package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.wallpaper.WallpaperMutationLock;

import java.io.File;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Re-fits a stored home view record the way {@link HomeViewPolicy} says and writes it beside the
 * picture, once per picture, on a worker. The activity asks on every read of the wallpaper's
 * facts; a framing that needs nothing costs a comparison.
 *
 * <p>The kind is asked again under {@link WallpaperMutationLock} before the write: a set that
 * is still running (a Layered photo records its id after its picture lands) has finished then,
 * so a picture read mid-set is not re-fitted as the kind it is no longer.</p>
 */
public final class WallCanvasRefit {

    /** The kind of the wallpaper in use, asked when the request is made and again before the write. */
    public interface KindNow {
        @NonNull HomeViewPolicy.Kind kind();
    }

    /**
     * The picture a re-fit was tried for ({@code stamp:size}), so a failed write is not retried. A
     * re-fit held back because the kind changed is not a try: the worker lets the picture go.
     */
    private final AtomicReference<String> mTried = new AtomicReference<>();
    @Nullable private Executor mExecutor;

    public WallCanvasRefit() {
    }

    /** Writes on {@code executor} in place of its own worker. */
    @VisibleForTesting
    public WallCanvasRefit(@NonNull Executor executor) {
        mExecutor = executor;
    }

    /**
     * The record in use for {@code picture}: {@code record} itself. When the policy re-fits it and
     * the picture was not tried yet, the re-fitted record is written on the worker and
     * {@code onWritten} runs there once it landed (the caller reads the facts again from disk, on
     * its own thread). A failed write leaves the previous record and crop in place, and so does a
     * kind that no longer re-fits by the time the write would run.
     */
    @Nullable
    public WallCanvasRecord request(@NonNull File picture, int width, int height,
                                    @Nullable WallCanvasRecord record,
                                    @NonNull KindNow kind, boolean workspacesBelow,
                                    int screenShortPx, int screenLongPx, @NonNull float[] scratch,
                                    @NonNull Runnable onWritten) {
        WallCanvasRecord next = HomeViewPolicy.shown(kind.kind(), workspacesBelow, record, width,
            height, screenShortPx, screenLongPx, scratch);
        if (next == record) return record;
        String key = picture.lastModified() + ":" + picture.length();
        if (key.equals(mTried.get())) return record;
        mTried.set(key);
        if (mExecutor == null) {
            mExecutor = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "wall-canvas-refit");
                thread.setDaemon(true);
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            });
        }
        final int scratchSize = scratch.length;
        mExecutor.execute(() -> {
            Boolean wrote = writeIfStillRefits(picture, width, height, record, kind,
                workspacesBelow, screenShortPx, screenLongPx, new float[scratchSize]);
            if (wrote == null) {
                // Not a try: the same picture is re-fitted when its kind asks for it again.
                mTried.compareAndSet(key, null);
            } else if (wrote) {
                onWritten.run();
            }
        });
        // The crop in use is what is on disk: it changes when the write lands.
        return record;
    }

    /** Whether the re-fit was written; null when the kind no longer re-fits (nothing was tried). */
    @WorkerThread
    @Nullable
    private static Boolean writeIfStillRefits(@NonNull File picture, int width, int height,
                                              @Nullable WallCanvasRecord record,
                                              @NonNull KindNow kind, boolean workspacesBelow,
                                              int screenShortPx, int screenLongPx,
                                              @NonNull float[] scratch) {
        WallpaperMutationLock.lock();
        try {
            WallCanvasRecord next = HomeViewPolicy.shown(kind.kind(), workspacesBelow, record, width,
                height, screenShortPx, screenLongPx, scratch);
            if (next == record || next == null) return null;
            return WallCanvasRecord.writeIfCurrent(picture, record, next);
        } finally {
            WallpaperMutationLock.unlock();
        }
    }
}
