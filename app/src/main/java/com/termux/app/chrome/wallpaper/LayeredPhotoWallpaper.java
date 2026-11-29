package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.page.PageKind;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallParallax;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * The active Layered photo: which one the wallpaper is drawn from, and the pictures the wallpaper's
 * own view needs to draw it (ADR 0044, ticket #469).
 *
 * <p>A Layered photo is a photo wallpaper. Applying one sets its photo as the managed wallpaper
 * through the ordinary photo path, so the system wallpaper, the stored frame, glass and parallax
 * all work as for any photo, and then records its id under
 * {@link TERMUX_APP#KEY_WALLPAPER_LAYERED_PHOTO}. At rest the two layers add up to exactly that
 * photo, so nothing but the plain frame is drawn; the layers are drawn only while the layer
 * policy ({@link LayeredPhotoLayers}) puts them off their rest.</p>
 *
 * <p>The id is cleared by every other way a wallpaper is set: a managed set or an app-only picture
 * ({@link ManagedWallpaper}), a video or a shader ({@link ShaderStore#apply}), and here when the
 * wallpaper is no longer a photo or the Layered photo's files are gone. A wallpaper set from
 * outside the launcher stops the layers while it is on screen (the frame is then not ours), and
 * the next wallpaper the launcher sets clears the id.</p>
 *
 * <p>The pictures live in a {@link LayeredPhotoPictureStore} with an explicit budget, made on a
 * worker. Anything that keeps them from being made leaves the plain photo, never a missing
 * wallpaper, and nothing waits on them.</p>
 */
public final class LayeredPhotoWallpaper {

    private static final String LOG_TAG = "LayeredPhotoWallpaper";

    /** Told on the main thread whenever {@link #pictures()} changes. */
    public interface Listener {
        void onPicturesChanged();
    }

    /** Makes the pictures; {@link LayeredPhotoPictures#load} outside tests. */
    @VisibleForTesting
    interface Loader {
        @NonNull
        LayeredPhotoPictures.Load load(@NonNull String id, @NonNull File dir, int frameWidth,
                                       int frameHeight, int photoWidth, int photoHeight,
                                       long budgetBytes);
    }

    // ---- The stored id: any thread ---------------------------------------------------------------

    /** The active Layered photo's id, or empty. */
    @NonNull
    public static String activeId(@Nullable SharedPreferences prefs) {
        if (prefs == null) return "";
        String id = prefs.getString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_LAYERED_PHOTO);
        return id == null ? "" : id.trim();
    }

    /** Records {@code id} as the active Layered photo. Only {@link #applyNow} calls it outside tests. */
    @VisibleForTesting
    static void remember(@NonNull SharedPreferences prefs, @NonNull String id) {
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, id).apply();
    }

    /** No Layered photo is active any more. Every other way of setting a wallpaper calls this. */
    public static void forget(@Nullable SharedPreferences prefs) {
        if (prefs == null || !prefs.contains(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO)) return;
        prefs.edit().remove(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO).apply();
    }

    /**
     * Makes the made Layered photo {@code id} the wallpaper: its photo goes through the picker's
     * own photo path (to the phone's home screen too when "Also set as phone wallpaper" is on,
     * else to the launcher only), the wallpaper becomes a photo if it was moving, and the id is
     * recorded last. Blocking; never on the main thread. The caller tells the launcher a home
     * wallpaper landed, as after any photo set.
     *
     * @return null on success, else {@code bad_request}, {@code not_found}, {@code not_made},
     *         {@code stage_failed} or {@code wallpaper_failed}
     */
    @WorkerThread
    @Nullable
    public static String applyNow(@NonNull Context context, @NonNull String id) {
        return applyNow(context, id, (app, photo) -> WallpaperSlots.alsoSetPhone(app)
            ? WallpaperSlots.applyPhotoNow(app, photo, ManagedWallpaper.FLAGS_HOME, true, null)
            : WallpaperSlots.applyAppOnlyNow(app, photo));
    }

    /** Sets a photo as the wallpaper the way the picker does; null on success, else its error. */
    @VisibleForTesting
    interface PhotoSetter {
        @Nullable
        String set(@NonNull Context app, @NonNull File photo);
    }

    @VisibleForTesting
    @WorkerThread
    @Nullable
    static String applyNow(@NonNull Context context, @NonNull String id, @NonNull PhotoSetter setter) {
        Context app = context.getApplicationContext();
        File dir;
        try {
            dir = LayeredStore.dir(app, id.trim());
        } catch (IllegalArgumentException e) {
            return "bad_request";
        }
        if (!dir.isDirectory()) return "not_found";
        File photo = LayeredStore.photoIn(dir);
        if (!LayeredStore.isMade(dir) || photo == null) return "not_made";
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        if (preferences == null) return "wallpaper_failed";
        String error = setter.set(app, photo);
        if (error != null) return error;
        SharedPreferences prefs = preferences.getSharedPreferences();
        if (ShaderStore.readMotion(prefs).moves()) {
            ShaderStore.apply(app, prefs, WallpaperMotion.photo());
        }
        remember(prefs, dir.getName());
        Logger.logInfo(LOG_TAG, "Home slot: Layered photo " + dir.getName());
        return null;
    }

    /** The wallpaper stays the same photo, drawn plain: no Layered photo is active. */
    public static void clearNow(@NonNull Context context) {
        TermuxAppSharedPreferences preferences =
            TermuxAppSharedPreferences.build(context.getApplicationContext(), false);
        if (preferences != null) forget(preferences.getSharedPreferences());
    }

    /**
     * The pan at rest on the page in front: where {@link WallParallax#offsetPx} puts the picture
     * when the row stands still on {@code restRowIndex}. The layer policy reads the distance from
     * this to the live pan as how far the row is from rest.
     */
    public static float restPanPx(int restRowIndex, int rowCount, int sparePx) {
        return WallParallax.offsetPx(restRowIndex, rowCount, sparePx);
    }

    // ---- The pictures: main thread -------------------------------------------------------------

    @NonNull private final File mFilesDir;
    @NonNull private final Executor mWorker;
    @NonNull private final Executor mMainThread;
    @NonNull private final Listener mListener;
    @NonNull private final Loader mLoader;
    @NonNull private final LayeredPhotoPictureStore mStore;
    /** The policy's last answer, written in place on every frame a slide pans the wallpaper. */
    @NonNull private final float[] mOffsets = new float[LayeredPhotoLayers.OUT_SIZE];

    @Nullable private SharedPreferences mPrefs;
    /** What the held or pending pictures are for; empty id while there are none. */
    @NonNull private String mWantId = "";
    private int mWantFrameWidth, mWantFrameHeight, mWantPhotoWidth, mWantPhotoHeight;
    /** True once a load for {@code mWant*} has finished, made or not: it is not tried again. */
    private boolean mSettled;
    private int mGeneration;
    private boolean mAnimationsOn = true;

    public LayeredPhotoWallpaper(@NonNull File filesDir, @NonNull Executor worker,
                                 @NonNull Executor mainThread, @NonNull Listener listener) {
        this(filesDir, worker, mainThread, listener, LayeredPhotoPictures::load,
            new LayeredPhotoPictureStore());
    }

    @VisibleForTesting
    LayeredPhotoWallpaper(@NonNull File filesDir, @NonNull Executor worker,
                          @NonNull Executor mainThread, @NonNull Listener listener,
                          @NonNull Loader loader, @NonNull LayeredPhotoPictureStore store) {
        mFilesDir = filesDir;
        mWorker = worker;
        mMainThread = mainThread;
        mListener = listener;
        mLoader = loader;
        mStore = store;
        LayeredPhotoLayers.writeRest(mOffsets);
    }

    /** The pictures to draw, or null: the wallpaper is then the plain photo. */
    @Nullable
    @MainThread
    public LayeredPhotoPictures pictures() {
        return mStore.held();
    }

    /** The bytes the held pictures take now. */
    public long heldBytes() {
        return mStore.heldBytes();
    }

    /**
     * Brings the pictures in line with the wallpaper as it is now; called wherever the wallpaper
     * can have changed (each pass that dresses the wallpaper's own view), cheap when nothing did.
     *
     * @param prefs           the app's preferences; null reads as no Layered photo
     * @param managedOnScreen whether the frame is cut from the managed picture
     * @param frameWidth      the wallpaper frame's size (the capture rect)
     * @param frameHeight     likewise
     * @param photoWidth      the managed picture's size; 0 while unknown
     * @param photoHeight     likewise
     * @param animationsOn    false when the system's animations are off: the layers then rest
     */
    @MainThread
    public void sync(@Nullable SharedPreferences prefs, boolean managedOnScreen, int frameWidth,
                     int frameHeight, int photoWidth, int photoHeight, boolean animationsOn) {
        mPrefs = prefs;
        mAnimationsOn = animationsOn;
        String id = activeId(prefs);
        if (!id.isEmpty() && prefs != null
            && ShaderStore.readMotion(prefs).kind != WallpaperMotion.Kind.PHOTO) {
            // A video or a shader is the wallpaper: the id meant nothing from then on.
            forget(prefs);
            id = "";
        }
        if (id.isEmpty() || !managedOnScreen || frameWidth <= 0 || frameHeight <= 0
            || photoWidth <= 0 || photoHeight <= 0) {
            release();
            return;
        }
        if (id.equals(mWantId) && frameWidth == mWantFrameWidth && frameHeight == mWantFrameHeight
            && photoWidth == mWantPhotoWidth && photoHeight == mWantPhotoHeight) {
            return;
        }
        File dir;
        try {
            dir = LayeredStore.dirIn(LayeredStore.rootIn(mFilesDir), id);
        } catch (IllegalArgumentException e) {
            forget(prefs);
            release();
            return;
        }
        release();
        mWantId = id;
        mWantFrameWidth = frameWidth;
        mWantFrameHeight = frameHeight;
        mWantPhotoWidth = photoWidth;
        mWantPhotoHeight = photoHeight;
        mSettled = false;
        final int generation = mGeneration;
        final String loadId = id;
        final long budget = mStore.budgetBytes();
        try {
            mWorker.execute(() -> {
                LayeredPhotoPictures.Load load;
                try {
                    load = mLoader.load(loadId, dir, frameWidth, frameHeight, photoWidth,
                        photoHeight, budget);
                } catch (RuntimeException | OutOfMemoryError failed) {
                    load = new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.FAILED, null);
                }
                final LayeredPhotoPictures.Load landed = load;
                mMainThread.execute(() -> onLoaded(generation, landed));
            });
        } catch (RejectedExecutionException e) {
            mSettled = true;
        }
    }

    @MainThread
    private void onLoaded(int generation, @NonNull LayeredPhotoPictures.Load load) {
        if (generation != mGeneration) {
            if (load.pictures != null) load.pictures.recycle();
            return;
        }
        mSettled = true;
        if (load.status == LayeredPhotoPictures.Status.MISSING) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " is gone; the photo stays");
            forget(mPrefs);
            return;
        }
        if (load.pictures == null) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " drawn plain: " + load.status);
            return;
        }
        if (!mStore.offer(load.pictures)) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " drawn plain: over budget");
            return;
        }
        mListener.onPicturesChanged();
    }

    /**
     * Lets go of the pictures and any load in flight. The listener is told first, so the view
     * stops drawing them before their pixels go.
     */
    @MainThread
    public void release() {
        mGeneration++;
        mWantId = "";
        mWantFrameWidth = mWantFrameHeight = mWantPhotoWidth = mWantPhotoHeight = 0;
        mSettled = false;
        LayeredPhotoLayers.writeRest(mOffsets);
        LayeredPhotoPictures held = mStore.take();
        if (held == null) return;
        mListener.onPicturesChanged();
        held.recycle();
    }

    /** {@link #release}, and the worker stops: the owner is going away. */
    @MainThread
    public void shutdown() {
        release();
        if (mWorker instanceof java.util.concurrent.ExecutorService) {
            ((java.util.concurrent.ExecutorService) mWorker).shutdown();
        }
    }

    /** True once the pictures asked for have landed or been refused; false while one is loading. */
    @VisibleForTesting
    boolean settled() {
        return mSettled;
    }

    /**
     * Places the layers for one frame of the wallpaper's pan and hands the answer to
     * {@code backdrop}: called from the one place the pan is computed, on every frame it moves.
     * Does nothing while no pictures are held, so a plain photo costs one null check. Allocates
     * nothing.
     *
     * @param panPx     the wallpaper's pan now
     * @param restPanPx {@link #restPanPx} for the page in front
     * @param kind      the page in front
     */
    @MainThread
    public void place(@Nullable WallpaperBackdropView backdrop, float panPx, float restPanPx,
                      @Nullable PageKind kind, int screenWidthPx, int screenHeightPx) {
        if (backdrop == null || mStore.held() == null) return;
        // Tilt and the unlock entrance are later tickets: no tilt, the entrance finished.
        LayeredPhotoLayers.answerInto(panPx, restPanPx, kind, 0f, 0f, 1f, mAnimationsOn,
            screenWidthPx, screenHeightPx, mOffsets);
        backdrop.setLayerOffsets(mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_X],
            mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_Y],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_X],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_Y]);
    }

    /** The policy's last answer, in {@link LayeredPhotoLayers#answerInto}'s slots. For tests. */
    @VisibleForTesting
    @NonNull
    float[] offsets() {
        return mOffsets;
    }
}
