package com.termux.app.chrome.wallpaper;

import android.content.Context;

import androidx.annotation.NonNull;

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

    /** Counts the sets that replaced Home's picture; guarded by the lock. */
    private static long sHomeSets;

    /**
     * Called, under the lock, by every path that replaced Home's picture for good (a photo or
     * live-scene set, an app-only photo); a preview and its restore do not count. A pending
     * preview whose count moved knows its kept snapshot is no longer the committed picture.
     */
    public static void homeSetLanded() {
        LOCK.lock();
        try {
            sHomeSets++;
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * {@link #homeSetLanded()}, and the newer picture is made to outlive the process: a pending
     * preview's record and snapshot on disk go (unless this is the preview's own commit), so a
     * process death before the preview ends cannot put the older snapshot back over it.
     */
    public static void homeSetLanded(@NonNull Context context) {
        LOCK.lock();
        try {
            sHomeSets++;
            if (!PendingWallpaperPort.ownSetRunning()) PendingWallpaperPort.dropForNewerHomeSet(context);
        } finally {
            LOCK.unlock();
        }
    }

    /** How many Home sets have landed in this process. */
    public static long homeSets() {
        LOCK.lock();
        try {
            return sHomeSets;
        } finally {
            LOCK.unlock();
        }
    }
}
