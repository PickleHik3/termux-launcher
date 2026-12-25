package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The first launch's wallpaper. A pick is tried on the live screen through edit mode's own
 * transaction ({@link PendingWallpaper}) and set, inside the launcher alone, when the flow ends;
 * until then what was there comes back, also after the process died. Android's wallpapers are never
 * touched.
 *
 * <p>Held for the life of the process, as the flow's run is: a new activity finds the pick still
 * on screen. File work runs on edit mode's one wallpaper worker, so the two never interleave.</p>
 */
public final class SetupWallpaper {

    private static final String LOG_TAG = "SetupWallpaper";

    /** The pick that wears nothing of the launcher's: the phone's wallpaper shows. */
    public static final String PHONE = "phone";

    /** What Home wears before the flow changes it. */
    public static final class Now {
        /** One of {@link TrmxWallpapers}, or null. */
        @Nullable public final String trmx;
        /** The launcher's own wallpaper: a photo set in it, a video or a shader. */
        public final boolean own;
        /** The launcher's photo is the phone's wallpaper too, so there is no other to go back to. */
        public final boolean onPhone;
        /** A small picture of the launcher's own photo; null when there is none to show. */
        @Nullable public final Bitmap thumbnail;

        public Now(@Nullable String trmx, boolean own, boolean onPhone, @Nullable Bitmap thumbnail) {
            this.trmx = trmx;
            this.own = own;
            this.onPhone = onPhone;
            this.thumbnail = thumbnail;
        }
    }

    /** Who the engine's candidate and the scene's preview belong to while the flow holds them. */
    private static final Object OWNER = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int THUMB_WIDTH_PX = 144;
    private static final int THUMB_HEIGHT_PX = 320;

    /** Written on the worker, read on the main thread. */
    @Nullable private static volatile Now sNow;
    /** The read under way; null when none is. Moves with {@link #sNow} under the class's lock. */
    @Nullable private static CountDownLatch sReading;
    private static final List<Runnable> sWaiting = new ArrayList<>();
    /** The newest pick asked for: an older one still queued is passed over. */
    @Nullable private static volatile String sWanted;

    /** The screen's picture moved with nobody told yet: the next {@link #wear} says so. */
    private static volatile boolean sUntold;

    private SetupWallpaper() {
    }

    /** What Home wore when the flow began; null while it is being read. */
    @Nullable
    public static Now now() {
        return sNow;
    }

    /** For tests: what Home wears. */
    public static void setNowForTest(@Nullable Now now) {
        sNow = now;
    }

    /** What a new install starts on: Ridge, unless the launcher has a wallpaper of its own already. */
    @Nullable
    public static String startingPick(@NonNull Now now) {
        return now.own ? null : TrmxWallpapers.RIDGE;
    }

    /**
     * Reads what Home wears, once per run; for someone new ({@code fresh}) the starting picture goes
     * on the screen in the same step.
     */
    @MainThread
    public static void begin(@NonNull Context context, boolean fresh) {
        if (sNow != null || sReading != null) return;
        read(context, fresh);
    }

    @MainThread
    private static void read(@NonNull Context context, boolean fresh) {
        final Context app = context.getApplicationContext();
        final CountDownLatch reading = new CountDownLatch(1);
        synchronized (SetupWallpaper.class) {
            sReading = reading;
        }
        EditWallpaper.onWorker(() -> {
            Now now = new Now(null, false, false, null);
            try {
                now = readNow(app);
                String pick = fresh ? startingPick(now) : null;
                if (pick != null && put(app, pick)) sUntold = true;
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the wallpaper failed", e);
            }
            // A run that ended meanwhile takes its answer with it: the next one reads afresh.
            synchronized (SetupWallpaper.class) {
                if (sReading == reading) sNow = now;
            }
            reading.countDown();
            MAIN.post(() -> {
                if (sReading != reading) return;
                sReading = null;
                List<Runnable> waiting = new ArrayList<>(sWaiting);
                sWaiting.clear();
                for (Runnable ready : waiting) ready.run();
            });
        });
    }

    /** Waits for {@link #begin}, so the first window is themed in its picture's colours. */
    @MainThread
    public static void await(long timeoutMs) {
        CountDownLatch reading = sReading;
        if (reading == null) return;
        try {
            // In time, the window reads the picture as it finds it: there is nothing to tell.
            if (reading.await(timeoutMs, TimeUnit.MILLISECONDS)) sUntold = false;
            else Logger.logWarn(LOG_TAG, "The first wallpaper was not ready in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Runs {@code ready} once {@link #now} answers: at once when it does already. */
    @MainThread
    public static void whenKnown(@NonNull Runnable ready) {
        if (sNow != null) ready.run();
        else sWaiting.add(ready);
    }

    /**
     * Shows {@code pick} on the live screen: one of {@link TrmxWallpapers}, {@link #PHONE}, or null
     * for what was there. {@code changed} runs when the screen's picture is another one.
     */
    @MainThread
    public static void wear(@NonNull Context context, @Nullable String pick, @NonNull Runnable changed) {
        final Context app = context.getApplicationContext();
        sWanted = pick;
        // A running video or shader would keep drawing over the picture.
        if (pick == null) ScenePreview.clear(OWNER);
        else if (motion(app).moves()) ScenePreview.show(OWNER, WallpaperMotion.photo(), null);
        EditWallpaper.onWorker(() -> {
            if (!Objects.equals(pick, sWanted)) return;
            boolean moved = put(app, pick) || sUntold;
            sUntold = false;
            if (moved) MAIN.post(changed);
        });
    }

    /** What a trip to the wallpaper picker can change; compare one from before with one from after. */
    @NonNull
    public static String mark(@NonNull Context context) {
        WallpaperMotion motion = motion(context.getApplicationContext());
        return WallpaperMutationLock.homeSets() + "|" + motion.kind + "|" + motion.id;
    }

    /**
     * The picker set a wallpaper: that is what Home wears now, and the flow's pick gave way to it.
     * {@code ready} is to {@link #wear} what the draft holds then.
     */
    @MainThread
    public static void reread(@NonNull Context context, @NonNull Runnable ready) {
        sWanted = null;
        ScenePreview.clear(OWNER);
        sNow = null;
        final Context app = context.getApplicationContext();
        EditWallpaper.onWorker(() -> {
            if (put(app, null)) sUntold = true;
        });
        read(context, false);
        whenKnown(ready);
    }

    /** The flow ended on {@code pick}: it is set for good inside the launcher; null leaves what was there. */
    @MainThread
    public static void finish(@NonNull Context context, @Nullable String pick, @NonNull Runnable set) {
        final Context app = context.getApplicationContext();
        sWanted = pick;
        synchronized (SetupWallpaper.class) {
            sNow = null;
            sReading = null;
        }
        sWaiting.clear();
        EditWallpaper.onWorker(() -> {
            put(app, pick);
            sUntold = false;
            boolean landed = false;
            PendingWallpaper engine = EditWallpaper.processEngine(app);
            if (pick != null && engine.owner() == OWNER) {
                String error = engine.commitAppOnly();
                landed = error == null;
                if (landed) {
                    engine.setOwner(null);
                } else {
                    Logger.logError(LOG_TAG, "Setting the wallpaper failed: " + error);
                    put(app, null);
                }
            }
            final boolean done = landed;
            MAIN.post(() -> {
                // The scene ends before its preview does, or it would play for a moment.
                if (done) LiveWallpaperApplier.photoChosen(app);
                ScenePreview.clear(OWNER);
                if (pick != null) set.run();
            });
        });
    }

    /** Puts {@code pick} on the launcher's screen; true when the picture there is another one now. */
    @WorkerThread
    private static boolean put(@NonNull Context app, @Nullable String pick) {
        PendingWallpaper engine = EditWallpaper.processEngine(app);
        boolean ours = engine.owner() == OWNER;
        if (pick == null) {
            if (!ours) return false;
            boolean was = engine.isPending();
            if (!engine.discard()) {
                Logger.logError(LOG_TAG, "Putting the wallpaper back failed");
                return false;
            }
            engine.setOwner(null);
            return was;
        }
        File picture = PHONE.equals(pick) ? PendingWallpaper.PHONE : TrmxWallpapers.portrait(app, pick);
        if (picture == null) return false;
        if (ours && picture.equals(engine.candidate())) return false;
        // Another visit's try is not the flow's to stand on.
        if (!ours && !engine.discard()) return false;
        String error = engine.show(picture, picture == PendingWallpaper.PHONE ? null : picture);
        if (error != null) {
            Logger.logError(LOG_TAG, "Trying the wallpaper failed: " + error);
            return false;
        }
        engine.setOwner(OWNER);
        // Ready before the screen turns, where it is asked for on the main thread.
        if (picture != PendingWallpaper.PHONE) TrmxWallpapers.landscape(app, pick);
        return true;
    }

    @WorkerThread
    @NonNull
    private static Now readNow(@NonNull Context app) {
        HomeWallpaper.Now now = HomeWallpaper.of(app).now();
        boolean moves = now.kind == HomeWallpaper.Kind.VIDEO || now.kind == HomeWallpaper.Kind.SHADER;
        boolean photo = !moves && now.kind != HomeWallpaper.Kind.FOREIGN && now.picture != null;
        if (!photo) return new Now(null, moves, false, null);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        return new Now(TrmxWallpapers.of(app, now.picture), true, prefs != null && !prefs.isWallpaperAppOnly(),
            WallpaperThumbs.decodeSampled(now.picture, THUMB_WIDTH_PX, THUMB_HEIGHT_PX));
    }

    @NonNull
    private static WallpaperMotion motion(@NonNull Context app) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        return prefs == null ? WallpaperMotion.photo() : ShaderStore.readMotion(prefs.getSharedPreferences());
    }
}
