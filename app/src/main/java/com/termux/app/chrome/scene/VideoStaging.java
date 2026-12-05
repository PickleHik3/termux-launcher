package com.termux.app.chrome.scene;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Videos tried in edit mode's Wallpaper card, kept apart from the stored one until Done. An import
 * goes into {@code wallpaper/video-staging/<visit>/<n>}; the stored video is the folder
 * {@code wallpaper/video/<id>} that {@link VideoImport#KEY_VIDEO_FOLDER} names (or, before folders,
 * the files directly in {@code wallpaper/video}). Done moves one staged folder in with a rename,
 * names it in one synchronous write with the choice, and only then deletes the old one: a process
 * death at any point leaves the old video or the new one named, never neither. Every file call is
 * for the worker; one on the main thread throws.
 */
public final class VideoStaging {

    static final String STAGING_DIR = "video-staging";
    private static final AtomicLong SEQ = new AtomicLong();
    private static boolean sSwept;

    private VideoStaging() {}

    /** Writes the stored choice naming folder {@code id}, synchronously; false when it did not land. */
    public interface Choice {
        @WorkerThread
        boolean commit(@NonNull String id);
    }

    /**
     * The choice a Done writes: the motion, when it applied, the folder, the hint line and the video
     * rate, in one commit. When the commit does not land, the keys go back to what they were, in
     * memory as well as on disk, so nothing reads the new choice while the old one is stored.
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
            final String[] keys = {TERMUX_APP.KEY_WALLPAPER_MOTION, ShaderStore.KEY_MOTION_APPLIED_AT,
                VideoImport.KEY_VIDEO_FOLDER, hintKey, ShaderStore.KEY_VIDEO_RATE};
            final java.util.Map<String, Object> before = new java.util.HashMap<>();
            final java.util.Map<String, ?> all = prefs.getAll();
            for (String k : keys) if (all.containsKey(k)) before.put(k, all.get(k));
            SharedPreferences.Editor edit = prefs.edit()
                .putString(keys[0], motion)
                .putLong(keys[1], System.currentTimeMillis())
                .putString(keys[2], id)
                .putString(keys[3], hint);
            if (rate != 0) edit.putInt(keys[4], rate);
            if (edit.commit()) return true;
            SharedPreferences.Editor undo = prefs.edit();
            for (String k : keys) {
                Object v = before.get(k);
                if (v == null) undo.remove(k);
                else if (v instanceof String) undo.putString(k, (String) v);
                else if (v instanceof Long) undo.putLong(k, (Long) v);
                else if (v instanceof Integer) undo.putInt(k, (Integer) v);
            }
            undo.commit();
            return false;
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

    /** Deletes {@code dir} and what it holds: a staged import nobody kept, or a whole visit. */
    @WorkerThread
    public static void drop(@NonNull File dir) {
        offMain();
        deleteTree(dir);
    }

    /**
     * Done: {@code staged} becomes the stored video. Renamed into the video folder under a new id,
     * named by {@code choice}, then the folder the choice named before ({@code oldId}; null: the
     * files from before folders) goes. Null when the video stays as it was (the rename or the
     * write failed; the staged folder is back where it was). {@code moved} hears the new folder
     * before the choice is written, so a reader following the preview never looks for it in vain.
     */
    @WorkerThread
    @Nullable
    public static String promote(@NonNull Context context, @NonNull File staged, @NonNull Choice choice,
                                 @Nullable java.util.function.Consumer<File> moved) {
        return promote(VideoImport.root(context), staged, VideoImport.storedIdNow(context), choice, moved);
    }

    @WorkerThread
    @Nullable
    static String promote(@NonNull File videoRoot, @NonNull File staged, @Nullable String oldId,
                          @NonNull Choice choice, @Nullable java.util.function.Consumer<File> moved) {
        offMain();
        if (!staged.isDirectory()) return null;
        if (!videoRoot.isDirectory() && !videoRoot.mkdirs()) return null;
        String id = "v" + System.currentTimeMillis() + "-" + SEQ.incrementAndGet();
        File to = new File(videoRoot, id);
        if (!staged.renameTo(to)) return null;
        if (moved != null) moved.accept(to);
        if (!choice.commit(id)) {
            // Not named: the stored video is still the old one. The try goes back to staging; if
            // that move fails the files stay where the preview now looks, never deleted.
            if (to.renameTo(staged) && moved != null) moved.accept(staged);
            return null;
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
        synchronized (VideoStaging.class) {
            if (sSwept) return;
            // Preferences that cannot be read say nothing about the choice: try again next visit.
            if (!sweepIfReadable(stagingRoot(context), VideoImport.root(context),
                VideoVariants.prefs(context.getApplicationContext()))) return;
            sSwept = true;
        }
    }

    /**
     * Sweeps only when the stored choice can be read: {@code prefs} built, and the folder key
     * absent (files from before folders) or a valid id. False, with nothing deleted, otherwise.
     */
    @WorkerThread
    static boolean sweepIfReadable(@NonNull File stagingRoot, @NonNull File videoRoot,
                                   @Nullable SharedPreferences prefs) {
        if (prefs == null) return false;
        String raw = prefs.getString(VideoImport.KEY_VIDEO_FOLDER, null);
        boolean named = raw != null && !raw.isEmpty();
        if (named && !VideoImport.validId(raw)) return false;
        sweep(stagingRoot, videoRoot, named ? raw : null);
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
