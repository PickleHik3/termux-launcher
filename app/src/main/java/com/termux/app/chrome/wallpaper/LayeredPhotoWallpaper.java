package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.CompositionSink;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.WallpaperBlurCache;
import com.termux.app.wall.LayeredGlassFrame;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.page.PageKind;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;
import com.termux.app.wall.WallPages;
import com.termux.app.wall.WallPagesStore;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * The active Layered photo: which one the wallpaper is drawn from, and the pictures the wallpaper's
 * own view needs to draw it (ADR 0044, ticket #469).
 *
 * <p>A Layered photo is a photo wallpaper. Applying one frames its photo with the canvas's default
 * framing, margins for the layers included ({@link WallCanvas#defaultFraming}), cuts the stored
 * picture from the photo accordingly with its home view record, and sets it through the ordinary
 * photo path, so the system wallpaper, the stored frame, glass and parallax all work as for any
 * photo; then it records its id under {@link TERMUX_APP#KEY_WALLPAPER_LAYERED_PHOTO}. On the home
 * view the layers add up to exactly that photo, so nothing but the plain frame is drawn; the layers
 * are drawn while the layer policy ({@link LayeredPhotoLayers}) puts them off their rest.</p>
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

    /**
     * What re-cutting glass's shared frame needs from the activity (ticket 473): the frame, whether
     * the row rests, and a main-thread clock. {@link #glassHost} builds it from a handler.
     */
    public interface GlassHost {
        /** The shared frame glass samples; null while there is none. */
        @Nullable CompositionSink glassFrame();

        /** True while the row stands exactly on a page and nothing moves it. */
        boolean rowAtRest();

        /** Runs {@code check} on the main thread after {@code delayMs}. */
        void postDelayed(@NonNull Runnable check, long delayMs);

        /** Forgets {@code check} if it has not run. */
        void cancel(@NonNull Runnable check);

        /** Uptime, ms. */
        long uptimeMs();
    }

    /** A {@link GlassHost} on {@code main}'s looper. */
    @NonNull
    public static GlassHost glassHost(@NonNull android.os.Handler main,
                                      @NonNull java.util.function.Supplier<CompositionSink> frame,
                                      @NonNull java.util.function.BooleanSupplier rowAtRest) {
        return new GlassHost() {
            @Nullable @Override public CompositionSink glassFrame() {
                return frame.get();
            }

            @Override public boolean rowAtRest() {
                return rowAtRest.getAsBoolean();
            }

            @Override public void postDelayed(@NonNull Runnable check, long delayMs) {
                main.postDelayed(check, delayMs);
            }

            @Override public void cancel(@NonNull Runnable check) {
                main.removeCallbacks(check);
            }

            @Override public long uptimeMs() {
                return android.os.SystemClock.uptimeMillis();
            }
        };
    }

    /**
     * How long the pan must stand still before the row is asked whether it rests. Not a tuning of
     * when glass changes: the row's own state decides; this only keeps the question off the
     * frames of a slide, which move the pan every frame.
     */
    @VisibleForTesting
    static final long REST_CHECK_QUIET_MS = 120L;

    /** Makes the pictures; {@link LayeredPhotoPictures#load} outside tests. */
    @VisibleForTesting
    interface Loader {
        @NonNull
        LayeredPhotoPictures.Load load(@NonNull String id, @NonNull File dir,
                                       @NonNull LayeredPhotoPictures.Placement placement,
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
        File framed = new File(app.getCacheDir(), FRAMED_FILE);
        String error;
        try {
            int[] portrait = ManagedWallpaper.portraitSize(app);
            if (!frame(photo, framed, portrait[0], portrait[1], pageLeftOfHomeOne(app),
                new File(dir, HOME_VIEW_NAME))) {
                return "stage_failed";
            }
            error = setter.set(app, framed);
        } finally {
            framed.delete();
            WallCanvasRecord.fileFor(framed).delete();
        }
        if (error != null) return error;
        SharedPreferences prefs = preferences.getSharedPreferences();
        if (ShaderStore.readMotion(prefs).moves()) {
            ShaderStore.apply(app, prefs, WallpaperMotion.photo());
        }
        remember(prefs, dir.getName());
        // Applied again after the making screen changed its front: the held pictures are stale.
        sRevision++;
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
     * The name the user's framing is kept under in a Layered photo's folder: its home view record
     * ({@link WallCanvasRecord#fileFor}) names the home view in the folder's photo's pixels. A
     * folder without one (made from the shell) is framed by the canvas's default.
     */
    public static final String HOME_VIEW_NAME = "home";

    /**
     * Keeps the framing written beside {@code framedPhoto} (the framing step's whole photo) as the
     * home view of the Layered photo in {@code dir}; the folder is made when missing. Any thread.
     */
    public static boolean keepHomeView(@NonNull File framedPhoto, @NonNull File dir) {
        if (!WallCanvasRecord.fileFor(framedPhoto).isFile()) return false;
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        WallCanvasRecord.carry(framedPhoto, new File(dir, HOME_VIEW_NAME));
        return WallCanvasRecord.fileFor(new File(dir, HOME_VIEW_NAME)).isFile();
    }

    /** Counts applies, so the same id applied again (its layers changed) loads its pictures again. */
    private static volatile int sRevision;

    /** Where the framed picture is cut to before it is set; removed once set. */
    @VisibleForTesting
    static final String FRAMED_FILE = "layered-framed.png";

    /**
     * Cuts {@code to} from the photo with the canvas's default framing for a screen
     * {@code screenWidth} x {@code screenHeight}: the home view, the standard reach to the right,
     * a quarter screen to the left when a page sits left of Home page 1, and the layer policy's
     * margins for that reach. The picture is scaled so the home view is the screen's height (never
     * up), and its home view record, with its rectangle in the photo, is written beside it.
     * Blocking; never on the main thread.
     *
     * @return false when the photo could not be read or the picture written
     */
    @VisibleForTesting
    @WorkerThread
    static boolean frame(@NonNull File photo, @NonNull File to, int screenWidth, int screenHeight,
                         boolean pageLeftOfHome) {
        return frame(photo, to, screenWidth, screenHeight, pageLeftOfHome, null);
    }

    /**
     * As {@link #frame(File, File, int, int, boolean)}, but around the home view the user framed
     * when {@code homeView}'s record fits the photo ({@link #HOME_VIEW_NAME}): the canvas is that
     * home view grown by the same reach and margins, as far as the photo goes
     * ({@link WallFraming#canvasAroundHomeInto}).
     */
    @VisibleForTesting
    @WorkerThread
    static boolean frame(@NonNull File photo, @NonNull File to, int screenWidth, int screenHeight,
                         boolean pageLeftOfHome, @Nullable File homeView) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), bounds);
        int photoWidth = bounds.outWidth;
        int photoHeight = bounds.outHeight;
        if (photoWidth <= 0 || photoHeight <= 0 || screenWidth <= 0 || screenHeight <= 0) {
            return false;
        }
        float reachLeft = pageLeftOfHome ? WallCanvas.STANDARD_REACH_LEFT : 0f;
        float reachRight = WallCanvas.STANDARD_REACH_RIGHT;
        float[] margins = new float[4];
        LayeredPhotoLayers.marginsInto(reachLeft, reachRight, margins);
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvasRecord framedHome = homeView == null ? null
            : WallCanvasRecord.read(homeView, photoWidth, photoHeight);
        if (framedHome != null && framedHome.home[WallCanvas.RIGHT] > framedHome.home[WallCanvas.LEFT]
            && framedHome.home[WallCanvas.BOTTOM] > framedHome.home[WallCanvas.TOP]) {
            System.arraycopy(framedHome.home, 0, home, 0, 4);
            WallFraming.canvasAroundHomeInto(home, photoWidth, photoHeight, screenWidth, screenHeight,
                reachLeft, reachRight, margins, canvas);
        } else {
            WallCanvas.defaultFraming(photoWidth, photoHeight, screenWidth, screenHeight, reachLeft,
                reachRight, margins, canvas, home);
        }
        int canvasWidth = canvas[WallCanvas.RIGHT] - canvas[WallCanvas.LEFT];
        int canvasHeight = canvas[WallCanvas.BOTTOM] - canvas[WallCanvas.TOP];
        int homeHeight = home[WallCanvas.BOTTOM] - home[WallCanvas.TOP];
        if (canvasWidth <= 0 || canvasHeight <= 0 || homeHeight <= 0) return false;
        float scale = Math.min(1f, (float) screenHeight / homeHeight);
        int width = Math.max(1, Math.round(canvasWidth * scale));
        int height = Math.max(1, Math.round(canvasHeight * scale));
        int sample = 1;
        while (scale * sample * 2f <= 1f) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded = null;
        Bitmap cut = null;
        try {
            decoded = BitmapFactory.decodeFile(photo.getPath(), options);
            if (decoded == null) return false;
            cut = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Matrix matrix = new Matrix();
            matrix.setScale((float) photoWidth / decoded.getWidth() * scale,
                (float) photoHeight / decoded.getHeight() * scale);
            matrix.postTranslate(-canvas[WallCanvas.LEFT] * scale, -canvas[WallCanvas.TOP] * scale);
            new Canvas(cut).drawBitmap(decoded, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
            decoded.recycle();
            decoded = null;
            try (FileOutputStream out = new FileOutputStream(to, false)) {
                if (!cut.compress(Bitmap.CompressFormat.PNG, 100, out)) return false;
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to frame the Layered photo", e);
            return false;
        } finally {
            if (decoded != null) decoded.recycle();
            if (cut != null) cut.recycle();
        }
        int[] homeInPicture = {
            clamp(Math.round((home[WallCanvas.LEFT] - canvas[WallCanvas.LEFT]) * scale), width),
            clamp(Math.round((home[WallCanvas.TOP] - canvas[WallCanvas.TOP]) * scale), height),
            clamp(Math.round((home[WallCanvas.RIGHT] - canvas[WallCanvas.LEFT]) * scale), width),
            clamp(Math.round((home[WallCanvas.BOTTOM] - canvas[WallCanvas.TOP]) * scale), height)};
        return WallCanvasRecord.write(to, new WallCanvasRecord(width, height, homeInPicture,
            photoWidth, photoHeight, canvas));
    }

    private static int clamp(int value, int high) {
        return Math.max(0, Math.min(high, value));
    }

    /**
     * Whether a page sits left of Home page 1 on the wallpaper's row now: Home page 1 is not the
     * first stop of the wall's pages (v1's Assistant page, a Display page or the Terminal placed
     * before it).
     */
    @WorkerThread
    static boolean pageLeftOfHomeOne(@NonNull Context app) {
        try {
            WallPages pages = WallPagesStore.open(app).current();
            java.util.List<WallPages.Page> homes = pages.homePages();
            if (homes.isEmpty()) return false;
            return pages.indexOf(WallPages.Stop.of(homes.get(0).id), 1) > 0;
        } catch (RuntimeException e) {
            return false;
        }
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
    @Nullable private LayeredPhotoPictures.Placement mWantPlacement;
    /** True once a load for {@code mWant*} has finished, made or not: it is not tried again. */
    private boolean mSettled;
    /** {@link #sRevision} when the held or pending pictures were asked for. */
    private int mWantRevision;
    private int mGeneration;
    private boolean mAnimationsOn = true;

    // ---- Glass's shared frame (ticket 473): main thread, but for mComposePictures ----
    @Nullable private GlassHost mGlass;
    /** The composed frame last asked of glass at rest; {@link LayeredGlassFrame#FLAT} at first. */
    private long mToldKey = LayeredGlassFrame.FLAT;
    /** True from the first frame the layers leave the told rest until the row rests again. */
    private boolean mGlassMoving;
    private long mLastMovedMs;
    private boolean mRestCheckPosted;
    @NonNull private final Runnable mRestCheck = this::checkRest;
    /** The pictures the worker composes from; null once they are let go. */
    @Nullable private volatile LayeredPhotoPictures mComposePictures;
    /** Draws the held pictures onto glass's capture, on the blur worker. Made once. */
    @NonNull private final WallpaperBlurCache.Composer mComposer = (frame, frameRect, key) -> {
        LayeredPhotoPictures pictures = mComposePictures;
        return pictures == null ? null
            : LayeredFrameComposer.compose(frame, frameRect, pictures, key);
    };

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
     * @param placement       where the wallpaper frame comes from; null while the stored
     *                        picture's size is unknown
     * @param animationsOn    false when the system's animations are off: the layers then rest
     */
    @MainThread
    public void sync(@Nullable SharedPreferences prefs, boolean managedOnScreen,
                     @Nullable LayeredPhotoPictures.Placement placement, boolean animationsOn) {
        mPrefs = prefs;
        mAnimationsOn = animationsOn;
        String id = activeId(prefs);
        if (!id.isEmpty() && prefs != null
            && ShaderStore.readMotion(prefs).kind != WallpaperMotion.Kind.PHOTO) {
            // A video or a shader is the wallpaper: the id meant nothing from then on.
            forget(prefs);
            id = "";
        }
        if (id.isEmpty() || !managedOnScreen || placement == null || placement.frameWidth <= 0
            || placement.frameHeight <= 0 || placement.pictureWidth <= 0
            || placement.pictureHeight <= 0) {
            release();
            return;
        }
        int revision = sRevision;
        if (id.equals(mWantId) && placement.equals(mWantPlacement) && revision == mWantRevision) return;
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
        mWantPlacement = placement;
        mWantRevision = revision;
        mSettled = false;
        final int generation = mGeneration;
        final String loadId = id;
        final long budget = mStore.budgetBytes();
        try {
            mWorker.execute(() -> {
                LayeredPhotoPictures.Load load;
                try {
                    load = mLoader.load(loadId, dir, placement, budget);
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
        mComposePictures = null;
        if (!mStore.offer(load.pictures)) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " drawn plain: over budget");
            return;
        }
        mComposePictures = load.pictures;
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
        mWantPlacement = null;
        mSettled = false;
        LayeredPhotoLayers.writeRest(mOffsets);
        mComposePictures = null;
        backToFlatGlass();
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
     * {@code backdrop}: called from the one place the pan is computed, on every frame it moves,
     * and when the pictures land. Does nothing while no pictures are held, so a plain photo costs
     * one null check. Allocates nothing.
     *
     * @param panPx   the wallpaper's pan now, zero on the home view
     * @param kind    the page in front
     * @param extents how far the wallpaper frame reaches past the screen on each side
     *                ({@link WallCanvas#frameExtentsInto}); the layers are held to it
     */
    @MainThread
    public void place(@Nullable WallpaperBackdropView backdrop, float panPx,
                      @Nullable PageKind kind, int screenWidthPx, int screenHeightPx,
                      @NonNull int[] extents) {
        if (backdrop == null || mStore.held() == null) return;
        // Tilt and the unlock entrance are later tickets: no tilt, the entrance finished.
        LayeredPhotoLayers.answerInto(panPx, kind, 0f, 0f, 1f, mAnimationsOn,
            screenWidthPx, screenHeightPx, mOffsets);
        LayeredPhotoLayers.holdInto(mOffsets, extents[WallCanvas.LEFT] + panPx,
            extents[WallCanvas.TOP], extents[WallCanvas.RIGHT] - panPx,
            extents[WallCanvas.BOTTOM]);
        backdrop.setLayerOffsets(mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_X],
            mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_Y],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_X],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_Y]);
        noteGlassPlacement();
    }

    // ---- Glass's shared frame ------------------------------------------------------------------

    /**
     * Re-cuts glass's shared frame where the layers part (ticket 473), through {@code host}; null
     * stops it. The composed picture is named from {@link #mOffsets}, the very answer the
     * wallpaper's own view was handed, so glass and the view agree on where the subject stands.
     */
    @MainThread
    public void setGlassHost(@Nullable GlassHost host) {
        if (mGlass == host) return;
        backToFlatGlass();
        mGlass = host;
    }

    /**
     * Per frame the layers are placed: the first that leaves the rest glass was last told about
     * holds glass's frame, and every one pushes the rest check back. Allocates nothing.
     */
    private void noteGlassPlacement() {
        GlassHost host = mGlass;
        if (host == null) return;
        if (!mGlassMoving) {
            if (LayeredGlassFrame.keyFor(mOffsets, mAnimationsOn) == mToldKey) return;
            mGlassMoving = true;
            CompositionSink sink = host.glassFrame();
            if (sink != null) sink.holdComposition();
        }
        mLastMovedMs = host.uptimeMs();
        if (!mRestCheckPosted) {
            mRestCheckPosted = true;
            host.postDelayed(mRestCheck, REST_CHECK_QUIET_MS);
        }
    }

    /**
     * The pan has stood still: if the row rests, glass is told which composed frame this rest
     * wants. If it does not (a finger holds the page), the next placement looks again.
     */
    @VisibleForTesting
    void checkRest() {
        mRestCheckPosted = false;
        GlassHost host = mGlass;
        if (host == null || !mGlassMoving) return;
        long quietMs = host.uptimeMs() - mLastMovedMs;
        if (quietMs < REST_CHECK_QUIET_MS) {
            mRestCheckPosted = true;
            host.postDelayed(mRestCheck, REST_CHECK_QUIET_MS - quietMs);
            return;
        }
        if (!host.rowAtRest()) return;
        mGlassMoving = false;
        long key = mStore.held() == null ? LayeredGlassFrame.FLAT
            : LayeredGlassFrame.keyFor(mOffsets, mAnimationsOn);
        mToldKey = key;
        CompositionSink sink = host.glassFrame();
        if (sink != null) sink.wantComposition(key, key == LayeredGlassFrame.FLAT ? null : mComposer);
    }

    /** Glass goes back to the photo's frames; nothing when it already samples them. */
    private void backToFlatGlass() {
        GlassHost host = mGlass;
        if (host == null) return;
        if (mRestCheckPosted) {
            mRestCheckPosted = false;
            host.cancel(mRestCheck);
        }
        if (!mGlassMoving && mToldKey == LayeredGlassFrame.FLAT) return;
        mGlassMoving = false;
        mToldKey = LayeredGlassFrame.FLAT;
        CompositionSink sink = host.glassFrame();
        if (sink != null) sink.wantComposition(LayeredGlassFrame.FLAT, null);
    }

    /** The composed frame last asked of glass. For tests. */
    @VisibleForTesting
    long toldGlassKey() {
        return mToldKey;
    }

    /** The policy's last answer, in {@link LayeredPhotoLayers#answerInto}'s slots. For tests. */
    @VisibleForTesting
    @NonNull
    float[] offsets() {
        return mOffsets;
    }
}
