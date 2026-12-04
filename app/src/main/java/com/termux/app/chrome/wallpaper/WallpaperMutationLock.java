package com.termux.app.chrome.wallpaper;

import java.util.concurrent.locks.ReentrantLock;

/**
 * The one process-wide lock every wallpaper mutation holds: a preview, a restore, a commit and the
 * existing apply paths ({@link WallpaperSlots#applyPhotoNow}, {@link WallpaperSlots#applyAppOnlyNow}).
 * They all rewrite the managed exact copy and its preferences, so none sees another half done.
 * Reentrant: a commit holds it while the apply it calls takes it again. Worker threads only;
 * never take it on the main thread.
 */
public final class WallpaperMutationLock {

    private static final ReentrantLock LOCK = new ReentrantLock();

    private WallpaperMutationLock() {}

    public static void lock() {
        LOCK.lock();
    }

    public static void unlock() {
        LOCK.unlock();
    }

    public static boolean isHeldByCurrentThread() {
        return LOCK.isHeldByCurrentThread();
    }
}
