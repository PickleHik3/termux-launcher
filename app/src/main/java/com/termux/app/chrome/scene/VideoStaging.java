package com.termux.app.chrome.scene;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Videos tried in edit mode's Wallpaper card, kept apart from the stored one until Done. An import
 * goes into {@code wallpaper/video-staging/<visit>/<n>}; the stored video is the folder
 * {@code wallpaper/video/<id>} that {@link VideoImport#KEY_VIDEO_FOLDER} names (or, before folders,
 * the files directly in {@code wallpaper/video}). Done moves one staged folder in with a rename,
 * names it in one synchronous write with the choice, and only then deletes the old one: a process
 * death at any point leaves the old video or the new one named, never neither. Every file call is
 * for the worker; one on the main thread throws.
 * <p>
 * One deletion rule: inside a running process nothing deletes a folder under {@code video/}
 * except {@link #dropOld} after a commit that returned true, and the start-up sweep (memory then
 * equals the disk). A failed {@code commit()} still changes memory on Android, so memory may name
 * a folder the disk does not; a folder stranded by a failed commit therefore stays until the next
 * start's sweep. Everything else a visit drops lives inside its own staging folder.
 */
public final class VideoStaging {

    static final String STAGING_DIR = "video-staging";
    private static final AtomicLong SEQ = new AtomicLong();
    private static boolean sSwept;
    /** Taken by the sweep and by a promote from its rename to its commit: the sweep never sees a folder moved in but not yet named. */
    private static final Object DISK = new Object();

    private VideoStaging() {}

    /** Writes the stored choice naming folder {@code id}, synchronously; false when it did not land. */
    public interface Choice {
        @WorkerThread
        boolean commit(@NonNull String id);
    }

    /**
     * The choice a Done writes: the motion, when it applied, the folder, the hint line and the video
     * rate, in one commit. A commit that does not land is not undone: memory then names the new
     * folder and the disk the old one, both exist, and the next start keeps the one the disk names.
     */
    public static final class Write implements Choice {
        private final SharedPreferences prefs;
        private final String motion;
        private final String hint;
        private final String hintKey;
        private final int rate;

        /** {@code rate} is the video rate to store with the choice, or 0 to leave it. */
        public Write(@NonNull SharedPreferences prefs, @NonNull String motion, @NonNull String hintKey,
                     @NonNull String hint, int rate) {
            this.prefs = prefs;
            this.motion = motion;
            this.hintKey = hintKey;
            this.hint = hint;
            this.rate = rate;
        }

        @WorkerThread
        @Override
        public boolean commit(@NonNull String id) {
            SharedPreferences.Editor edit = prefs.edit()
                .putString(TERMUX_APP.KEY_WALLPAPER_MOTION, motion)
                .putLong(ShaderStore.KEY_MOTION_APPLIED_AT, System.currentTimeMillis())
                .putString(VideoImport.KEY_VIDEO_FOLDER, id)
                .putString(hintKey, hint);
            if (rate != 0) edit.putInt(ShaderStore.KEY_VIDEO_RATE, rate);
            return edit.commit();
        }
    }

    @NonNull
    static File stagingRoot(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), ShaderStore.WALLPAPER_DIR), STAGING_DIR);
    }

    /** A name for one card visit's staging folder. */
    @NonNull
    public static String newVisit() {
        return System.currentTimeMillis() + "-" + SEQ.incrementAndGet();
    }

    /** The visit's staging folder; nothing is made. */
    @NonNull
    public static File visitDir(@NonNull Context context, @NonNull String visit) {
        return new File(stagingRoot(context), visit);
    }

    /** A new, empty folder for one import of {@code visit}, or null when it cannot be made. */
    @WorkerThread
    @Nullable
    public static File newImport(@NonNull Context context, @NonNull String visit) {
        return newImport(visitDir(context, visit));
    }

    @WorkerThread
    @Nullable
    static File newImport(@NonNull File visitDir) {
        offMain();
        File dir = new File(visitDir, Long.toString(SEQ.incrementAndGet()));
        return dir.mkdirs() ? dir : null;
    }

    /** Whether {@code file} lies inside {@code dir} (a path test, no file call). */
    public static boolean inside(@NonNull File dir, @NonNull File file) {
        return file.getPath().startsWith(dir.getPath() + File.separator);
    }

    /** Deletes {@code dir} and what it holds: a staged import nobody kept, or a whole visit (never a folder under {@code video/}). */
    @WorkerThread
    public static void drop(@NonNull File dir) {
        offMain();
        deleteTree(dir);
    }

    /**
     * Done: {@code staged} becomes the stored video. Renamed into the video folder under a new id,
     * named by {@code choice}, then the folder the choice named before ({@code oldId}; null: the
     * files from before folders) goes, and only after a commit that returned true. Null when the
     * rename failed (the staged folder stays where it was) or the commit did not land (the moved
     * folder stays where it is and the old one is kept: both exist, so every reader resolves a
     * real folder). {@code moved} hears the new folder
     * before the choice is written, so a reader following the preview never looks for it in vain.
     */
    @WorkerThread
    @Nullable
    public static String promote(@NonNull Context context, @NonNull File staged, @Nullable String oldId,
                                 @NonNull Choice choice, @Nullable Consumer<File> moved) {
        return promote(VideoImport.root(context), staged, oldId, choice, moved);
    }

    @WorkerThread
    @Nullable
    static String promote(@NonNull File videoRoot, @NonNull File staged, @Nullable String oldId,
                          @NonNull Choice choice, @Nullable Consumer<File> moved) {
        offMain();
        if (!staged.isDirectory()) return null;
        if (!videoRoot.isDirectory() && !videoRoot.mkdirs()) return null;
        String id = "v" + System.currentTimeMillis() + "-" + SEQ.incrementAndGet();
        File to = new File(videoRoot, id);
        synchronized (DISK) {
            if (!staged.renameTo(to)) return null;
            if (moved != null) moved.accept(to);
            // No second commit and no move back: whichever folder the choice names stays on disk.
            if (!choice.commit(id)) return null;
        }
        dropOld(videoRoot, oldId, id);
        return id;
    }

    /** The video the choice named before {@code keepId}: its folder, or the files from before folders. */
    private static void dropOld(@NonNull File videoRoot, @Nullable String oldId, @NonNull String keepId) {
        if (oldId != null) {
            if (!oldId.equals(keepId)) deleteTree(new File(videoRoot, oldId));
            return;
        }
        File[] files = videoRoot.listFiles();
        if (files == null) return;
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            if (f.isFile()) f.delete();
        }
    }

    /**
     * Once per process, before the first card visit: staging left by a process that died is a try
     * nobody confirmed, and a video folder the stored choice does not name is one a Done replaced
     * (or moved in without naming). Both go. The named folder is never touched.
     */
    @WorkerThread
    public static void sweepOnce(@NonNull Context context) {
        // The flag is taken under the lock, the sweep runs outside it.
        synchronized (VideoStaging.class) {
            if (sSwept) return;
            sSwept = true;
        }
        boolean swept = false;
        try {
            // Preferences that cannot be read say nothing about the choice: try again next visit.
            swept = sweepIfReadable(stagingRoot(context), VideoImport.root(context),
                VideoVariants.prefs(context.getApplicationContext()));
        } finally {
            if (!swept) {
                synchronized (VideoStaging.class) {
                    sSwept = false;
                }
            }
        }
    }

    /**
     * Sweeps only when the stored choice can be read: {@code prefs} built, and the folder key
     * absent (files from before folders) or a valid id. An empty or malformed key is unreadable.
     * False, with nothing deleted, otherwise.
     */
    @WorkerThread
    static boolean sweepIfReadable(@NonNull File stagingRoot, @NonNull File videoRoot,
                                   @Nullable SharedPreferences prefs) {
        if (prefs == null) return false;
        synchronized (DISK) {
            String raw = prefs.getString(VideoImport.KEY_VIDEO_FOLDER, null);
            if (raw != null && !VideoImport.validId(raw)) return false;
            sweep(stagingRoot, videoRoot, raw);
        }
        return true;
    }

    @WorkerThread
    static void sweep(@NonNull File stagingRoot, @NonNull File videoRoot, @Nullable String chosenId) {
        offMain();
        deleteTree(stagingRoot);
        File[] children = videoRoot.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) {
                if (!f.getName().equals(chosenId)) deleteTree(f);
            } else if (chosenId != null) {
                // Files from before folders, superseded by the named folder.
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    static void deleteTree(@NonNull File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** The card's files are moved and deleted on its worker: the main thread never waits on them. */
    static void offMain() {
        Looper main;
        try {
            main = Looper.getMainLooper();
        } catch (RuntimeException e) {
            return; // Plain JVM tests: no Android main thread to be on.
        }
        if (main != null && main.getThread() == Thread.currentThread()) {
            throw new IllegalStateException("video staging on the main thread");
        }
    }
}
