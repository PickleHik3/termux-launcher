package com.termux.app.chrome.wallpaper;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.scene.SceneStill;
import com.termux.app.chrome.scene.ShaderLook;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.VideoFramingStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * What Use as wallpaper and Back to photo do beyond the scene choice itself: the still on the
 * phone's Home and Lock, and the photos that were there before it. The decisions are
 * {@link LiveSceneLogic} and {@link LiveRestorePlan}; this is their I/O.
 *
 * <p>Both calls write the preferences on the calling (main) thread first, so the running scene
 * starts or stops at once, and then work on the shared apply worker
 * ({@link GeneratedWallpaperApplier}), behind any apply already queued. The still goes to the
 * phone through {@link ManagedWallpaper#apply} like a photo, but is not a recent photo. A GPU
 * failure leaves the scene on in the app and the phone's wallpaper as it was.</p>
 */
public final class LiveWallpaperApplier {

    private static final String LOG_TAG = "LiveWallpaperApplier";

    /** How a call ended; always delivered on the main thread. */
    public enum Result {
        /** The phone's Home and Lock changed. */
        SET,
        /** Done, and the phone's wallpaper was not touched. */
        IN_APP_ONLY,
        /** The still could not be drawn: the scene runs in the app, the phone's wallpaper stays. */
        STILL_FAILED,
        /** The phone refused the picture, or a file could not be written. */
        FAILED,
    }

    public interface Callback {
        void onDone(@NonNull Result result);
    }

    private LiveWallpaperApplier() {}

    // --- Use as wallpaper ---

    /**
     * Starts {@code motion} in the app and, when {@link LiveSceneLogic#setsSystemWallpaper} says so,
     * puts its t = 0 still on Home and Lock, remembering what they showed.
     *
     * @param launcherIsHomeApp the launcher is the phone's home app
     * @param alsoPhone         "Also set as phone wallpaper" (terminal-app mode)
     */
    @MainThread
    public static void useMotion(@NonNull Context ctx, @NonNull WallpaperMotion motion,
                                boolean launcherIsHomeApp, boolean alsoPhone, @Nullable Callback cb) {
        final Context app = ctx.getApplicationContext();
        // Resolved here, where the caller's (activity) theme is at hand; the application context lacks the roles.
        final ShaderLook look = ShaderLook.resolve(ctx);
        final TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        if (prefs == null || !motion.moves()) {
            post(cb, Result.FAILED);
            return;
        }
        ShaderStore.apply(app, prefs.getSharedPreferences(), motion);
        final boolean touches = LiveSceneLogic.setsSystemWallpaper(launcherIsHomeApp, alsoPhone);
        if (!touches) {
            post(cb, Result.IN_APP_ONLY);
            return;
        }
        GeneratedWallpaperApplier.onWorker(() -> post(cb, setStill(app, prefs, motion, look)));
    }

    @WorkerThread
    @NonNull
    private static Result setStill(@NonNull Context app, @NonNull TermuxAppSharedPreferences prefs,
                                   @NonNull WallpaperMotion motion, @NonNull ShaderLook look) {
        try {
            int[] size = ManagedWallpaper.portraitSize(app);
            int[] still = LiveSceneLogic.stillSize(size[0], size[1]);
            Bitmap bitmap;
            try {
                bitmap = SceneStill.renderActive(app, still[0], still[1], look);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Drawing the scene still failed", e);
                return Result.STILL_FAILED;
            }
            if (bitmap == null) return Result.STILL_FAILED;
            File stillFile = new File(dir(app, LiveRestorePlan.STILL_DIR), LiveRestorePlan.STILL_FILE);
            try (FileOutputStream out = new FileOutputStream(stillFile, false)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return Result.FAILED;
                out.flush();
            } catch (IOException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the scene still failed", e);
                return Result.FAILED;
            } finally {
                bitmap.recycle();
            }

            // A framed video's still is its framed picture: its home view record goes with it, so
            // Home and Lock show the home view and glass pans like a photo's (ADR 0047). Any other
            // still has no record, and a stale one is removed.
            VideoFramingStore.carryRecord(app, motion.kind == WallpaperMotion.Kind.VIDEO
                && VideoFramingStore.read(app) != null, stillFile);

            LiveRestorePlan.Remember remember = rememberNow(app);
            LiveRestorePlan.Memory memory = memoryForStill(app, remember);

            // Staged and set under the one wallpaper lock: the staging file is shared with the
            // photo sets and previews, and a pending preview learns that Home changed under it.
            WallpaperMutationLock.lock();
            try {
                Uri staged = ManagedWallpaper.stageSource(app, stillFile);
                if (staged == null) return Result.FAILED;
                WallpaperManager wm = WallpaperManager.getInstance(app);
                try {
                    wm.suggestDesiredDimensions(size[0], size[1]);
                } catch (RuntimeException e) {
                    Logger.logWarn(LOG_TAG, "Suggesting wallpaper dimensions failed: " + e.getMessage());
                }
                if (!ManagedWallpaper.apply(app, wm, staged, ManagedWallpaper.FLAGS_BOTH, size[0], size[1], prefs,
                        com.termux.app.chrome.HomeViewPolicy.Kind.STILL)) {
                    // Nothing was set: a memory taken for this set goes again.
                    if (remember == LiveRestorePlan.Remember.TAKE) clearMemory(app);
                    return Result.FAILED;
                }
                WallpaperMutationLock.homeSetLanded(app);
            } finally {
                WallpaperMutationLock.unlock();
            }
            // Home is a scene now, not a photo: no photo's original is kept for Depth effects.
            HomeWallpaper.of(app).liveSet();
            // Both screens show the still now: the lock follows Home, as after any Home set.
            prefs.setWallpaperLockChoice(TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME);
            if (memory != null) {
                writeMemory(app, memory.withStillIds(ManagedWallpaper.currentSystemWallpaperId(app),
                    ManagedWallpaper.currentLockWallpaperId(app)));
            } else {
                clearMemory(app);
            }
            Logger.logInfo(LOG_TAG, "Motion " + motion + " still set on Home and Lock ("
                + remember + (memory == null ? ", nothing to remember" : "") + ")");
            return Result.SET;
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Setting the scene still failed", e);
            return Result.FAILED;
        }
    }

    // --- Back to photo ---

    /**
     * Stops the scene and puts the remembered photos back on Home and Lock. With nothing
     * remembered, or with the phone's wallpaper changed since the still, the phone's wallpaper is
     * left as it is.
     */
    @MainThread
    public static void backToPhoto(@NonNull Context ctx, @Nullable Callback cb) {
        final Context app = ctx.getApplicationContext();
        final TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        if (prefs == null) {
            post(cb, Result.FAILED);
            return;
        }
        ShaderStore.apply(app, prefs.getSharedPreferences(), WallpaperMotion.photo());
        GeneratedWallpaperApplier.onWorker(() -> post(cb, restore(app)));
    }

    /**
     * The migration off the AGSL scenes ({@code WallpaperMotion.Migration}): the caller has already
     * cleared the old keys; this puts the remembered photos back, as {@link #backToPhoto} does,
     * without writing the choice.
     */
    @MainThread
    public static void putBackRememberedPhoto(@NonNull Context ctx, @Nullable Callback cb) {
        final Context app = ctx.getApplicationContext();
        GeneratedWallpaperApplier.onWorker(() -> post(cb, restore(app)));
    }

    @WorkerThread
    @NonNull
    @VisibleForTesting
    static Result restore(@NonNull Context app) {
        try {
            LiveRestorePlan.Memory memory = readMemory(app);
            int homeId = ManagedWallpaper.currentSystemWallpaperId(app);
            int lockId = ManagedWallpaper.currentLockWallpaperId(app);
            if (!LiveRestorePlan.shouldRestore(memory, homeId, lockId)) {
                clearMemory(app);
                deleteStill(app);
                return Result.IN_APP_ONLY;
            }
            // The scene may have run in the launcher only, over a photo that is the launcher's alone.
            memory = withLaunchersPhoto(app, memory);
            File restoreDir = dir(app, LiveRestorePlan.DIR);
            for (LiveRestorePlan.Step step : LiveRestorePlan.steps(memory)) {
                String error;
                switch (step.kind) {
                    case HOME_APP_ONLY:
                        error = WallpaperSlots.applyAppOnlyNow(app, new File(restoreDir, LiveRestorePlan.HOME_FILE),
                            HomeWallpaper.SetKind.LIVE_RESTORE);
                        break;
                    case LAUNCHER_ONLY:
                        error = WallpaperSlots.applyAppOnlyNow(app, new File(restoreDir, LiveRestorePlan.LAUNCHER_FILE),
                            HomeWallpaper.SetKind.LIVE_RESTORE);
                        break;
                    case HOME_BEHIND:
                        error = WallpaperSlots.applyBehindNow(app, new File(restoreDir, LiveRestorePlan.HOME_FILE),
                            step.flags, step.recordLock);
                        break;
                    case LOCK_PHONE:
                        error = WallpaperSlots.applyPhotoNow(app, new File(restoreDir, LiveRestorePlan.LOCK_FILE),
                            step.flags, false, step.recordLock, HomeWallpaper.SetKind.LIVE_RESTORE);
                        break;
                    case HOME_PHONE:
                    default:
                        error = WallpaperSlots.applyPhotoNow(app, new File(restoreDir, LiveRestorePlan.HOME_FILE),
                            step.flags, true, step.recordLock, HomeWallpaper.SetKind.LIVE_RESTORE);
                        break;
                }
                if (error != null) {
                    Logger.logError(LOG_TAG, "Putting the photo back failed at " + step.kind + ": " + error);
                    return Result.FAILED;
                }
            }
            clearMemory(app);
            deleteStill(app);
            Logger.logInfo(LOG_TAG, "Photos put back on Home and Lock");
            return Result.SET;
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Putting the photos back failed", e);
            return Result.FAILED;
        }
    }

    // --- a photo chosen on the Photo page ---

    /**
     * The user applied a photo themselves ({@link LiveSceneLogic#photoEndsScene}): the scene ends
     * (so nothing keeps drawing over the photo) and a memory the new wallpaper made stale is
     * dropped ({@link LiveRestorePlan#dropOnPhotoChosen}). Writes nothing while no scene is in use.
     */
    @MainThread
    public static void photoChosen(@NonNull Context ctx) {
        final Context app = ctx.getApplicationContext();
        final TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        if (prefs != null && ShaderStore.readMotion(prefs.getSharedPreferences()).moves()) {
            ShaderStore.apply(app, prefs.getSharedPreferences(), WallpaperMotion.photo());
        }
        GeneratedWallpaperApplier.onWorker(() -> {
            try {
                LiveRestorePlan.Memory memory = readMemory(app);
                if (LiveRestorePlan.dropOnPhotoChosen(memory, ManagedWallpaper.currentSystemWallpaperId(app),
                        ManagedWallpaper.currentLockWallpaperId(app))) {
                    clearMemory(app);
                    deleteStill(app);
                }
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Dropping the photo memory failed", e);
            }
        });
    }

    // --- the memory on disk ---

    @NonNull
    private static File dir(@NonNull Context app, @NonNull String name) {
        File dir = new File(new File(app.getFilesDir(), "wallpaper"), name);
        if (!dir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /** Whether a still set now needs a new memory, or keeps the one there is. */
    @WorkerThread
    @NonNull
    @VisibleForTesting
    static LiveRestorePlan.Remember rememberNow(@NonNull Context app) {
        return LiveRestorePlan.remember(true, readMemory(app), ManagedWallpaper.currentSystemWallpaperId(app),
            ManagedWallpaper.currentLockWallpaperId(app));
    }

    /** What to come back to once the still is on the phone; null when nothing is known. Call before its set. */
    @WorkerThread
    @Nullable
    @VisibleForTesting
    static LiveRestorePlan.Memory memoryForStill(@NonNull Context app, @NonNull LiveRestorePlan.Remember remember) {
        if (remember == LiveRestorePlan.Remember.TAKE) return takeMemory(app);
        LiveRestorePlan.Memory kept = readMemory(app);
        return kept == null ? null : withLaunchersPhoto(app, kept);
    }

    @Nullable
    @VisibleForTesting
    static LiveRestorePlan.Memory readMemory(@NonNull Context app) {
        File marker = new File(dir(app, LiveRestorePlan.DIR), LiveRestorePlan.MARKER_FILE);
        if (!marker.isFile()) return null;
        try {
            LiveRestorePlan.Memory memory = LiveRestorePlan.Memory.parse(
                new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8));
            if (memory == null) return null;
            File dir = marker.getParentFile();
            // A memory whose pictures are gone has nothing to put back.
            if (memory.hasHome && !new File(dir, LiveRestorePlan.HOME_FILE).isFile()) return null;
            if (memory.hasLockFile && !new File(dir, LiveRestorePlan.LOCK_FILE).isFile()) return null;
            return memory.hasLauncherFile && !new File(dir, LiveRestorePlan.LAUNCHER_FILE).isFile()
                ? memory.withLauncherFile(false) : memory;
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Reading the photo memory failed: " + e.getMessage());
            return null;
        }
    }

    @VisibleForTesting
    static void writeMemory(@NonNull Context app, @NonNull LiveRestorePlan.Memory memory) {
        File dir = dir(app, LiveRestorePlan.DIR);
        File marker = new File(dir, LiveRestorePlan.MARKER_FILE);
        File staged = new File(dir, LiveRestorePlan.MARKER_FILE + ".tmp");
        try {
            Files.write(staged.toPath(), memory.serialize().getBytes(StandardCharsets.UTF_8));
            if (!staged.renameTo(marker)) Logger.logError(LOG_TAG, "Promoting the photo memory failed");
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Writing the photo memory failed", e);
        }
    }

    /** Forgets the memory: the marker first (the reader's gate), then the pictures. */
    @VisibleForTesting
    static void clearMemory(@NonNull Context app) {
        File dir = dir(app, LiveRestorePlan.DIR);
        for (String name : new String[] {LiveRestorePlan.MARKER_FILE, LiveRestorePlan.MARKER_FILE + ".tmp"}) {
            //noinspection ResultOfMethodCallIgnored
            new File(dir, name).delete();
        }
        for (String name : new String[] {LiveRestorePlan.HOME_FILE, LiveRestorePlan.LOCK_FILE,
            LiveRestorePlan.LAUNCHER_FILE}) {
            FramedPicture.delete(new File(dir, name));
        }
    }

    /** The kept still: not needed once the photos are back (or were never to come back). */
    private static void deleteStill(@NonNull Context app) {
        //noinspection ResultOfMethodCallIgnored
        new File(dir(app, LiveRestorePlan.STILL_DIR), LiveRestorePlan.STILL_FILE).delete();
    }

    /**
     * Copies what Home and Lock hold now into the memory's folder. The marker is written by the
     * caller once the still is set. Null when there is nothing to put back.
     */
    @WorkerThread
    @Nullable
    private static LiveRestorePlan.Memory takeMemory(@NonNull Context app) {
        clearMemory(app);
        WallpaperSlots.State state = WallpaperSlots.read(app);
        File dir = dir(app, LiveRestorePlan.DIR);
        boolean home = copy(state.home.photoFile, new File(dir, LiveRestorePlan.HOME_FILE));
        boolean ownsLock = state.lockUnderAppOnly || !state.lock.sameAsHome;
        boolean lock = ownsLock && copy(state.lock.photoFile, new File(dir, LiveRestorePlan.LOCK_FILE));
        LiveRestorePlan.Memory memory = LiveRestorePlan.memoryOf(state, home, lock);
        if (!memory.hasAnything()) {
            clearMemory(app);
            return null;
        }
        return memory;
    }

    /**
     * {@code memory} with the photo the launcher alone wears now, if it wears one: it was set after
     * the still went to the phone, which its set left alone, so only the launcher's copy knows it.
     * With none, {@code memory} as it is: one remembered before stays through a change of scene.
     */
    @WorkerThread
    @NonNull
    private static LiveRestorePlan.Memory withLaunchersPhoto(@NonNull Context app, @NonNull LiveRestorePlan.Memory memory) {
        WallpaperMutationLock.lock();
        try {
            File own = new PendingWallpaperPort(app).launchersOwnPhoto();
            if (own == null) return memory;
            return memory.withLauncherFile(copy(own, new File(dir(app, LiveRestorePlan.DIR), LiveRestorePlan.LAUNCHER_FILE)));
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    /** Copies a photo with its framing. */
    private static boolean copy(@Nullable File from, @NonNull File to) {
        if (from == null || !from.isFile()) return false;
        try {
            FramedPicture.copy(from, to);
            return to.isFile() && to.length() > 0;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Keeping a photo for later failed", e);
            return false;
        }
    }

    private static void post(@Nullable Callback cb, @NonNull Result result) {
        if (cb == null) return;
        GeneratedWallpaperApplier.post((ok, error) -> cb.onDone(result), true, null);
    }
}
