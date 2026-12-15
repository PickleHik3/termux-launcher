package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Re-fits a stored home view record the way {@link HomeViewPolicy} says and writes it beside the
 * picture, once per picture, on a worker. The activity asks on every read of the wallpaper's
 * facts; a framing that needs nothing costs a comparison.
 */
public final class WallCanvasRefit {

    /** The picture a re-fit was tried for ({@code stamp:size}), so a failed write is not retried. */
    @Nullable private String mTried;
    @Nullable private ExecutorService mExecutor;

    /**
     * The record in use for {@code picture}: {@code record} itself. When the policy re-fits it and
     * the picture was not tried yet, the re-fitted record is written on the worker and
     * {@code onWritten} runs there once it landed (the caller reads the facts again from disk, on
     * its own thread). A failed write leaves the previous record and crop in place.
     */
    @Nullable
    public WallCanvasRecord request(@NonNull File picture, int width, int height,
                                    @Nullable WallCanvasRecord record,
                                    @NonNull HomeViewPolicy.Kind kind, boolean workspacesBelow,
                                    int screenShortPx, int screenLongPx, @NonNull float[] scratch,
                                    @NonNull Runnable onWritten) {
        WallCanvasRecord next = HomeViewPolicy.shown(kind, workspacesBelow, record, width, height,
            screenShortPx, screenLongPx, scratch);
        if (next == record) return record;
        String key = picture.lastModified() + ":" + picture.length();
        if (key.equals(mTried)) return record;
        mTried = key;
        if (mExecutor == null) {
            mExecutor = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "wall-canvas-refit");
                thread.setDaemon(true);
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            });
        }
        mExecutor.execute(() -> {
            if (WallCanvasRecord.writeIfCurrent(picture, record, next)) onWritten.run();
        });
        // The crop in use is what is on disk: it changes when the write lands.
        return record;
    }
}
