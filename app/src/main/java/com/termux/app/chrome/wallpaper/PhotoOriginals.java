package com.termux.app.chrome.wallpaper;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.WallCanvasRecord;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

/**
 * The picture a managed photo was framed from, kept on disk so Depth effects can be made from it
 * later on any photo (a framed copy has already lost what lay outside the frame). One file at
 * most: every way of setting a photo keeps the picture it set ({@link #adopt}), which replaces
 * the one kept before, and {@link #clear} deletes it (a video, a shader, a live wallpaper is
 * current). Nothing is held in memory.
 *
 * <p>Each kept original has an identity ({@link #identity}): a nonce written beside it when it is
 * adopted. It survives a restart, and a new original never shares it, whatever its size or time.</p>
 */
public final class PhotoOriginals {

    private static final String LOG_TAG = "PhotoOriginals";
    static final String DIR = "managed-wallpaper/originals";
    static final String CURRENT = "current";
    /** The kept-for-undo slot older builds wrote; deleted wherever it is found. */
    static final String PREVIOUS = "previous";
    /** The identity file beside an original: {@code current.id}. */
    static final String ID = ".id";

    @NonNull private final File mDir;

    /** For tests: a folder of their own. */
    PhotoOriginals(@NonNull File dir) {
        mDir = dir;
    }

    @NonNull
    public static PhotoOriginals of(@NonNull Context context) {
        return new PhotoOriginals(new File(context.getApplicationContext().getFilesDir(), DIR));
    }

    /**
     * A photo set by a way other than edit mode's commit (launcherctl, the picker page, a settings
     * restore, a photo put back after a live wallpaper): when it reached Home ({@code home}) it
     * becomes the kept original, so Depth effects is made from the picture on screen. One that
     * cannot be kept clears the old one rather than leave another photo's. A Lock-only set changes
     * nothing. Blocking.
     */
    @WorkerThread
    public static void keepSet(@NonNull Context context, @NonNull File photo, boolean home) {
        if (!home) return;
        PhotoOriginals originals = of(context);
        // Under the one wallpaper lock, as edit mode's Done keeps its own: two sets never cross here.
        WallpaperMutationLock.lock();
        try {
            if (!originals.adopt(photo)) originals.clear();
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    /** The current managed photo's original, where Depth effects reads it; null when none is kept. */
    @Nullable
    public File current() {
        File f = new File(mDir, CURRENT);
        return f.isFile() ? f : null;
    }

    /**
     * The current original's identity, for a make's source; empty when none is kept. An original
     * kept before identities existed is given one now. Blocking.
     */
    @WorkerThread
    @NonNull
    public String identity() {
        if (current() == null) return "";
        File id = new File(mDir, CURRENT + ID);
        String read = readId(id);
        if (!read.isEmpty()) return read;
        String made = newId();
        return writeId(id, made) ? made : "";
    }

    @NonNull
    private static String readId(@NonNull File file) {
        if (!file.isFile()) return "";
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static boolean writeId(@NonNull File file, @NonNull String id) {
        try {
            Files.write(file.toPath(), id.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the original's identity failed", e);
            return false;
        }
    }

    @NonNull
    private static String newId() {
        return UUID.randomUUID().toString();
    }


    /**
     * {@code original} becomes the current photo's original (copied in), replacing the one kept
     * before. A copy that fails changes nothing. False when it failed.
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
        File currentId = new File(mDir, CURRENT + ID);
        deleteOlderSlot();
        // The old identity goes first: a death before the rename leaves the old original with a
        // new identity made on the next read, never the new original with the old one's.
        //noinspection ResultOfMethodCallIgnored
        currentId.delete();
        // The rename replaces the old original in one step.
        if (!staged.renameTo(current)) {
            Logger.logError(LOG_TAG, "Promoting the original failed");
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return false;
        }
        // The original keeps the photo's home view, so Depth effects made from it later keeps the
        // framing; none beside it removes the old original's.
        WallCanvasRecord.carry(original, current);
        // A new identity; one that cannot be written now is made on the first read.
        writeId(currentId, newId());
        return true;
    }

    /** Deletes the kept original: the wallpaper is no longer a managed photo. */
    @WorkerThread
    public void clear() {
        for (String name : new String[] {CURRENT, CURRENT + ".tmp", CURRENT + ID}) {
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, name).delete();
        }
        //noinspection ResultOfMethodCallIgnored
        WallCanvasRecord.fileFor(new File(mDir, CURRENT)).delete();
        deleteOlderSlot();
    }

    /** The second original older builds kept for Undo; nothing reads it, so it goes. */
    private void deleteOlderSlot() {
        for (String name : new String[] {PREVIOUS, PREVIOUS + ID}) {
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, name).delete();
        }
        //noinspection ResultOfMethodCallIgnored
        WallCanvasRecord.fileFor(new File(mDir, PREVIOUS)).delete();
    }
}
