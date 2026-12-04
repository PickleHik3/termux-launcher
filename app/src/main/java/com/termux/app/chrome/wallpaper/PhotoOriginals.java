package com.termux.app.chrome.wallpaper;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.IOException;

/**
 * The picture a managed photo was framed from, kept on disk so Depth effects can be made from it
 * later on any photo (a framed copy has already lost what lay outside the frame). Two files at
 * most: the current photo's original and the one it replaced, kept for Undo until the next
 * photo comes; adopting a new original deletes the older of the two, and {@link #clear} deletes
 * both (a video, a shader, a generated wallpaper is current). Nothing is held in memory.
 */
public final class PhotoOriginals {

    private static final String LOG_TAG = "PhotoOriginals";
    static final String DIR = "managed-wallpaper/originals";
    static final String CURRENT = "current";
    static final String PREVIOUS = "previous";

    @NonNull private final File mDir;

    /** For tests: a folder of their own. */
    PhotoOriginals(@NonNull File dir) {
        mDir = dir;
    }

    @NonNull
    public static PhotoOriginals of(@NonNull Context context) {
        return new PhotoOriginals(new File(context.getApplicationContext().getFilesDir(), DIR));
    }

    /** The current managed photo's original, where Depth effects reads it; null when none is kept. */
    @Nullable
    public File current() {
        File f = new File(mDir, CURRENT);
        return f.isFile() ? f : null;
    }

    /** The original the current one replaced, kept for Undo; null when none. */
    @Nullable
    public File previous() {
        File f = new File(mDir, PREVIOUS);
        return f.isFile() ? f : null;
    }

    /**
     * {@code original} becomes the current photo's original (copied in); the one that was current
     * becomes the kept-for-undo one and the older of those is deleted. A copy that fails changes
     * nothing. False when it failed.
     */
    @WorkerThread
    public boolean adopt(@NonNull File original) {
        if (!original.isFile() || (!mDir.isDirectory() && !mDir.mkdirs())) return false;
        File staged = new File(mDir, CURRENT + ".tmp");
        try {
            RecentWallpapers.copy(original, staged);
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the original failed", e);
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return false;
        }
        File current = new File(mDir, CURRENT);
        File previous = new File(mDir, PREVIOUS);
        //noinspection ResultOfMethodCallIgnored
        previous.delete();
        if (current.isFile() && !current.renameTo(previous)) {
            //noinspection ResultOfMethodCallIgnored
            current.delete();
        }
        if (!staged.renameTo(current)) {
            Logger.logError(LOG_TAG, "Promoting the original failed");
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return false;
        }
        return true;
    }

    /** Undo of the last {@link #adopt}: the kept-for-undo original is current again. False when there is none. */
    @WorkerThread
    public boolean restorePrevious() {
        File previous = new File(mDir, PREVIOUS);
        if (!previous.isFile()) return false;
        File current = new File(mDir, CURRENT);
        //noinspection ResultOfMethodCallIgnored
        current.delete();
        return previous.renameTo(current);
    }

    /** Deletes both: the wallpaper is no longer a managed photo. */
    @WorkerThread
    public void clear() {
        for (String name : new String[] {CURRENT, PREVIOUS, CURRENT + ".tmp"}) {
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, name).delete();
        }
    }
}
