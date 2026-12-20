package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.RectF;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.CompositionSink;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.WallpaperBlurCache;
import com.termux.app.wall.BehindBox;
import com.termux.app.wall.LayeredEntranceRule;
import com.termux.app.wall.LayeredGlassFrame;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.page.PageKind;
import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.LayeredPhotoLayers;
import com.termux.app.wall.LayeredTiltMotion;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;
import com.termux.app.wall.WallPages;
import com.termux.app.wall.WallPagesStore;
import com.termux.app.wall.WallpaperTiltRule;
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

    /** Makes the pictures with edit mode's front in place of the stored mask. */
    @VisibleForTesting
    interface FrontLoader {
        @NonNull
        LayeredPhotoPictures.Load load(@NonNull String id, @NonNull File dir,
                                       @NonNull LayeredPhotoPictures.Placement placement,
                                       long budgetBytes, @NonNull LayeredPhotoPictures.Front front);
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
        return applyNow(context, id, (app, photo, recentAs) -> {
            if (DepthLookStore.seeded(app).lock) {
                // The same flat photo on the lock screen too, through the managed path.
                return WallpaperSlots.applyPhotoNow(app, photo, ManagedWallpaper.FLAGS_BOTH, true,
                    TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO, HomeWallpaper.SetKind.LAYERED, recentAs);
            }
            return WallpaperSlots.alsoSetPhone(app)
                ? WallpaperSlots.applyPhotoNow(app, photo, ManagedWallpaper.FLAGS_HOME, true, null,
                    HomeWallpaper.SetKind.LAYERED, recentAs)
                : WallpaperSlots.applyAppOnlyNow(app, photo, HomeWallpaper.SetKind.LAYERED, recentAs);
        });
    }

    /**
     * Sets a photo as the wallpaper the way the picker does, keeping {@code recentAs} as the
     * recent photo in the picture's place; null on success, else its error.
     */
    @VisibleForTesting
    interface PhotoSetter {
        @Nullable
        String set(@NonNull Context app, @NonNull File photo, @NonNull WallpaperSlots.RecentAs recentAs);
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
        try {
            int[] portrait = ManagedWallpaper.portraitSize(app);
            if (!frame(photo, framed, portrait[0], portrait[1], pageLeftOfHomeOne(app),
                new File(dir, HOME_VIEW_NAME))) {
                return "stage_failed";
            }
            // From the set to the id, one wallpaper mutation: Home may read the cut as soon as it
            // lands, and a re-fit decided before the id is recorded would take it for a plain
            // photo (WallCanvasRefit decides under this lock).
            WallpaperMutationLock.lock();
            try {
                // Marked before the set: a removal of old ones running beside this set leaves it be.
                LayeredStore.markSet(dir);
                // The recent photos keep the photo the layers were made of, not the picture cut
                // from it for the set: one entry per wallpaper, the one whose layers come back when
                // Depth effects is turned on for it again, and no cut passing through the list to
                // push an older photo out.
                String error = setter.set(app, framed,
                    new WallpaperSlots.RecentAs(photo, new File(dir, HOME_VIEW_NAME)));
                if (error != null) return error;
                SharedPreferences prefs = preferences.getSharedPreferences();
                if (ShaderStore.readMotion(prefs).moves()) {
                    ShaderStore.apply(app, prefs, WallpaperMotion.photo());
                }
                remember(prefs, dir.getName());
            } finally {
                WallpaperMutationLock.unlock();
            }
        } finally {
            FramedPicture.delete(framed);
        }
        prune(app, java.util.Collections.<String>emptySet());
        // Applied again after Depth effects changed its front: the held pictures are stale.
        sRevision++;
        Logger.logInfo(LOG_TAG, "Home slot: Layered photo " + dir.getName());
        return null;
    }

    /**
     * How long a made Layered photo that was never set is kept: its make may still be set, from
     * its notice or by a script working with its id.
     */
    static final long UNSET_KEPT_MS = 24L * 60L * 60L * 1000L;

    /**
     * Removes the made Layered photos that can no longer come back, so the store holds a handful
     * and not every make there ever was (about 10 to 18 MB each). Kept: the wallpaper now, the
     * one Home's photo and each recent photo take back when Depth effects is turned on
     * ({@link LayeredStore#madeFromIn}), the ones saved shaders are built
     * on, {@code held} (what an open edit mode visit works with), and any written within
     * {@link #UNSET_KEPT_MS}. Nothing is removed while the recent photos cannot be listed. Run
     * when a Layered photo is set and before edit mode makes a new one, under the wallpaper
     * lock so no set changes the recents meanwhile. Blocking; never on the main thread.
     *
     * @return how many were removed
     */
    @WorkerThread
    public static int prune(@NonNull Context context, @NonNull java.util.Set<String> held) {
        Context app = context.getApplicationContext();
        WallpaperMutationLock.lock();
        try {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
            if (preferences == null) return 0;
            String active = activeId(preferences.getSharedPreferences());
            File root = LayeredStore.root(app);
            java.util.Set<String> keep = new java.util.HashSet<>(held);
            if (!active.isEmpty()) keep.add(active);
            RecentWallpapers recents = WallpaperSlots.recents(app);
            java.util.List<File> photos = new java.util.ArrayList<>(recents.list());
            // An index that lists nothing beside pictures it should list is not read: not now.
            if (photos.isEmpty() && holdsPictures(recents.directory())) return 0;
            File home = PhotoOriginals.of(app).current();
            if (home != null) photos.add(home);
            for (File photo : photos) {
                String id = LayeredStore.madeFromIn(root, photo, active);
                if (id != null) keep.add(id);
            }
            keep.addAll(com.termux.app.chrome.scene.ShaderLayeredLink.layeredIds(app));
            int removed = LayeredStore.pruneIn(root, keep, System.currentTimeMillis() - UNSET_KEPT_MS);
            if (removed > 0) Logger.logInfo(LOG_TAG, "Removed " + removed + " Layered photos that cannot come back");
            return removed;
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Removing old Layered photos failed", e);
            return 0;
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    private static boolean holdsPictures(@NonNull File dir) {
        String[] names = dir.list();
        if (names == null) return false;
        for (String name : names) {
            if (name.endsWith(".png")) return true;
        }
        return false;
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
    public static final String HOME_VIEW_NAME = LayeredStore.HOME_VIEW_FILE;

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
            // The layers' canvas keeps its own margins above and below and no stack reach: its
            // cut is the canvas around the home view, as a framed one is (canvasAroundHomeInto).
            WallCanvas.defaultFraming(photoWidth, photoHeight, screenWidth, screenHeight, reachLeft,
                reachRight, com.termux.app.chrome.HomeViewPolicy.reachBelow(
                com.termux.app.chrome.HomeViewPolicy.Kind.LAYERED_PHOTO, true), margins, canvas, home);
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
    /** Makes the pictures for edit mode's front ({@link #setPreviewFront}); {@link LayeredPhotoPictures#load} outside tests. */
    @NonNull private FrontLoader mFrontLoader = LayeredPhotoPictures::load;
    @NonNull private final LayeredPhotoPictureStore mStore;
    /** The policy's last answer, written in place on every frame a slide pans the wallpaper. */
    @NonNull private final float[] mOffsets = new float[LayeredPhotoLayers.OUT_SIZE];
    /** The same answer with no tilt: what glass's composed frame is named from (it ignores tilt). */
    @NonNull private final float[] mRestOffsets = new float[LayeredPhotoLayers.OUT_SIZE];

    // ---- Wallpaper tilt (ticket 474): main thread ----
    /** The saved switch of the active Layered photo; false with none. */
    private boolean mTiltOn;
    /** The phone has been still: the sensor is let go until a resume, a Home page or a touch. */
    private boolean mTiltStill;
    @Nullable private PageKind mKind;
    /** Where the parallax rig stands now, -1..1 each way: {@link #mMotion}'s position. */
    private float mTiltX;
    private float mTiltY;
    /** The rig's weight: follows the sensor's reading as a damped spring, stepped per frame while moving. */
    @NonNull private final LayeredTiltMotion mMotion = new LayeredTiltMotion();
    /** The parallax strength of the active Layered photo, 0..1 ({@link LayeredStore.Choices#parallax}). */
    private float mStrength = DepthLook.DEFAULT_STRENGTH;
    /**
     * Where the motion's frames come from: the window's frame pipeline once the activity hands it
     * over ({@link #pipelineFrames}), the main looper at the display's pace before that.
     */
    @NonNull private Frames mFrames = looperFrames();
    private boolean mFramePosted;
    /** The last stepped frame's time, ns; 0 when the motion was at rest before this frame. */
    private long mLastFrameNanos;
    @NonNull private final Runnable mMotionFrame = this::onMotionFrame;
    /** The last placement's inputs, so a sensor event places the layers again from them. */
    private float mPan;
    private int mScreenWidthPx;
    private int mScreenHeightPx;
    @Nullable private int[] mExtents;
    /** The sensor's owner; made when the switch is first on. Null in tests. */
    @Nullable private WallpaperTilt mTilt;
    @NonNull private final WallpaperTilt.Sink mTiltSink = new WallpaperTilt.Sink() {
        @Override public void onTilt(float x, float y) {
            // A reading that was on its way when Parallax was switched off, or the page changed,
            // moves nothing: the layers are going home.
            if (!mTiltOn || mKind != PageKind.HOME) return;
            // The reading is where the rig is pulled to; the motion carries the layers there.
            mMotion.setTarget(x, y);
            kickMotion();
        }

        @Override public void onStill() {
            mTiltStill = true;
            syncTilt();
        }

        @Override public void onRecheck() {
            syncTilt();
        }
    };

    @Nullable private SharedPreferences mPrefs;
    /** The last sync's inputs, so the preview's end can sync again from them ({@link #endPreviewNow}). */
    private boolean mSyncManaged;
    @Nullable private LayeredPhotoPictures.Placement mSyncPlacement;
    /** What the held or pending pictures are for; empty id while there are none. */
    @NonNull private String mWantId = "";
    /** The Layered photo the last sync found on screen, or empty; kept through {@link #release}. */
    @NonNull private String mSyncId = "";
    /** The Layered photo whose own load last found a widget behind its subject, or empty; kept through a release. */
    @NonNull private String mBehindOnId = "";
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
    /** What stands behind the subject as the worker composes it, and the picture of it glass has; null once let go. */
    @Nullable private volatile BehindScene mComposeBehind;
    @Nullable private volatile Picture mComposePicture;
    /** Holds the subject glass's composed frames are drawn with, prepared once per wallpaper. */
    @NonNull private final LayeredFrameComposer mFrameComposer = new LayeredFrameComposer();
    /** Draws the held pictures and the widget behind over glass's photo, on the blur worker. Made once. */
    @NonNull private final WallpaperBlurCache.Composer mComposer = (photo, frameRect, key) -> {
        LayeredPhotoPictures pictures = mComposePictures;
        BehindScene scene = LayeredGlassFrame.hasBehind(key) ? mComposeBehind : null;
        Picture picture = scene == null ? null : mComposePicture;
        RectF box = picture == null ? null : behindBoxIn(scene, photo.width(), photo.height());
        if (pictures == null && box == null) return null;
        return mFrameComposer.drawing(photo, frameRect, pictures, box == null ? null : picture, box, key);
    };

    // ---- The widget behind the subject (ADR 0064): main thread ----
    /** The app's context; null in tests. */
    @Nullable private final Context mContext;
    /** What stands behind the subject, placed, or null: nothing, or no Layered photo. */
    @Nullable private BehindScene mBehind;
    /** The view the pictures and the widget behind were last handed to ({@link #dress}). */
    @Nullable private WallpaperBackdropView mBackdrop;
    /** The launcher is in front: glass takes the widget's new pictures only then. */
    private boolean mInFront;
    private boolean mTickPosted;
    /** {@link LayeredGlassFrame#behindStamp} of the picture glass has; 0 with nothing behind. */
    private int mBehindStamp;
    /** Counts the pictures glass has taken of the widget behind: each names a new frame. */
    private int mBehindTaken;
    /** The widget's picture changed since glass took one: glass takes it at the next minute. */
    private boolean mBehindStale;
    /** Hosts and records the widget behind; null in tests and until the activity hands it over. */
    @Nullable private BehindLayer mStage;
    @Nullable private BehindLayer.Client mStageClient;
    @NonNull private final BehindLayer.Listener mPictureListener = this::onBehindPicture;
    /** Where edit mode's preview places its widget, made when the widget or the frame changes. */
    @Nullable private BehindScene mPreviewScene;
    @NonNull private final Runnable mRecutTick = this::onRecutTick;
    @VisibleForTesting
    @NonNull java.util.function.LongSupplier mWallClock = System::currentTimeMillis;

    public LayeredPhotoWallpaper(@NonNull Context context, @NonNull Executor worker,
                                 @NonNull Executor mainThread, @NonNull Listener listener) {
        this(context.getApplicationContext(), context.getFilesDir(), worker, mainThread, listener,
            LayeredPhotoPictures::load, LayeredPhotoPictureStore.forThisPhone(context));
    }

    @VisibleForTesting
    LayeredPhotoWallpaper(@NonNull File filesDir, @NonNull Executor worker,
                          @NonNull Executor mainThread, @NonNull Listener listener,
                          @NonNull Loader loader, @NonNull LayeredPhotoPictureStore store) {
        this(null, filesDir, worker, mainThread, listener, loader, store);
    }

    private LayeredPhotoWallpaper(@Nullable Context context, @NonNull File filesDir,
                                  @NonNull Executor worker, @NonNull Executor mainThread,
                                  @NonNull Listener listener, @NonNull Loader loader,
                                  @NonNull LayeredPhotoPictureStore store) {
        mContext = context;
        mFilesDir = filesDir;
        mWorker = worker;
        mMainThread = mainThread;
        mListener = listener;
        mLoader = loader;
        mStore = store;
        if (context != null) {
            mEntrance = entranceDriver();
            armColdStart();
            registerUnlock(context);
        }
        LayeredPhotoLayers.writeRest(mOffsets);
        LayeredPhotoLayers.writeRest(mRestOffsets);
    }

    /** Worker: the widget's box in a composed frame of {@code frame}'s size; null when it has none. */
    @Nullable
    private static RectF behindBoxIn(@NonNull BehindScene scene, int frameWidth, int frameHeight) {
        if (scene.frameWidth <= 0 || scene.frameHeight <= 0) return null;
        float[] box = new float[BehindBox.BOX_SIZE];
        scene.boxInto(0f, 0f, (float) frameWidth / scene.frameWidth,
            (float) frameHeight / scene.frameHeight, box);
        RectF out = new RectF(box[BehindBox.LEFT], box[BehindBox.TOP], box[BehindBox.RIGHT], box[BehindBox.BOTTOM]);
        return out.isEmpty() ? null : out;
    }

    /**
     * Hands over where the widget behind the subject is hosted and recorded: the activity's,
     * made once its window is up. Null lets it go.
     */
    @MainThread
    public void setBehindStage(@Nullable BehindLayer stage) {
        if (stage == mStage) return;
        if (mStage != null) {
            mStage.removeListener(mPictureListener);
            if (mStageClient != null) mStage.drop(mStageClient);
        }
        mStage = stage;
        mStageClient = stage == null ? null : stage.client();
        if (stage != null) stage.addListener(mPictureListener);
        showBehind();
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
        mSyncManaged = managedOnScreen;
        mSyncPlacement = placement;
        boolean animationsChanged = mAnimationsOn != animationsOn;
        mAnimationsOn = animationsOn;
        if (animationsChanged) syncTilt();
        String preview = mPreview;
        String id = preview != null ? preview : activeId(prefs);
        if (preview == null && !id.isEmpty() && prefs != null
            && ShaderStore.readMotion(prefs).kind != WallpaperMotion.Kind.PHOTO) {
            // A video or a shader is the wallpaper: the id meant nothing from then on.
            forget(prefs);
            id = "";
        }
        mSyncId = managedOnScreen ? id : "";
        if (id.isEmpty() || !managedOnScreen || placement == null || placement.frameWidth <= 0
            || placement.frameHeight <= 0 || placement.pictureWidth <= 0
            || placement.pictureHeight <= 0) {
            leave();
            return;
        }
        int revision = sRevision;
        if (id.equals(mWantId) && placement.equals(mWantPlacement) && revision == mWantRevision
            && (preview != null) == mWantPreview) {
            return;
        }
        File dir;
        try {
            dir = LayeredStore.dirIn(LayeredStore.rootIn(mFilesDir), id);
        } catch (IllegalArgumentException e) {
            if (preview == null) forget(prefs);
            leave();
            return;
        }
        release();
        mWantPreview = preview != null;
        mWantId = id;
        mWantPlacement = placement;
        mWantRevision = revision;
        mSettled = false;
        final int generation = mGeneration;
        final int frontRevision = mFrontRevision;
        final String loadId = id;
        final long budget = mStore.budgetBytes();
        final boolean wantPreview = mWantPreview;
        final LayeredPhotoPictures.Front front = wantPreview ? mPreviewFront : null;
        final FrontLoader frontLoader = mFrontLoader;
        final SharedPreferences lookPrefs = prefs;
        final File layeredRoot = LayeredStore.rootIn(mFilesDir);
        try {
            mWorker.execute(() -> {
                // First, before anything rewrites a choices file: the look a photo once kept.
                DepthLook look = DepthLookStore.seeded(layeredRoot, lookPrefs);
                LayeredPhotoPictures.Load load;
                try {
                    load = front != null ? frontLoader.load(loadId, dir, placement, budget, front)
                        : mLoader.load(loadId, dir, placement, budget);
                } catch (RuntimeException | OutOfMemoryError failed) {
                    load = new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.FAILED, null);
                }
                // The widget stands between the layers, or on top of the plain photo whenever there
                // are no layers to stand between (no subject, the budget, a failed decode): a made
                // Layered photo never loses it. Only a Layered photo that is gone has none.
                final BehindScene landedBehind = look.behind == null
                    || load.status == LayeredPhotoPictures.Status.MISSING ? null
                    : BehindScene.of(look.behind, placement);
                final LayeredPhotoPictures.Load landed = load;
                final boolean savedTilt = look.tilt;
                final float savedStrength = look.strength;
                mMainThread.execute(() -> {
                    onLoaded(generation, landed, landedBehind);
                    if (generation == mGeneration) {
                        // A preview's switch is read as it stands now: one flipped while this
                        // load ran is not put back to what it was when the load began.
                        setStrength(wantPreview ? mPreviewStrength : savedStrength);
                        setTilt(wantPreview ? mPreviewTilt : savedTilt);
                        // What is drawn now stands on this front (null: the stored subject).
                        // Only the newest front asked for: a sync that began before a newer
                        // front was asked for does not say what the pictures stand on.
                        if (wantPreview && frontRevision == mFrontRevision) setDrawnFront(front);
                    }
                });
            });
        } catch (RejectedExecutionException e) {
            mSettled = true;
            letBehindGo();
        }
    }

    @MainThread
    private void onLoaded(int generation, @NonNull LayeredPhotoPictures.Load load,
                          @Nullable BehindScene behind) {
        if (generation != mGeneration) {
            if (load.pictures != null) load.pictures.recycle();
            return;
        }
        mSettled = true;
        if (!mWantPreview) {
            mBehindOnId = behind != null && load.status != LayeredPhotoPictures.Status.MISSING ? mWantId : "";
        }
        if (mWantPreview) {
            Runnable loaded = mPreviewLoaded;
            if (loaded != null) mMainThread.execute(loaded);
        }
        if (load.status == LayeredPhotoPictures.Status.MISSING) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " is gone; the photo stays");
            if (!mWantPreview) forget(mPrefs);
            letBehindGo();
            return;
        }
        if (load.pictures == null) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " drawn "
                + (behind != null ? "with its widget on top: " : "plain: ") + load.status);
            holdBehind(behind);
            tryEntrance();
            return;
        }
        letComposedFramesGo();
        if (!mStore.offer(load.pictures)) {
            Logger.logInfo(LOG_TAG, "Layered photo " + mWantId + " drawn "
                + (behind != null ? "with its widget on top: " : "plain: ") + "over budget");
            holdBehind(behind);
            tryEntrance();
            return;
        }
        mComposePictures = load.pictures;
        holdBehind(behind);
        mListener.onPicturesChanged();
        tryEntrance();
    }

    /** What stands behind lands: held, and handed to the drawers through the listener. */
    @MainThread
    private void holdBehind(@Nullable BehindScene behind) {
        mBehindPending = false;
        mBehind = behind;
        mPreviewScene = null;
        if (behind != null) mListener.onPicturesChanged();
        showBehind();
    }

    /**
     * Lets go of the pictures and any load in flight. The listener is told first, so the view
     * stops drawing them before their pixels go.
     */
    @MainThread
    public void release() {
        endEntrance();
        mGeneration++;
        mWantId = "";
        mWantPreview = false;
        mWantPlacement = null;
        mSettled = false;
        LayeredPhotoLayers.writeRest(mOffsets);
        letComposedFramesGo();
        boolean hadBehind = mBehind != null;
        mBehind = null;
        mPreviewScene = null;
        // What stood behind is let go with the pictures, not the widget: the load that follows
        // says whether it still stands.
        mBehindPending = true;
        mComposeBehind = null;
        mComposePicture = null;
        mBehindStamp = 0;
        mBehindStale = false;
        mTiltOn = false;
        mMotion.snapTo(0f, 0f);
        mTiltX = 0f;
        mTiltY = 0f;
        LayeredPhotoLayers.writeRest(mRestOffsets);
        syncTilt();
        syncTick();
        backToFlatGlass();
        LayeredPhotoPictures held = mStore.take();
        if (held == null) {
            if (hadBehind) mListener.onPicturesChanged();
            return;
        }
        mListener.onPicturesChanged();
        held.recycle();
    }

    /**
     * The photo is no longer the wallpaper on screen: {@link #release}, and the widget behind it
     * leaves the stage. A reload only releases; the widget stays hosted for the photo coming back.
     */
    @MainThread
    public void leave() {
        release();
        letBehindGo();
    }

    /**
     * True from a release until the load after it answers: nothing is shown behind meanwhile, but
     * the widget stays on the stage, so a reload of the same photo does not build it again.
     */
    private boolean mBehindPending;

    /** The answer is that nothing stands behind (the photo left, is gone, or will not load). */
    @MainThread
    private void letBehindGo() {
        mBehindPending = false;
        showBehind();
    }

    /** {@link #release}, and the worker stops: the owner is going away. */
    @MainThread
    public void shutdown() {
        unregisterUnlock();
        release();
        setBehindStage(null);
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
        if (backdrop == null || !drawsLayers()) return;
        // A page slide ends the entrance: the layers jump to the rest the slide moves from.
        if (mEntranceProgress < 1f && panPx != mPan) endEntrance();
        mPan = panPx;
        mScreenWidthPx = screenWidthPx;
        mScreenHeightPx = screenHeightPx;
        mExtents = extents;
        if (kind != mKind) setPageKind(kind);
        // Glass's frame is named from the rest answer (no tilt, entrance finished): glass does not
        // follow tilt, and the entrance never re-cuts it.
        LayeredPhotoLayers.answerInto(panPx, kind, 0f, 0f, 1f, mAnimationsOn,
            screenWidthPx, screenHeightPx, mRestOffsets);
        holdToFrame(mRestOffsets, panPx, extents);
        if (mTiltX == 0f && mTiltY == 0f && mEntranceProgress >= 1f) {
            System.arraycopy(mRestOffsets, 0, mOffsets, 0, LayeredPhotoLayers.OUT_SIZE);
        } else {
            LayeredPhotoLayers.answerInto(panPx, kind, mTiltX, mTiltY, mStrength, mEntranceProgress,
                mAnimationsOn, screenWidthPx, screenHeightPx, mOffsets);
            holdToFrame(mOffsets, panPx, extents);
        }
        backdrop.setLayerOffsets(mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_X],
            mOffsets[LayeredPhotoLayers.OUT_BACKGROUND_Y],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_X],
            mOffsets[LayeredPhotoLayers.OUT_SUBJECT_Y]);
        backdrop.setBehindPlacement(mOffsets[LayeredPhotoLayers.OUT_BEHIND_X],
            mOffsets[LayeredPhotoLayers.OUT_BEHIND_Y],
            mOffsets[LayeredPhotoLayers.OUT_BEHIND_ALPHA]);
        if (mEntranceProgress < 1f && !mEntranceFrameLogged) {
            mEntranceFrameLogged = true;
            Logger.logInfo(LOG_TAG, "Entrance: first frame");
        }
        noteGlassPlacement();
    }

    private static void holdToFrame(@NonNull float[] out, float panPx, @NonNull int[] extents) {
        LayeredPhotoLayers.holdInto(out, extents[WallCanvas.LEFT] + panPx, extents[WallCanvas.TOP],
            extents[WallCanvas.RIGHT] - panPx, extents[WallCanvas.BOTTOM]);
    }

    /** Places the layers again for the last pan: the rig moved, or its strength changed. Allocates nothing. */
    private void replace() {
        int[] extents = mExtents;
        if (extents == null) return;
        place(mBackdrop, mPan, mKind, mScreenWidthPx, mScreenHeightPx, extents);
    }

    // ---- Wallpaper tilt (ticket 474) -----------------------------------------------------------
    //
    // Tilt moves the layers through the same placement as a slide: the filtered tilt goes into the
    // policy's answer and the backdrop view is handed the offsets, nothing more per sensor event.
    // Glass does not follow tilt: its composed frame is re-cut only at rest, and every sampler
    // reads the one pan offset, so following would redraw every glass surface at the sensor's
    // rate. Glass stays on the frame of the layers' rest while the picture tilts.

    /** Where the active Layered photo's frame comes from, as last synced; null while none is wanted. */
    @MainThread
    @Nullable
    public LayeredPhotoPictures.Placement placement() {
        return mWantPlacement;
    }

    /**
     * Where the wallpaper frame comes from as last synced, whether or not a Layered photo is
     * wanted: what a photo being made will be placed by. Null before the first sync.
     */
    @MainThread
    @Nullable
    public LayeredPhotoPictures.Placement syncedPlacement() {
        return mSyncPlacement;
    }

    // ---- Edit mode's preview (Depth effects): main thread ---------------------------------------

    /** The id edit mode shows in place of the stored one; null for none, empty for no Layered photo. */
    @Nullable private String mPreview;
    private boolean mPreviewTilt;
    private float mPreviewStrength = DepthLook.DEFAULT_STRENGTH;
    private boolean mWantPreview;
    /** The widget edit mode stands behind in preview mode; null stands none. */
    @Nullable private BehindWidget mBehindPreview;

    /**
     * Shows Layered photo {@code id} (empty: the plain photo) in place of the stored one until
     * {@code null} puts the stored one back; nothing is written. The next {@link #sync} loads it,
     * and {@code tilt} is its tilt switch. While previewing, what stands behind the subject is
     * what {@link #setBehindPreview} holds.
     */
    @MainThread
    public void setPreview(@Nullable String id, boolean tilt) {
        setPreview(id, tilt, DepthLook.DEFAULT_STRENGTH);
    }

    /** {@link #setPreview(String, boolean)} with the draft's parallax strength, 0..1. */
    @MainThread
    public void setPreview(@Nullable String id, boolean tilt, float strength) {
        if (id != null) {
            // Another preview is asked for: a Done that began before it does not end it. The same
            // id asked again (a re-assert) is the preview the Done took, and keeps its epoch.
            if (mPreview == null || !id.equals(mPreview)) sPreviewEpoch++;
            sPreviewOwner = new java.lang.ref.WeakReference<>(this);
        }
        if (id == null || !id.equals(mPreview)) {
            // Another photo, or none: a front chosen for the last one is not its.
            mPreviewFront = null;
            mDrawnFront = null;
            mLive = null;
            if (mBackdrop != null) mBackdrop.setLiveMatte(null);
            // The fronts go; a visit that is over holds nothing, and an open one charges again.
            if (id == null) mVisitBytes = 0L;
            mStore.reserve(mVisitBytes);
            mFrontRevision++;
        }
        mPreview = id;
        mPreviewTilt = tilt;
        mPreviewStrength = strength;
        if (id == null) {
            mBehindPreview = null;
            mPreviewScene = null;
        }
        if (id != null && id.equals(mWantId)) {
            setStrength(strength);
            setTilt(tilt);
        }
    }

    /** Counts every preview asked for, in the process; a Done ends only the preview it began with. */
    private static volatile int sPreviewEpoch;
    /** The wallpaper that was last asked to preview; weak, so it never outlives its activity. */
    @Nullable private static java.lang.ref.WeakReference<LayeredPhotoWallpaper> sPreviewOwner;

    /** The preview count now; a Done takes it when it begins ({@link #endPreviewAfter}). */
    @MainThread
    public static int previewEpoch() {
        return sPreviewEpoch;
    }

    /**
     * A Done that took {@code epoch} is over: the preview it left up ends, and the phone's own
     * photo and layers show, unless another preview has been asked for since. Needs no edit-mode
     * object, so it ends the preview whatever became of the visit or the activity.
     */
    @MainThread
    public static void endPreviewAfter(int epoch) {
        java.lang.ref.WeakReference<LayeredPhotoWallpaper> ref = sPreviewOwner;
        LayeredPhotoWallpaper owner = ref == null ? null : ref.get();
        if (owner == null || epoch != sPreviewEpoch || !owner.previewing()) return;
        owner.endPreviewNow();
    }

    /** The preview ends and the stored photo is synced in its place. */
    @MainThread
    private void endPreviewNow() {
        mPreviewLoaded = null;
        // The Done wrote what the preview showed: its widget is the setting from here on.
        String shown = mPreview;
        if (shown != null && !shown.isEmpty()) {
            if (mBehindPreview != null) mBehindOnId = shown;
            else if (shown.equals(mBehindOnId)) mBehindOnId = "";
        }
        setPreview(null, false);
        sync(mPrefs, mSyncManaged, mSyncPlacement, mAnimationsOn);
    }

    /**
     * Edit mode's front for the previewed photo, held for the whole preview so any later sync (a
     * rotation, the keyboard, insets) makes the pictures from it again; null draws its stored one.
     * Kept small ({@link LayeredPhotoPictures.Front#of}) and charged against the pictures' budget
     * ({@link LayeredPhotoPictureStore#reserve}) with {@link #mDrawnFront}.
     */
    @Nullable private LayeredPhotoPictures.Front mPreviewFront;
    /** The front the drawn pictures stand on; null for the stored subject. */
    @Nullable private LayeredPhotoPictures.Front mDrawnFront;
    /** Bumped on each front asked for (main thread), so only the newest one's pictures are made and held. */
    private volatile int mFrontRevision;

    /** The pictures drawn now stand on {@code front}; the store is charged for the fronts held. */
    @MainThread
    private void setDrawnFront(@Nullable LayeredPhotoPictures.Front front) {
        mDrawnFront = front;
        reserveFronts();
    }

    @MainThread
    private void reserveFronts() {
        LayeredPhotoPictures.Front wanted = mPreviewFront;
        LayeredPhotoPictures.Front drawn = mDrawnFront;
        LayeredPhotoPictures.LiveMatte live = mLive;
        long bytes = (wanted == null ? 0L : wanted.bytes())
            + (drawn == null || drawn == wanted ? 0L : drawn.bytes())
            + (live == null ? 0L : live.bytes())
            + mVisitBytes;
        mStore.reserve(bytes);
    }

    /** What edit mode's visit holds beside the fronts (its planes), charged against the same budget. */
    private long mVisitBytes;

    /** The front last cut, drawn at once over the held pictures until its own land; null for none. */
    @Nullable private LayeredPhotoPictures.LiveMatte mLive;

    /**
     * Draws {@code front} at once as the subject over the pictures held now ({@link
     * LayeredPhotoPictures#liveMatte}); its own pictures, refined, take over when they land. A null
     * front (back to the stored subject) waits for them: the held pictures may stand on another.
     */
    @MainThread
    private void showLive(@Nullable LayeredPhotoPictures.Front front) {
        LayeredPhotoPictures held = mStore.held();
        // The view may still draw the one it holds for a frame: it is not recycled, only let go.
        mLive = front == null || held == null || !held.usable() ? null : held.liveMatte(front);
        if (mBackdrop != null) mBackdrop.setLiveMatte(mLive);
    }

    /** The live matte drawn now, or null. For tests. */
    @VisibleForTesting
    @Nullable
    LayeredPhotoPictures.LiveMatte liveMatte() {
        return mLive;
    }

    /**
     * The planes the visit holds besides the fronts (the unsent front, the tap session's planes,
     * the depth map) are {@code bytes}: charged against the pictures' budget with the fronts.
     *
     * @return false when the held pictures no longer fit beside them: the caller lets go of what
     *         it can read again (the depth map, the unsent front) and charges what is left
     */
    @MainThread
    public boolean setVisitBytes(long bytes) {
        mVisitBytes = Math.max(0L, bytes);
        reserveFronts();
        return mStore.fits();
    }

    /**
     * Draws the previewed Layered photo with {@code front} as its subject (null: its stored
     * subject again), nothing written: the pictures are made again on the worker, through the
     * same store and budget, and swapped in when they land; the newest front wins. Only while
     * previewing; {@link #setPreview} of another id, or none, drops it.
     */
    @MainThread
    public void setPreviewFront(@Nullable LayeredPhotoPictures.Front front) {
        if (mPreview == null) return;
        if (front == null ? mPreviewFront == null && mDrawnFront == null : front == mPreviewFront) return;
        mPreviewFront = front;
        showLive(front);
        reserveFronts();
        final int revision = ++mFrontRevision;
        final int generation = mGeneration;
        final String id = mWantId;
        final LayeredPhotoPictures.Placement placement = mWantPlacement;
        // Not loaded yet: the sync that loads the preview takes this front.
        if (!mWantPreview || id.isEmpty() || !id.equals(mPreview) || placement == null) return;
        File dir;
        try {
            dir = LayeredStore.dirIn(LayeredStore.rootIn(mFilesDir), id);
        } catch (IllegalArgumentException e) {
            return;
        }
        final long budget = mStore.budgetBytes();
        final FrontLoader frontLoader = mFrontLoader;
        try {
            mWorker.execute(() -> {
                // A newer front was asked for while this one waited (a slider moving): only it is made.
                if (revision != mFrontRevision) return;
                LayeredPhotoPictures.Load load;
                try {
                    load = front != null ? frontLoader.load(id, dir, placement, budget, front)
                        : mLoader.load(id, dir, placement, budget);
                } catch (RuntimeException | OutOfMemoryError failed) {
                    load = new LayeredPhotoPictures.Load(LayeredPhotoPictures.Status.FAILED, null);
                }
                final LayeredPhotoPictures.Load landed = load;
                mMainThread.execute(() -> onFrontLoaded(generation, revision, front, landed));
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    /** A front's pictures landed: they take the held ones' place (none when it has no subject). */
    @MainThread
    private void onFrontLoaded(int generation, int revision, @Nullable LayeredPhotoPictures.Front front,
                               @NonNull LayeredPhotoPictures.Load load) {
        if (generation != mGeneration || revision != mFrontRevision) {
            if (load.pictures != null) load.pictures.recycle();
            return;
        }
        if (load.status == LayeredPhotoPictures.Status.FAILED) {
            // A decode or allocation that failed leaves the pictures the preview already has: the
            // subject is not lost to a failed remake, and the front wanted is the one drawn again,
            // so a later sync makes what shows.
            mPreviewFront = mDrawnFront;
            reserveFronts();
            return;
        }
        LayeredPhotoPictures old = mStore.take();
        // The view lets the live matte go with the pictures it stood over.
        mLive = null;
        setDrawnFront(front);
        letComposedFramesGo();
        if (load.pictures != null && mStore.offer(load.pictures)) mComposePictures = load.pictures;
        // Every view lets go of the old pictures before their pixels go.
        mListener.onPicturesChanged();
        if (mBackdrop != null) dress(mBackdrop);
        if (old != null) old.recycle();
    }

    /** The front the preview draws, or null for its stored one. For tests. */
    @VisibleForTesting
    @Nullable
    LayeredPhotoPictures.Front previewFront() {
        return mPreviewFront;
    }

    /** Whether the drawn pictures stand on an edit-mode front. For tests. */
    @VisibleForTesting
    boolean frontActive() {
        return mDrawnFront != null;
    }

    /** The bytes the held fronts take, charged against the pictures' budget. For tests. */
    @VisibleForTesting
    long frontBytes() {
        return mStore.reservedBytes();
    }

    @VisibleForTesting
    void setFrontLoader(@NonNull FrontLoader loader) {
        mFrontLoader = loader;
    }

    /** What stands behind the subject while previewing: null stands nothing. Shown on the next {@link #dress}. */
    @MainThread
    public void setBehindPreview(@Nullable BehindWidget widget) {
        if (java.util.Objects.equals(widget, mBehindPreview)) return;
        mBehindPreview = widget;
        mPreviewScene = null;
        if (mBackdrop != null && mPreview != null) dress(mBackdrop);
    }

    /** Runs {@code loaded} (main thread) each time a preview's pictures have landed or been refused. */
    @MainThread
    public void setPreviewLoaded(@Nullable Runnable loaded) {
        mPreviewLoaded = loaded;
    }

    @Nullable private Runnable mPreviewLoaded;

    /** Whether edit mode's preview stands in for the stored Layered photo. */
    @MainThread
    public boolean previewing() {
        return mPreview != null;
    }

    /** The active Layered photo's id as last synced, or empty. */
    @MainThread
    @NonNull
    public String wantedId() {
        return mWantId;
    }

    /** The saved Wallpaper tilt switch of the active Layered photo, as it is now. */
    @MainThread
    public void setTilt(boolean on) {
        if (mTiltOn == on) return;
        mTiltOn = on;
        mTiltStill = false;
        syncTilt();
    }

    /** The page in front: tilt runs on a Home page and the sensor is let go on any other. */
    @MainThread
    public void setPageKind(@Nullable PageKind kind) {
        if (kind == mKind) return;
        mKind = kind;
        if (kind == PageKind.HOME) mTiltStill = false;
        syncTilt();
    }

    /** A touch: a sensor let go for stillness comes back. Cheap when there is nothing to bring back. */
    @MainThread
    public void noteTouch() {
        if (!mTiltStill) return;
        mTiltStill = false;
        syncTilt();
    }

    /**
     * Registers the sensor when {@link WallpaperTiltRule} says so and lets it go when it does not;
     * a released sensor leaves the layers at rest. Called wherever one of the rule's inputs
     * changes; the running sensor asks again every few seconds for battery saver and the screen.
     */
    private void syncTilt() {
        WallpaperTilt tilt = mTilt;
        boolean home = mKind == PageKind.HOME;
        if (tilt == null) {
            if (!mTiltOn || mContext == null) {
                // No sensor to let go; the layers still go home if anything moved them.
                settleHome(home && mInFront && mAnimationsOn);
                return;
            }
            tilt = mTilt = new WallpaperTilt(mContext, mTiltSink);
        }
        boolean layers = mTiltOn && drawsLayers();
        // The system is asked about the screen and battery saver only when nothing else says no.
        boolean ask = layers && home && mInFront && mAnimationsOn && !mTiltStill;
        boolean run = WallpaperTiltRule.shouldRegister(layers, home, mInFront,
            !ask || tilt.screenOn(), ask && tilt.batterySaver(), mAnimationsOn, mTiltStill,
            tilt.present());
        if (run) {
            tilt.start();
            return;
        }
        tilt.stop();
        // Let go on Home in front (the switch turned off, the phone still): the layers glide back.
        settleHome(home && mInFront && mAnimationsOn);
    }

    /**
     * The sensor is let go: the rig goes back to rest, gliding there on its spring while the
     * layers are on screen and moving ({@code glide}), at once otherwise (behind, another page,
     * animations off, the switch off with nothing drawn).
     */
    @MainThread
    private void settleHome(boolean glide) {
        mMotion.setTarget(0f, 0f);
        if (glide && mAnimationsOn && mInFront && drawsLayers()) {
            kickMotion();
            return;
        }
        mMotion.snapTo(0f, 0f);
        if (mTiltX != 0f || mTiltY != 0f) {
            mTiltX = 0f;
            mTiltY = 0f;
            replace();
        }
    }

    /** Has the next display frame step the motion, unless one is asked for already or it is at rest. */
    @MainThread
    private void kickMotion() {
        if (mFramePosted || mMotion.atRest() && mMotion.x() == mTiltX && mMotion.y() == mTiltY) return;
        mFramePosted = true;
        mFrames.post(mMotionFrame);
    }

    /** One display frame of the rig's motion: step, place the layers, and ask for the next while moving. */
    @MainThread
    private void onMotionFrame() {
        mFramePosted = false;
        long frameTimeNanos = mFrames.nowNanos();
        float elapsedMs = mLastFrameNanos == 0L ? 16f : (frameTimeNanos - mLastFrameNanos) / 1_000_000f;
        boolean moving = mMotion.step(elapsedMs);
        if (mTiltX != mMotion.x() || mTiltY != mMotion.y()) {
            mTiltX = mMotion.x();
            mTiltY = mMotion.y();
            replace();
        }
        if (moving) {
            mLastFrameNanos = frameTimeNanos;
            mFramePosted = true;
            mFrames.post(mMotionFrame);
        } else {
            mLastFrameNanos = 0L;
        }
    }

    /** Where the motion's frames and their time come from; the test drives its own. */
    public interface Frames {
        /** The time now, ns, on the clock the frames are paced by. */
        long nowNanos();

        /** Runs {@code step} once in the next frame. */
        void post(@NonNull Runnable step);
    }

    /**
     * The window's frame pipeline for the rig's motion: its {@link FrameStep#WALL_TILT} step, so
     * no frame hook of its own. Build it on the UI thread with the activity's pipeline.
     */
    @NonNull
    public static Frames pipelineFrames(@NonNull FramePipeline pipeline) {
        return new Frames() {
            @Nullable private Runnable mTarget;

            {
                pipeline.bind(FrameStep.WALL_TILT, () -> {
                    Runnable target = mTarget;
                    mTarget = null;
                    if (target != null) target.run();
                });
            }

            @Override public long nowNanos() {
                return System.nanoTime();
            }

            @Override public void post(@NonNull Runnable step) {
                mTarget = step;
                pipeline.requestFrame(FrameStep.WALL_TILT);
            }
        };
    }

    /** The main looper at about the display's pace: before the activity hands its pipeline over. */
    @NonNull
    private static Frames looperFrames() {
        return new Frames() {
            @Nullable private android.os.Handler mHandler;

            @Override public long nowNanos() {
                return System.nanoTime();
            }

            @Override public void post(@NonNull Runnable step) {
                if (mHandler == null) mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
                mHandler.postDelayed(step, LOOPER_FRAME_MS);
            }
        };
    }

    /** The stand-in frame's length, ms. */
    private static final long LOOPER_FRAME_MS = 16L;

    /** Hands the rig's motion its frames: the window's pipeline ({@link #pipelineFrames}), or a test's. */
    @MainThread
    public void setFrames(@NonNull Frames frames) {
        mFrames = frames;
    }

    /** The sink the sensor feeds. For tests. */
    @VisibleForTesting
    @NonNull
    WallpaperTilt.Sink tiltSink() {
        return mTiltSink;
    }

    /** Where the rig stands now, {x, y}. For tests. */
    @VisibleForTesting
    @NonNull
    float[] tiltNow() {
        return new float[] {mTiltX, mTiltY};
    }

    /**
     * The parallax strength of the active Layered photo, 0..1: the rig's travel. The layers are
     * placed again at once where they stand.
     */
    @MainThread
    public void setStrength(float strength) {
        float held = Float.isNaN(strength) ? DepthLook.DEFAULT_STRENGTH
            : Math.max(0f, Math.min(1f, strength));
        if (held == mStrength) return;
        mStrength = held;
        if (mTiltX != 0f || mTiltY != 0f) replace();
    }

    /** The strength the layers are placed at now. For tests. */
    @VisibleForTesting
    float strength() {
        return mStrength;
    }

    /** Whether the tilt sensor is registered. For tests. */
    @VisibleForTesting
    boolean tiltRegistered() {
        return mTilt != null && mTilt.registered();
    }

    // ---- The widget behind the subject ----------------------------------------------------------

    /** What stands behind the subject, placed, or null: no Layered photo, nothing there, or not loaded yet. */
    @Nullable
    @MainThread
    public BehindScene behind() {
        return mBehind;
    }

    /**
     * Whether the wallpaper the launcher last synced to is a Layered photo on screen with a widget
     * behind its subject: while edit mode previews, the preview's; otherwise the photo's own, as its
     * last load (or the Done that ended a preview) found it. A setting, not what is drawn: a
     * release (pixels let go) and the reload after it keep it, so the empty Home page's hint does
     * not come through while the wallpaper comes back after an unlock or a Done.
     */
    @MainThread
    public boolean behindSet() {
        if (mSyncId.isEmpty()) return false;
        if (mPreview != null) return mBehindPreview != null;
        return mSyncId.equals(mBehindOnId);
    }

    /** True while there is anything to draw between or over the layers: pictures or a widget behind. */
    @MainThread
    public boolean drawsLayers() {
        return mStore.held() != null || shownBehind() != null;
    }

    /**
     * Hands the wallpaper's own view what it draws of the Layered photo: the pictures and the
     * widget behind the subject. Called wherever the view is dressed; cheap when nothing changed.
     */
    @MainThread
    public void dress(@Nullable WallpaperBackdropView backdrop) {
        mBackdrop = backdrop;
        if (backdrop == null) return;
        backdrop.setLayeredPictures(pictures());
        showBehind();
    }

    /** What stands behind now: edit mode's preview while it previews, else the held one. */
    @Nullable
    private BehindScene shownBehind() {
        if (mPreview == null) return mBehind;
        if (mBehindPreview == null) return null;
        LayeredPhotoPictures.Placement placement = mWantPlacement;
        if (placement == null) return null;
        BehindScene scene = mPreviewScene;
        if (scene == null || scene.widget != mBehindPreview) {
            scene = BehindScene.of(mBehindPreview, placement);
            mPreviewScene = scene;
        }
        return scene;
    }

    /**
     * Stands what is shown behind the subject on the stage, hands it and its newest picture to the
     * view, and to glass: a new widget or place at once, a new picture of the same at the next
     * minute. Cheap when nothing changed.
     */
    @MainThread
    private void showBehind() {
        BehindScene scene = shownBehind();
        BehindLayer.Client client = mStageClient;
        Picture picture = null;
        if (client != null) {
            if (scene == null) {
                if (!mBehindPending) client.hide();
            } else {
                int[] size = mSizeScratch;
                scene.sizeInto(size);
                client.show(scene.widget, size[0], size[1]);
                picture = client.picture();
            }
        }
        WallpaperBackdropView backdrop = mBackdrop;
        if (backdrop != null) backdrop.setBehind(scene, picture);
        BehindScene composed = mComposeBehind;
        if (scene == null ? composed != null : !scene.sameAs(composed)) {
            mComposeBehind = scene;
            mComposePicture = picture;
            mBehindStale = false;
            mBehindStamp = scene == null ? 0 : LayeredGlassFrame.behindStamp(true, ++mBehindTaken);
            recutForBehind();
        } else if (scene != null && picture != mComposePicture) {
            if (mComposePicture == null) {
                // The first picture of a widget glass has none of yet: taken at once.
                takeNewestPicture();
            } else {
                mBehindStale = true;
            }
        }
        syncTick();
    }

    @NonNull private final int[] mSizeScratch = new int[2];

    /** The stage has a new picture of the widget. */
    @MainThread
    private void onBehindPicture() {
        showBehind();
    }

    /**
     * Whether the launcher is in front (resumed, screen on). Glass takes the widget behind's new
     * pictures only then, at most once a minute; behind, nothing runs at all. Coming to the front
     * catches glass up at once.
     */
    @MainThread
    public void setInFront(boolean inFront) {
        if (mInFront == inFront) return;
        mInFront = inFront;
        if (!inFront) {
            // Behind: no entrance runs, and none is owed (no late entrance after an unlock that
            // landed in another app).
            endEntrance();
            mTrigger = LayeredEntranceRule.Trigger.NONE;
            mUnlockTaken = false;
        }
        if (inFront) mTiltStill = false;
        syncTilt();
        if (inFront) tryEntrance();
        // Coming to the front catches glass up with the widget at once.
        if (inFront && mBehindStale) {
            takeNewestPicture();
            return;
        }
        if (inFront && mComposeBehind != null) recutForBehind();
        syncTick();
    }

    // ---- The unlock entrance (ticket 472) -------------------------------------------------------
    //
    // One entrance per cold start and per unlock. The unlock is ACTION_USER_PRESENT, registered
    // at run time for the life of this object; a return from an app sends nothing and so plays
    // nothing. The rule is LayeredEntranceRule; one animator drives the progress, which the layer
    // policy answers with the rest at 1. Nothing waits on it: while it is not running (or if it
    // never ticks, see its backstop) the resting answer is what place() hands the view.

    /** Whether this process has had its cold start entrance asked for. */
    private static boolean sColdSpent;

    /** The entrance's driver; null where there is no context (tests set their own). */
    interface Entrance {
        void start();

        void stop();

        boolean running();
    }

    @Nullable private Entrance mEntrance;
    @NonNull private LayeredEntranceRule.Trigger mTrigger = LayeredEntranceRule.Trigger.NONE;
    private long mTriggerAtMs;
    private boolean mPlayed;
    private float mEntranceProgress = 1f;
    private boolean mEntranceFrameLogged;
    /**
     * An unlock has been taken while the launcher stays in front. Some phones (pong, Android 16)
     * send ACTION_USER_PRESENT twice for one unlock, ~440 ms apart; a lock always takes the
     * launcher out of the front first, so a second unlock in one stay is the same unlock. That
     * holds because {@link #setInFront}(false) comes from the activity's onPause and nothing of
     * the launcher shows over the lock screen: a show-when-locked window would stay in front
     * through a lock, and this would swallow the next real unlock.
     */
    private boolean mUnlockTaken;
    @NonNull java.util.function.LongSupplier mUptime = android.os.SystemClock::uptimeMillis;
    @Nullable private android.content.BroadcastReceiver mUnlockReceiver;

    @NonNull
    private Entrance entranceDriver() {
        LayeredEntranceAnimator animator = new LayeredEntranceAnimator(this::onEntranceProgress);
        return new Entrance() {
            @Override public void start() {
                animator.start();
            }

            @Override public void stop() {
                animator.cancel();
            }

            @Override public boolean running() {
                return animator.running();
            }
        };
    }

    private void armColdStart() {
        if (sColdSpent) return;
        sColdSpent = true;
        setTrigger(LayeredEntranceRule.Trigger.COLD_START);
    }

    private void setTrigger(@NonNull LayeredEntranceRule.Trigger trigger) {
        mTrigger = trigger;
        mTriggerAtMs = mUptime.getAsLong();
        mPlayed = false;
    }

    private void registerUnlock(@NonNull Context context) {
        mUnlockReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, android.content.Intent intent) {
                onUnlock();
            }
        };
        try {
            context.registerReceiver(mUnlockReceiver,
                new android.content.IntentFilter(android.content.Intent.ACTION_USER_PRESENT));
        } catch (RuntimeException e) {
            mUnlockReceiver = null;
        }
    }

    private void unregisterUnlock() {
        android.content.BroadcastReceiver receiver = mUnlockReceiver;
        mUnlockReceiver = null;
        if (receiver == null || mContext == null) return;
        try {
            mContext.unregisterReceiver(receiver);
        } catch (RuntimeException ignored) {
            // Already gone.
        }
    }

    /**
     * The user unlocked. The entrance is owed only if the launcher is in front now: an unlock
     * that landed in another app asks for nothing, now or later. A repeat of the unlock already
     * taken in this stay in front ({@link #mUnlockTaken}) leaves the running entrance alone.
     */
    @VisibleForTesting
    @MainThread
    void onUnlock() {
        Logger.logInfo(LOG_TAG, "Entrance: unlock, in front " + mInFront
            + (mUnlockTaken ? ", repeat ignored" : ""));
        if (mInFront && mUnlockTaken) return;
        endEntrance();
        if (!mInFront) {
            mTrigger = LayeredEntranceRule.Trigger.NONE;
            return;
        }
        mUnlockTaken = true;
        setTrigger(LayeredEntranceRule.Trigger.UNLOCK);
        tryEntrance();
    }

    /** Starts the entrance when the rule says it plays now; an owed one that grew late is dropped. */
    private void tryEntrance() {
        Entrance entrance = mEntrance;
        if (mTrigger == LayeredEntranceRule.Trigger.NONE || entrance == null) return;
        long age = mUptime.getAsLong() - mTriggerAtMs;
        if (age > LayeredEntranceRule.MAX_LATE_MS) {
            mTrigger = LayeredEntranceRule.Trigger.NONE;
            return;
        }
        if (!LayeredEntranceRule.shouldPlay(mTrigger, mInFront, mPlayed, mAnimationsOn,
            drawsLayers(), age)) {
            return;
        }
        mPlayed = true;
        mTrigger = LayeredEntranceRule.Trigger.NONE;
        mEntranceFrameLogged = false;
        entrance.start();
    }

    /** One tick of the entrance: the progress now, placed at once for the last pan. */
    @VisibleForTesting
    @MainThread
    void onEntranceProgress(float progress) {
        if (progress == mEntranceProgress) return;
        mEntranceProgress = progress;
        replace();
    }

    /** Ends a running entrance on the rest answer. */
    private void endEntrance() {
        Entrance entrance = mEntrance;
        if (entrance != null && entrance.running()) entrance.stop();
        if (mEntranceProgress < 1f) onEntranceProgress(1f);
    }

    @VisibleForTesting
    void setEntranceForTest(@Nullable Entrance entrance) {
        mEntrance = entrance;
    }

    /** True while the entrance is not at the rest. For tests. */
    @VisibleForTesting
    boolean entranceRunning() {
        return mEntranceProgress < 1f;
    }

    /**
     * Starts the re-cut tick when glass holds an old picture of the widget and the launcher is in
     * front, or stops it when not. Nothing runs while the widget does not change.
     */
    private void syncTick() {
        GlassHost host = mGlass;
        boolean want = mInFront && mBehindStale && mComposeBehind != null && host != null;
        if (want == mTickPosted) return;
        if (host == null) {
            mTickPosted = false;
            return;
        }
        if (want) {
            mTickPosted = true;
            host.postDelayed(mRecutTick, LayeredGlassFrame.msToNextBehindRecut(mWallClock.getAsLong()));
        } else {
            mTickPosted = false;
            host.cancel(mRecutTick);
        }
    }

    /** The minute turned with a new picture of the widget waiting: glass takes it. */
    @VisibleForTesting
    void onRecutTick() {
        GlassHost host = mGlass;
        if (mTickPosted && host != null) host.cancel(mRecutTick);
        mTickPosted = false;
        if (!mInFront || !mBehindStale || mComposeBehind == null) return;
        takeNewestPicture();
    }

    /** Glass takes the stage's newest picture of the widget: a new key, re-cut if the row rests. */
    private void takeNewestPicture() {
        BehindLayer.Client client = mStageClient;
        mBehindStale = false;
        if (mComposeBehind == null) return;
        mComposePicture = client == null ? null : client.picture();
        mBehindStamp = LayeredGlassFrame.behindStamp(true, ++mBehindTaken);
        recutForBehind();
        syncTick();
    }

    /**
     * Glass's frame for the widget's picture now, when the row rests: the same ask a settled row
     * makes, so a new picture is one re-cut eased in. While the row moves nothing is asked; the
     * rest check that ends the move names the newest.
     */
    private void recutForBehind() {
        GlassHost host = mGlass;
        if (host == null || mGlassMoving) return;
        long key = restKey();
        if (key == mToldKey || !host.rowAtRest()) return;
        mToldKey = key;
        CompositionSink sink = host.glassFrame();
        if (sink != null) sink.wantComposition(key, key == LayeredGlassFrame.FLAT ? null : mComposer);
    }

    /** The composed frame the rest now wants: the layers' offsets and the widget's picture. */
    private long restKey() {
        if (!drawsLayers()) return LayeredGlassFrame.FLAT;
        return LayeredGlassFrame.keyFor(mRestOffsets, mAnimationsOn, mBehindStamp);
    }

    /** True while the re-cut tick is posted. For tests. */
    @VisibleForTesting
    boolean ticking() {
        return mTickPosted;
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
        if (mTickPosted && mGlass != null) mGlass.cancel(mRecutTick);
        mTickPosted = false;
        mGlass = host;
        // A widget that landed before glass did is asked for now.
        if (mComposeBehind != null) recutForBehind();
        syncTick();
    }

    /**
     * Per frame the layers are placed: the first that leaves the rest glass was last told about
     * holds glass's frame, and every one pushes the rest check back. Allocates nothing.
     */
    private void noteGlassPlacement() {
        GlassHost host = mGlass;
        if (host == null) return;
        CompositionSink sink = host.glassFrame();
        long now = restKey();
        if (!mGlassMoving) {
            if (now == mToldKey) return;
            mGlassMoving = true;
            if (sink != null) sink.holdComposition();
        }
        if (sink != null) sink.glide(now);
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
        long key = restKey();
        mToldKey = key;
        CompositionSink sink = host.glassFrame();
        if (sink != null) sink.wantComposition(key, key == LayeredGlassFrame.FLAT ? null : mComposer);
    }

    /**
     * The subject's pictures are let go or replaced: the subject prepared from them goes, and
     * glass lets every frame it cut with them go.
     */
    private void letComposedFramesGo() {
        mComposePictures = null;
        mFrameComposer.forget();
        GlassHost host = mGlass;
        CompositionSink sink = host == null ? null : host.glassFrame();
        if (sink != null) sink.layersChanged();
    }

    /**
     * A memory step: the subject prepared for cutting glass's frames goes; the next cut makes it
     * again.
     */
    @MainThread
    public void trimMemory() {
        mFrameComposer.forget();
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
