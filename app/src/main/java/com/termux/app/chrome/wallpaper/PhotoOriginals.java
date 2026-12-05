package com.termux.app.chrome.wallpaper;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

/**
 * The picture a managed photo was framed from, kept on disk so Depth effects can be made from it
 * later on any photo (a framed copy has already lost what lay outside the frame). Two files at
 * most: the current photo's original and the one it replaced, kept for Undo until the next
 * photo comes; adopting a new original deletes the older of the two, and {@link #clear} deletes
 * both (a video, a shader, a generated wallpaper is current). Nothing is held in memory.
 *
 * <p>Each kept original has an identity ({@link #identity}): a nonce written beside it when it is
 * adopted, which moves with it to the kept-for-undo slot and back. It survives a restart, and a
 * new original never shares it, whatever its size or time.</p>
 */
public final class PhotoOriginals {

    private static final String LOG_TAG = "PhotoOriginals";
    static final String DIR = "managed-wallpaper/originals";
    static final String CURRENT = "current";
    static final String PREVIOUS = "previous";
    /** The identity file beside an original: {@code current.id}, {@code previous.id}. */
    static final String ID = ".id";

    /** Moves a file over another; a failure leaves both where they were. */
    interface Mover {
        boolean move(@NonNull File from, @NonNull File to);
    }

    @NonNull private final File mDir;
    @NonNull private final Mover mMover;

    /** For tests: a folder of their own. */
    PhotoOriginals(@NonNull File dir) {
        this(dir, File::renameTo);
    }

    PhotoOriginals(@NonNull File dir, @NonNull Mover mover) {
        mDir = dir;
        mMover = mover;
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
        File currentId = new File(mDir, CURRENT + ID);
        File previousId = new File(mDir, PREVIOUS + ID);
        //noinspection ResultOfMethodCallIgnored
        previous.delete();
        //noinspection ResultOfMethodCallIgnored
        previousId.delete();
        if (current.isFile() && !current.renameTo(previous)) {
            //noinspection ResultOfMethodCallIgnored
            current.delete();
        }
        // The identity goes with its original to the kept-for-undo slot.
        if (previous.isFile() && currentId.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            currentId.renameTo(previousId);
        }
        //noinspection ResultOfMethodCallIgnored
        currentId.delete();
        if (!staged.renameTo(current)) {
            Logger.logError(LOG_TAG, "Promoting the original failed");
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return false;
        }
        // A new identity; one that cannot be written now is made on the first read.
        writeId(currentId, newId());
        return true;
    }

    /** Undo of the last {@link #adopt}: the kept-for-undo original is current again. False when there is none. */
    @WorkerThread
    public boolean restorePrevious() {
        File previous = new File(mDir, PREVIOUS);
        if (!previous.isFile()) return false;
        File current = new File(mDir, CURRENT);
        File currentId = new File(mDir, CURRENT + ID);
        File previousId = new File(mDir, PREVIOUS + ID);
        // The move replaces the current original in one step: when it fails nothing was lost.
        if (!mMover.move(previous, current)) {
            Logger.logError(LOG_TAG, "Putting the kept original back failed");
            return false;
        }
        // The replaced original's identity goes; the restored one's comes back, or is made on the first read.
        //noinspection ResultOfMethodCallIgnored
        currentId.delete();
        if (previousId.isFile() && !mMover.move(previousId, currentId)) {
            Logger.logError(LOG_TAG, "Putting the kept original's identity back failed");
            //noinspection ResultOfMethodCallIgnored
            previousId.delete();
        }
        return true;
    }

    /** Deletes both: the wallpaper is no longer a managed photo. */
    @WorkerThread
    public void clear() {
        for (String name : new String[] {CURRENT, PREVIOUS, CURRENT + ".tmp", CURRENT + ID, PREVIOUS + ID}) {
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, name).delete();
        }
    }
}
