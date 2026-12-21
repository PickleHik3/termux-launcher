package com.termux.app.chrome;

import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Trace;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.LayeredGlassFrame;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;

/**
 * The one pre-blurred wallpaper frame every glass surface samples.
 *
 * <p>Pre-blurred wallpaper frames shared by the dock, the keyboard, the gesture-nav strip, the
 * top bars, the panes and the planes — one frame per requested blur radius, LRU-capped. Surfaces
 * are tuned independently (dock and status frost carry their own radius sliders); the previous
 * single-slot cache was invalidated by every radius alternation, re-decoding and re-blurring the
 * wallpaper on the main thread two or three times on every return home (1-3s of dropped
 * frames).</p>
 *
 * <p>A frame is held at the resolution it was blurred at and drawn scaled up through a shader
 * aimed at each surface's live position ({@link SharedFrameDrawable}); geometry changes re-aim,
 * they never cut a copy. The frame rect ({@link #frameRectRef()}) says which screen rect a frame
 * stands for, whatever its pixel size.</p>
 */
public final class WallpaperBlurCache implements CompositionSink, FrameGlide.Source {

    /** Everything the cache needs from the outside world: the wallpaper, and who is using a frame. */
    public interface Source {

        /** The wallpaper frame's rect in screen coordinates — the full-frame crop's geometry. */
        @NonNull Rect wallpaperFrameRect();

        /** True while the managed (app-owned) wallpaper file is the blur source. */
        boolean useManagedWallpaperSource();

        /** The system wallpaper's current id; a change to it invalidates every cached frame. */
        int systemWallpaperId();

        /** The managed wallpaper file, consulted for its size/mtime identity. */
        @NonNull File managedWallpaperExactFile();

        /**
         * The managed file's {@code lastModified()}, part of the identity the frames were cut for.
         * A source that already holds the answer overrides this so an obtain costs no file stat.
         */
        default long managedWallpaperLastModified() {
            return managedWallpaperExactFile().lastModified();
        }

        /** The managed file's {@code length()}; see {@link #managedWallpaperLastModified()}. */
        default long managedWallpaperLength() {
            return managedWallpaperExactFile().length();
        }

        /** The configuration orientation the next capture would be taken in. */
        int orientation();

        /** Captures the unblurred wallpaper region for {@code frameRect}. */
        /**
         * Main thread. Everything a capture of {@code frameRect} needs: a bitmap already in hand,
         * or a decode the blur worker runs. Null when nothing can be captured right now.
         */
        @Nullable FrameCapture beginCapture(@NonNull Rect frameRect, @NonNull View wallpaperFrame);

        /**
         * Bakes a captured frame ({@link FrameBake}): blurred at {@code blurRadiusDp}, coloured
         * with {@code vibrancy} and {@code frameTint} where they bake, and published as a
         * {@code HARDWARE} frame when {@code hardware}. Radius 0 may return {@code sourceBitmap}
         * itself; it is never recycled here. Null for a bake that failed.
         */
        @Nullable Bitmap bakeFrame(@NonNull Bitmap sourceBitmap, int blurRadiusDp, int vibrancy,
                                   int frameTint, boolean hardware);

        /**
         * {@link #bakeFrame} for a frame that is drawn ({@link FrameDrawing}). By default it is
         * drawn into a bitmap of its size first; the frame bake draws it straight into its GPU
         * pass. Null for a bake that failed or a drawing that can no longer be drawn.
         */
        @Nullable
        default Bitmap bakeDrawing(@NonNull FrameDrawing drawing, int blurRadiusDp, int vibrancy,
                                   int frameTint, boolean hardware) {
            Bitmap drawn = drawnInSoftware(drawing);
            if (drawn == null) return null;
            Bitmap baked = bakeFrame(drawn, blurRadiusDp, vibrancy, frameTint, hardware);
            if (baked != drawn) drawn.recycle();
            return baked;
        }

        /**
         * True while some view still draws this exact bitmap. Only a capture that was never handed
         * out as a frame is ever recycled, and this is asked first all the same: recycling a
         * bitmap a view holds crashes its next draw.
         */
        boolean isFrameInUse(@Nullable Bitmap frame);

        /** Called after the cache is emptied, for the state that shadows it outside the module. */
        void onCacheCleared();

        /**
         * The Vibrancy the frames are baked at, percent ({@link GlassVibrancy}); 100, the default,
         * bakes nothing. A change re-bakes every frame on the next obtain.
         */
        default int glassVibrancyPercent() {
            return 100;
        }

        /**
         * The Tint amount's frame tint the frames are baked with ({@link GlassFrameTint});
         * {@link GlassFrameTint#NONE}, the default, bakes nothing. A change re-bakes every frame
         * on the next obtain, unless the bakes are held ({@link #holdFrameBakes}).
         */
        default int glassFrameTint() {
            return GlassFrameTint.NONE;
        }

        /**
         * True while the glass program draws the backdrop (Fancier Glass on) and applies
         * Vibrancy and the frame tint itself ({@link GlassRefraction.Look#withColour}): the frames
         * then stay the raw blur, so a stored frame and a live picture hand the program the same
         * picture. False, the default, bakes both into the frames for the plain draw, which has
         * no program to apply them.
         */
        default boolean glassColourOnDraw() {
            return false;
        }

        /**
         * True to publish each frame as a {@code HARDWARE} twin with a small sampling copy
         * ({@link HardwareFrame}) instead of the full-size software bitmap: the glass draws it as a
         * texture uploaded once rather than on every frame. Off by default, so a source that never
         * says so keeps the software frames.
         */
        default boolean publishesHardwareFrames() {
            return false;
        }
    }

    /**
     * How many independently tuned radii stay resident before the least-recently-used is dropped.
     *
     * <p>Four, because a look readily uses four at once: the status bar's, the dock's (clamped to
     * 1 when blur is off), the panes' glass, and radius 0 for the wall behind the panes. At three
     * every arrival on the Terminal place cycled through all four — eight or nine misses, each a
     * wallpaper decode plus a blur, ~100 ms apiece on Pong (measured 2026-09-08) — while holding
     * three frames anyway. One more frame is the price of holding none of them hostage.
     */
    /** A capture the worker completes: a bitmap already decoded, or the decode to run there. */
    public static final class FrameCapture {
        @Nullable final Bitmap ready;
        @Nullable final Callable<Bitmap> decode;
        /**
         * The same picture as a drawing, for a frame drawn straight into the bake (a Layered
         * photo's composed frame) with no full-size capture; null when the source has none.
         */
        @Nullable final FrameDrawing drawing;
        /**
         * Run exactly once when the decode no longer needs what it reads: after it ran (on the
         * thread that ran it), or, when it never will - the capture was dropped before any job
         * read it, its job was rejected, or the worker was shut down with the job still queued -
         * on the main thread. Null for nothing to give back.
         */
        @Nullable final Runnable release;

        private FrameCapture(@Nullable Bitmap ready, @Nullable Callable<Bitmap> decode,
                             @Nullable FrameDrawing drawing, @Nullable Runnable release) {
            this.ready = ready;
            this.decode = decode;
            this.drawing = drawing;
            this.release = release;
        }

        public static FrameCapture ready(@NonNull Bitmap bitmap) {
            return new FrameCapture(bitmap, null, null, null);
        }

        public static FrameCapture deferred(@NonNull Callable<Bitmap> decode) {
            return new FrameCapture(null, decode, null, null);
        }

        /** A deferred decode that borrows something; {@code release} gives it back (see {@link #release}). */
        public static FrameCapture deferred(@NonNull Callable<Bitmap> decode,
                                            @NonNull Runnable release) {
            return new FrameCapture(null, decode, null, release);
        }

        /**
         * A deferred decode that can also be drawn ({@code drawing}, reading what {@code decode}
         * does); {@code release} gives back what both borrow, once neither is read any more.
         */
        public static FrameCapture drawable(@NonNull Callable<Bitmap> decode,
                                            @NonNull FrameDrawing drawing,
                                            @NonNull Runnable release) {
            return new FrameCapture(null, decode, drawing, release);
        }
    }

    /**
     * A frame drawn rather than decoded: what a capture of {@link #width()} x {@link #height()}
     * pixels would hold, drawn onto any canvas at that size. The frame bake draws it straight into
     * its GPU pass, so no full-size bitmap is made. Any thread.
     */
    public interface FrameDrawing {
        int width();

        int height();

        /**
         * Runs {@code body} while everything the drawing reads stays alive (a lock its owner
         * recycles under); false, with {@code body} not run, when it can no longer be drawn.
         */
        boolean whileHeld(@NonNull Runnable body);

        /** Draws the frame, its origin at the canvas's; only inside {@link #whileHeld}. */
        void draw(@NonNull android.graphics.Canvas canvas);

        /** {@code bitmap} as a drawing: drawn as it is while it is not recycled. */
        @NonNull
        static FrameDrawing of(@NonNull Bitmap bitmap) {
            return new FrameDrawing() {
                @Override public int width() { return bitmap.getWidth(); }

                @Override public int height() { return bitmap.getHeight(); }

                @Override public boolean whileHeld(@NonNull Runnable body) {
                    if (bitmap.isRecycled()) return false;
                    body.run();
                    return true;
                }

                @Override public void draw(@NonNull android.graphics.Canvas canvas) {
                    canvas.drawBitmap(bitmap, 0f, 0f, null);
                }
            };
        }
    }

    /** The thread the cache lives on; results from the worker come back through it. */
    public interface MainThread {
        void post(@NonNull Runnable runnable);
    }

    /**
     * Draws a Layered photo's layers, parted as a {@link LayeredGlassFrame} key says, onto the
     * photo's own capture: the picture glass's frame is re-cut from on a page where they part.
     */
    public interface Composer {
        /**
         * Worker thread. The layers parted as {@code key} says over {@code photo}, the photo's
         * capture of {@code frameRect} as a drawing; null when they cannot be drawn (glass keeps
         * its frame). Asked once per rest, whatever the radii.
         */
        @Nullable FrameDrawing compose(@NonNull FrameDrawing photo, @NonNull Rect frameRect, long key);
    }

    /**
     * How many radii stay resident. A look uses one radius per surface — dock, status bar, pane
     * glass, the wall's own radius 0, and more when the keyboard and a palette are dressed apart —
     * and a rotation on Pong asked for six distinct radii in one frame while four fit, so the first
     * two were evicted as the last two landed (2026-09-09). Eight holds every Frost stop (ADR 0017
     * §4), so no mix of per-element looks can evict a radius a visible surface still samples; the
     * byte budget below still bounds what a larger panel keeps.
     */
    public static final int MAX_CACHED_WALLPAPER_BLUR_RADII = 8;
    /**
     * How many bytes of pre-blurred frames stay resident, whatever the radius count. A count alone
     * let a QHD phone hold 55 MB of wallpaper nobody was looking at, so the budget bounds the bytes
     * and the most recent frame always stays, however large. A blurred frame is held at the size
     * it was blurred at — a quarter of the panel at the usual radii, ~1 MB for a 1.5×-wide parallax
     * frame on 1080x2412 (2026-09-27); only radius 0, the wallpaper itself, keeps a full-size frame
     * (~15.6 MB wide), and a radius under the blur's 25px cap is held at half size (~4 MB wide, since
     * 2026-12-15; {@link WallpaperBlurSizing#MIN_STORED_FACTOR}). Sized for the full set of six.
     *
     * <p>The budget only ever evicts frames nobody is asking for. A radius obtained within
     * {@link #IN_USE_WINDOW_MS} is in use by a visible surface and is never evicted for bytes:
     * evicting it made the next render pass bake it again and evict its neighbour, a loop that
     * baked ~8 frames a second on an idle 2736x1824 tablet, where four full-size radii are 80 MB
     * (2026-11-05). When the radii in use alone exceed the budget the cache holds them anyway and
     * logs the figure once per source; the budget does not grow, so the frames nobody asks for are
     * still the first to go. The most recent frame always stays, and the radius count cap holds.
     *
     * <p>Under Trmx every frame also holds the reach below the home view the stack pans into
     * ({@link com.termux.app.wall.WallCanvas#STANDARD_REACH_BELOW}, an eighth of a screen), so
     * it is that share taller: the 72 MB the set was sized for grows by the same share, to 81 MB
     * (2026-12-04).</p>
     */
    public static final long DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES = (long) (72L * 1024 * 1024
        * (1 + com.termux.app.wall.WallCanvas.STANDARD_REACH_BELOW));

    private static final String LOG_TAG = "WallpaperBlurCache";

    /** How long after an {@link #obtain} a radius counts as sampled by a visible surface. */
    public static final long IN_USE_WINDOW_MS = 3000L;

    @NonNull private final Source mSource;
    @Nullable private final Runnable mOnCleared;
    private final long mMaxBytes;
    /** Uptime in ms; replaced by tests. */
    @NonNull LongSupplier mClockMs = () -> System.nanoTime() / 1_000_000L;
    /** When each radius was last asked for, by any {@link #obtain}, hit or miss. */
    @NonNull private final Map<Integer, Long> mLastAskedMs = new HashMap<>();
    /** True once the in-use set outgrew the byte budget for the current source. */
    private boolean mOverBudgetLogged;

    @NonNull private final LinkedHashMap<Integer, Bitmap> mByRadius =
        new LinkedHashMap<>(4, 0.75f, true);
    @NonNull private final Rect mFrameRect = new Rect();
    private boolean mManagedSource;
    private int mSystemId = -1;
    private long mManagedLastModified = -1L;
    private long mManagedLength = -1L;
    /** The Vibrancy the resident frames were baked at. */
    private int mVibrancy = GlassVibrancy.NO_VIBRANCY;
    /**
     * The glass's colour now ({@link #glassVibrancyPercent}, {@link #glassFrameTint}): the
     * source's, kept as it was while the bakes are held.
     */
    @NonNull private GlassColour mColour = GlassColour.NONE;
    /** The frame tint the resident frames were baked with. */
    private int mFrameTint = GlassFrameTint.NONE;
    /** While true, a new frame tint waits: frames keep, and new radii take, {@link #mFrameTint}. */
    private boolean mFrameBakesHeld;
    /**
     * The orientation the cached frames were captured in. The frame rect alone was supposed to
     * carry this, but a rotation delivers {@code onConfigurationChanged} <em>before</em> the window
     * is re-laid out, so a crop taken during that pass records the outgoing orientation's rect and
     * then matches itself forever after. That is what landscape showed: a brighter, mismatched
     * wallpaper region with a hard seam at the pane's left edge, while portrait was correct.
     */
    private int mOrientation = Configuration.ORIENTATION_UNDEFINED;
    @Nullable private final Executor mWorker;
    @Nullable private final MainThread mMainThread;
    @Nullable private final Runnable mOnFrameReady;
    /** Radii a worker job is out for; a second request for one of them waits, it does not queue. */
    @NonNull private final Set<Integer> mPending = new HashSet<>();
    /** Bumped by every clear; a result that comes back from an older generation is dropped. */
    private int mGeneration;
    /**
     * Radii a {@link #clearForWallpaperChange()} displaced, still waiting for their replacement.
     * The surface that first refills one of these — {@link #isCrossfadedRadius} turns true for it
     * — is the one that should crossfade rather than swap outright; every other radius, and every
     * plain {@link #clear()}, never sets this, so a rotation or a radius change keeps swapping
     * instantly. A second clear before a radius refills drops it from here: its retired picture is
     * two wallpapers stale, nothing to fade from.
     */
    @NonNull private final Set<Integer> mPendingCrossfadeRadii = new HashSet<>();
    /** Radii whose resident frame arrived to replace one a wallpaper change displaced. */
    @NonNull private final Set<Integer> mCrossfadedRadii = new HashSet<>();
    /**
     * While the bakes are held, which resident radius stands in for each radius asked for that has
     * no frame: a drag moves a surface's radius a dp at a time, and each step takes the stand-in of
     * the step before it, so a surface keeps the frame it had when the drag began rather than
     * hopping between whatever frames happen to be resident.
     */
    @NonNull private final Map<Integer, Integer> mHeldStandIns = new HashMap<>();
    /** True once a stand-in was served under the current hold: its release asks for a re-render. */
    private boolean mServedStandIn;

    /**
     * The unblurred capture every blur of the current source is cut from, or null. A capture
     * in flight is shared by every radius asked for meanwhile; while {@link #retainCapture} holds,
     * it also outlives them, so a re-bake (a Tint or Vibrancy release) blurs it again instead of
     * reading the wallpaper again.
     */
    @Nullable private SharedCapture mCapture;
    /** Every capture not yet released: {@link #mCapture} and any a worker job still reads. */
    @NonNull private final List<SharedCapture> mLiveCaptures = new ArrayList<>();
    private boolean mRetainCapture;
    /** Who holds every level while the person chooses a Look (edit mode, the setup flow): see {@link #holdLevels}. */
    @NonNull private final java.util.Set<String> mLevelHolders = new java.util.HashSet<>();
    /**
     * Told when the resident levels have settled and some may no longer be wanted: the editor let
     * the capture go ({@link #retainCapture}), the last holder let the levels go
     * ({@link #holdLevels}), or a new level was stored while nobody was choosing. Its owner waits out {@link #IN_USE_WINDOW_MS} and calls
     * {@link #releaseUnwanted}.
     */
    @Nullable private Runnable mOnSettled;
    /** Debug counters, for tests and traces: captures begun and blur jobs run. */
    private int mCapturesBegun;
    @NonNull private final java.util.concurrent.atomic.AtomicInteger mBlursRun =
        new java.util.concurrent.atomic.AtomicInteger();

    // ---- The composed frames: a Layered photo's layers parted on the page the row rests on ----

    /**
     * The composed frame the row's rest wants ({@link LayeredGlassFrame}); {@link
     * LayeredGlassFrame#FLAT}, with no Layered photo or where its layers register, costs nothing.
     */
    private long mWantKey = LayeredGlassFrame.FLAT;
    @Nullable private Composer mComposer;
    /** True from the row's first move until it rests again: glass keeps the frame it has. */
    private boolean mCompositionHeld;
    /**
     * Composed frames by radius, beside the photo's own in {@link #mByRadius}, each radius's by
     * the rest key it was cut for, least recently served first: a page cut once is served again
     * on a return without a re-cut, up to {@link #mPagesKept} rests a radius. Radius 0 is never
     * composed: it is the photo the wallpaper's view draws its layers from. Counted against the
     * byte budget with the photo's frames, and the ones not on screen go first.
     */
    @NonNull private final Map<Integer, java.util.LinkedHashMap<Long, Bitmap>> mComposed = new HashMap<>();
    /** The rest key each radius serves its composed frame for now; absent while it serves the photo's. */
    @NonNull private final Map<Integer, Long> mComposedKeys = new HashMap<>();
    /** How many rests' composed frames a radius keeps: the phone's memory tier's (ADR 0065). */
    private int mPagesKept = 1;
    /** Radii a re-cut job is out for, for the current {@link #mComposedGeneration}. */
    @NonNull private final Set<Integer> mComposedPending = new HashSet<>();
    /** Radii whose served composed frame was cut from layers since changed: shown until re-cut. */
    @NonNull private final Set<Integer> mStaleComposed = new HashSet<>();
    /**
     * Bumped by every move, every new wanted key and every clear: a re-cut from an older one is
     * skipped before it decodes, or dropped when it lands. Read by the worker.
     */
    @NonNull private final java.util.concurrent.atomic.AtomicInteger mComposedGeneration =
        new java.util.concurrent.atomic.AtomicInteger();
    /** The composed capture the re-cut jobs of {@link #mComposedCaptureKey} share, or null. */
    @Nullable private SharedCapture mComposedCapture;
    private long mComposedCaptureKey = LayeredGlassFrame.FLAT;
    /**
     * True once a re-cut for the current rest came back with nothing (the layers could not be
     * drawn): glass keeps its frame and later passes do not try again until the rest changes.
     */
    private boolean mRecutFailed;
    /** Debug counter, for tests: composed captures begun. */
    private int mComposedCapturesBegun;

    /**
     * One capture of the wallpaper for one source identity and frame rect. Main thread, except
     * {@link #resolve}, which the job that first needs the pixels runs (the worker, or inline).
     */
    private static final class SharedCapture {
        @NonNull private final FrameCapture mSource;
        @NonNull final Rect frameRect;
        final int orientation;
        final boolean managedSource;
        final int systemWallpaperId;
        final long managedLastModified;
        final long managedLength;
        /** Jobs out that read it. Main thread. Never recycled while one is. */
        int users;
        /**
         * True once its pixels were filed as a resident frame (radius 0 is the capture itself).
         * Main thread. A frame is handed to views - the wall behind the panes, an X11 pane's
         * corner mask - that keep drawing it after the cache lets it go, so such a capture is
         * never recycled; dropping the reference leaves it to the collector.
         */
        boolean handedOut;
        private volatile boolean mResolved;
        @Nullable private volatile Bitmap mBitmap;
        /** The composed drawing for this capture's rest, made once; see {@link #composed}. */
        @Nullable private FrameDrawing mComposed;
        private boolean mComposeTried;
        /** Guards {@link #mDrawers} and the read state's moves out of 0 and 3. Never held long. */
        @NonNull private final Object mLoanLock = new Object();
        /** Jobs between {@link #beginDraw} and {@link #endDraw}. */
        private int mDrawers;
        /** Abandoned while jobs drew: the last of them gives back what is borrowed. */
        private boolean mGiveBackAfterDraw;
        /**
         * 0 untouched, 1 a job began reading it (decoded), 2 abandoned before any did, 3 jobs
         * draw it: what it borrows is given back only when it is abandoned.
         */
        @NonNull private final java.util.concurrent.atomic.AtomicInteger mReadState =
            new java.util.concurrent.atomic.AtomicInteger();

        SharedCapture(@NonNull FrameCapture source, @NonNull Rect frameRect, int orientation,
                      boolean managedSource, int systemWallpaperId, long managedLastModified,
                      long managedLength) {
            mSource = source;
            this.frameRect = new Rect(frameRect);
            this.orientation = orientation;
            this.managedSource = managedSource;
            this.systemWallpaperId = systemWallpaperId;
            this.managedLastModified = managedLastModified;
            this.managedLength = managedLength;
        }

        boolean matches(@NonNull Rect frameRect, int orientation, boolean managedSource,
                        int systemWallpaperId, long managedLastModified, long managedLength) {
            return this.frameRect.equals(frameRect) && this.orientation == orientation
                && this.managedSource == managedSource
                && this.systemWallpaperId == systemWallpaperId
                && this.managedLastModified == managedLastModified
                && this.managedLength == managedLength;
        }

        /** The pixels, decoded on the first call (off the main thread when there is a worker). */
        @Nullable
        synchronized Bitmap resolve() {
            if (mResolved) return mBitmap;
            if (!mReadState.compareAndSet(0, 1)) {
                // Abandoned: what the decode would read has already been given back.
                mBitmap = null;
                mResolved = true;
                return null;
            }
            Bitmap bitmap = mSource.ready;
            try {
                if (bitmap == null && mSource.decode != null) {
                    try {
                        bitmap = mSource.decode.call();
                    } catch (Exception e) {
                        bitmap = null;
                    }
                }
            } finally {
                giveBackSource();
            }
            mBitmap = bitmap;
            mResolved = true;
            return bitmap;
        }

        /**
         * The photo as a drawing: the source's own when it has one (nothing decoded; what it
         * borrows stays borrowed until the capture is abandoned), else the decoded pixels.
         */
        @Nullable
        synchronized FrameDrawing resolveDrawing() {
            FrameDrawing drawing = mSource.drawing;
            if (drawing == null || mResolved) {
                Bitmap bitmap = resolve();
                return bitmap == null || bitmap.isRecycled() ? null : FrameDrawing.of(bitmap);
            }
            synchronized (mLoanLock) {
                if (mReadState.compareAndSet(0, 3) || mReadState.get() == 3) return drawing;
            }
            return null;
        }

        /**
         * A job begins reading it; until its {@link #endDraw}, what the capture borrows is not
         * given back, even when the capture is abandoned meanwhile. Any thread.
         */
        void beginDraw() {
            synchronized (mLoanLock) {
                mDrawers++;
            }
        }

        /** True once abandoned: what it borrows is given back, or will be by the last job drawing. */
        boolean abandoned() {
            return mReadState.get() == 2;
        }

        /** The job is done reading it: gives back what it borrows if it was abandoned meanwhile. */
        void endDraw() {
            boolean giveBack;
            synchronized (mLoanLock) {
                mDrawers--;
                giveBack = mDrawers == 0 && mGiveBackAfterDraw;
                if (giveBack) mGiveBackAfterDraw = false;
            }
            if (giveBack) giveBackSource();
        }

        /**
         * The layers parted as {@code key} says over this capture's photo, composed once for
         * every radius cut from it; null when they cannot be drawn.
         */
        @Nullable
        synchronized FrameDrawing composed(@NonNull Composer composer, @NonNull Rect frameRect, long key) {
            if (mComposeTried) return mComposed;
            mComposeTried = true;
            FrameDrawing photo = resolveDrawing();
            if (photo == null) return null;
            try {
                mComposed = composer.compose(photo, frameRect, key);
            } catch (RuntimeException | OutOfMemoryError failed) {
                mComposed = null;
            }
            return mComposed;
        }

        /**
         * No job will read it any more: gives back what its decode borrows, unless a job already
         * began decoding it (that job gives it back itself). A capture jobs drew from gives it
         * back now: no job is out. Any thread; never blocks on a decode.
         */
        void abandon() {
            boolean giveBack = false;
            synchronized (mLoanLock) {
                if (mReadState.compareAndSet(0, 2) || mReadState.compareAndSet(3, 2)) {
                    // A job still drawing it gives it back when it is done.
                    if (mDrawers > 0) mGiveBackAfterDraw = true;
                    else giveBack = true;
                }
            }
            if (giveBack) giveBackSource();
        }

        private void giveBackSource() {
            Runnable release = mSource.release;
            if (release != null) release.run();
        }

        /** The pixels if they are in hand; null while still to decode or after a failed one. */
        @Nullable
        Bitmap bitmap() {
            return mBitmap;
        }

        /** True when a decode ran and yielded nothing usable: the capture is worth nothing. */
        boolean failed() {
            Bitmap bitmap = mBitmap;
            return mResolved && (bitmap == null || bitmap.isRecycled());
        }
    }

    public WallpaperBlurCache(@NonNull Source source) {
        this(source, null);
    }

    /** @param onCleared runs after every clear, for the module-side state cut from the frames */
    public WallpaperBlurCache(@NonNull Source source, @Nullable Runnable onCleared) {
        this(source, onCleared, DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES);
    }

    /** @param maxBytes the resident-frame byte budget; see {@link #DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES} */
    public WallpaperBlurCache(@NonNull Source source, @Nullable Runnable onCleared, long maxBytes) {
        this(source, onCleared, maxBytes, null, null, null);
    }

    /**
     * With a worker, a miss no longer blocks the caller: {@link #obtain} returns null, the decode
     * and the blur run on {@code worker}, and the frame is stored — and {@code onFrameReady} run —
     * back on the main thread. Without one (tests) a miss is filled inline, as it always was.
     */
    public WallpaperBlurCache(@NonNull Source source, @Nullable Runnable onCleared, long maxBytes,
                              @Nullable Executor worker, @Nullable MainThread mainThread,
                              @Nullable Runnable onFrameReady) {
        mSource = source;
        mOnCleared = onCleared;
        mMaxBytes = maxBytes;
        mWorker = worker;
        mMainThread = mainThread;
        mOnFrameReady = onFrameReady;
    }

    /** The rect the resident frames were captured for, in screen coordinates. */
    public void copyFrameRect(@NonNull Rect out) {
        out.set(mFrameRect);
    }

    public int frameRectWidth() {
        return mFrameRect.width();
    }

    public int frameRectHeight() {
        return mFrameRect.height();
    }

    public int frameRectLeft() {
        return mFrameRect.left;
    }

    public int frameRectTop() {
        return mFrameRect.top;
    }

    /**
     * The live frame rect, for the per-draw readers (the terminal pane glass, the departure
     * snapshot's ground) that would otherwise allocate a {@link Rect} on every frame. Read only.
     */
    @NonNull
    public Rect frameRectRef() {
        return mFrameRect;
    }

    /** True while {@code frame} is one of the resident pre-blurred frames. */
    public boolean containsFrame(@Nullable Bitmap frame) {
        return frame != null && (mByRadius.containsValue(frame) || composedRadiusOf(frame) >= 0);
    }

    /** The Vibrancy the resident frames were baked at: 100 while the program owns the colour. */
    public int bakedVibrancy() {
        return mVibrancy;
    }

    /** The frame tint the resident frames were baked with: none while the program owns the colour. */
    public int bakedFrameTint() {
        return mFrameTint;
    }

    /**
     * The Vibrancy the glass wears now, percent, baked into the frames or applied by the program
     * ({@link Source#glassColourOnDraw}); held while the bakes are held, so a slider drag
     * re-dresses nothing until its release.
     */
    public int glassVibrancyPercent() {
        refreshColour();
        return mColour.vibrancyPercent;
    }

    /** The frame tint the glass wears now; see {@link #glassVibrancyPercent}. */
    public int glassFrameTint() {
        refreshColour();
        return mColour.frameTint;
    }

    /** True while the program applies the glass's colour and the frames stay the raw blur. */
    public boolean glassColourOnDraw() {
        return mSource.glassColourOnDraw();
    }

    private void refreshColour() {
        if (mFrameBakesHeld) return;
        int vibrancy = mSource.glassVibrancyPercent();
        int tint = mSource.glassFrameTint();
        if (!mColour.is(vibrancy, tint)) mColour = GlassColour.of(vibrancy, tint);
    }

    /**
     * The blur radius, in dp, {@code frame} was cut at, or -1 when it is not a resident frame.
     * Does not touch the LRU order.
     */
    public int radiusDpOf(@Nullable Bitmap frame) {
        if (frame == null) return -1;
        for (java.util.Map.Entry<Integer, Bitmap> entry : mByRadius.entrySet()) {
            if (entry.getValue() == frame) return entry.getKey();
        }
        return composedRadiusOf(frame);
    }

    /** The radius {@code frame} is a composed frame of, any rest's, or -1. */
    private int composedRadiusOf(@NonNull Bitmap frame) {
        for (Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>> entry : mComposed.entrySet()) {
            if (entry.getValue().containsValue(frame)) return entry.getKey();
        }
        return -1;
    }

    /** The composed frame {@code blurRadiusDp} serves now, or null; touches no order. */
    @Nullable
    private Bitmap servedComposed(int blurRadiusDp) {
        Long key = mComposedKeys.get(blurRadiusDp);
        java.util.LinkedHashMap<Long, Bitmap> byKey = mComposed.get(blurRadiusDp);
        if (key == null || byKey == null) return null;
        for (Map.Entry<Long, Bitmap> entry : byKey.entrySet()) {
            if (entry.getKey().longValue() == key) return entry.getValue();
        }
        return null;
    }

    /**
     * How many rests' composed frames each radius keeps: 1 cuts a page again on every return, as
     * before; more serves a page cut once until the byte budget or a memory step lets it go.
     */
    public void setPagesKept(int pagesKept) {
        mPagesKept = Math.max(1, pagesKept);
        for (int radius : new ArrayList<>(mComposed.keySet())) trimRests(radius);
    }

    /** Drops {@code blurRadiusDp}'s least recently served rests past {@link #mPagesKept}, never the served one. */
    private void trimRests(int blurRadiusDp) {
        java.util.LinkedHashMap<Long, Bitmap> byKey = mComposed.get(blurRadiusDp);
        if (byKey == null) return;
        Long served = mComposedKeys.get(blurRadiusDp);
        java.util.Iterator<Long> keys = byKey.keySet().iterator();
        while (byKey.size() > mPagesKept && keys.hasNext()) {
            Long key = keys.next();
            // Dropped, never recycled: a surface may still be drawing it.
            if (served == null || key.longValue() != served) keys.remove();
        }
    }

    /** The least recently served composed frame not on screen goes; false when there is none. */
    private boolean dropOneRestNotServed() {
        for (Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>> entry : mComposed.entrySet()) {
            Long served = mComposedKeys.get(entry.getKey());
            java.util.Iterator<Long> keys = entry.getValue().keySet().iterator();
            while (keys.hasNext()) {
                long key = keys.next();
                if (served != null && key == served) continue;
                keys.remove();
                if (entry.getValue().isEmpty()) mComposed.remove(entry.getKey());
                return true;
            }
        }
        return false;
    }

    /**
     * A memory step: every kept composed frame not on screen now goes, so a return to its page
     * cuts it again; returns how many.
     */
    public int dropRestsNotServed() {
        int dropped = 0;
        java.util.Iterator<Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>>> radii =
            mComposed.entrySet().iterator();
        while (radii.hasNext()) {
            Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>> entry = radii.next();
            Long served = mComposedKeys.get(entry.getKey());
            java.util.Iterator<Long> keys = entry.getValue().keySet().iterator();
            while (keys.hasNext()) {
                long key = keys.next();
                if (served != null && key == served) continue;
                keys.remove();
                dropped++;
            }
            if (entry.getValue().isEmpty()) radii.remove();
        }
        return dropped;
    }

    /**
     * The resident frame for {@code blurRadiusDp} as {@link #obtain} would serve it (a Layered
     * photo's composed frame where one is served), or null; never captures or blurs. Live glass's
     * ground layer samples it during a swipe ({@link LiveBackdrop.GroundSource}).
     */
    @Nullable
    public Bitmap peek(int blurRadiusDp) {
        Bitmap frame = mByRadius.get(blurRadiusDp);
        if (frame != null && frame.isRecycled()) frame = null;
        if (blurRadiusDp > 0 && !mComposedKeys.isEmpty()) {
            Bitmap composed = servedComposed(blurRadiusDp);
            if (composed != null && !composed.isRecycled()
                && (LayeredGlassFrame.decide(mWantKey, mCompositionHeld, true,
                    heldKey(blurRadiusDp), frame != null, mFrameBakesHeld)
                    & LayeredGlassFrame.SERVE_COMPOSED) != 0) {
                return composed;
            }
        }
        return frame;
    }

    private long composedKey(int blurRadiusDp) {
        Long key = mComposedKeys.get(blurRadiusDp);
        return key == null ? LayeredGlassFrame.FLAT : key;
    }

    /**
     * The key the served composed frame answers {@link LayeredGlassFrame#decide} with: one no
     * rest wants while it was cut from layers since changed, so it is shown only until re-cut.
     */
    private long heldKey(int blurRadiusDp) {
        return mStaleComposed.contains(blurRadiusDp) ? ~mWantKey : composedKey(blurRadiusDp);
    }

    // ---- Glide: glass follows a slide between kept rests -----------------------------------------

    /** True from the row's first move until it rests: {@link #mGlideNow} is where the layers stand. */
    private boolean mGliding;
    private long mGlideNow = LayeredGlassFrame.FLAT;
    /** One glide per radius: the rest glass shows, the rest it heads for, its frame and how far. */
    private int mGlideCount;
    @NonNull private final int[] mGlideRadius = new int[MAX_CACHED_WALLPAPER_BLUR_RADII];
    @NonNull private final long[] mGlideFrom = new long[MAX_CACHED_WALLPAPER_BLUR_RADII];
    @NonNull private final long[] mGlideTo = new long[MAX_CACHED_WALLPAPER_BLUR_RADII];
    @NonNull private final Bitmap[] mGlideFrame = new Bitmap[MAX_CACHED_WALLPAPER_BLUR_RADII];
    @NonNull private final float[] mGlideAt = new float[MAX_CACHED_WALLPAPER_BLUR_RADII];

    /** Moves when a slide sets out or its glides end; stored surfaces look their radius up again. */
    private int mGlideGeneration;

    @Override
    public void glide(long now) {
        if (!mGliding) mGlideGeneration++;
        mGliding = true;
        mGlideNow = now;
        // A still surface is not redrawn by layers moving under it: the stored glass asks again.
        FrameGlide.moved();
    }

    @Override
    public int glideGeneration() {
        return mGlideGeneration;
    }

    @Override
    public boolean glides() {
        return mGliding || mGlideCount > 0;
    }

    /**
     * The radius whose frame {@link #peek} serves is {@code frame}, or -1: where a stored surface
     * showing {@code frame} glides from. Looked up once per slide per surface.
     */
    @Override
    public int radiusServing(@NonNull Bitmap frame) {
        // Over a copy of the radii: peek reads mByRadius, which is in access order, so asking it
        // while walking the map's own keys moves them under the walk (a crash on pong, 12-20).
        int[] radii = new int[mComposed.size() + mByRadius.size()];
        int n = 0;
        for (int radius : mComposed.keySet()) radii[n++] = radius;
        for (int radius : mByRadius.keySet()) radii[n++] = radius;
        for (int i = 0; i < n; i++) {
            if (peek(radii[i]) == frame) return radii[i];
        }
        return -1;
    }

    /**
     * The frame glass at {@code blurRadiusDp} glides toward over the one {@link #peek} gives, drawn
     * over it at {@link #glideWeight}: while the row moves, the kept frame of the rest the layers
     * head for (or the photo's, heading back where they register), as far as they have come; once
     * it rests there, that frame in full until it is the one served. Null for none: no kept frame
     * ahead, or nothing parted. Allocates nothing but when it picks the rest ahead.
     */
    @Nullable
    public Bitmap glideFrame(int blurRadiusDp) {
        if (blurRadiusDp <= 0 || (!mGliding && mGlideCount == 0)) return null;
        int slot = glideSlot(blurRadiusDp);
        // From the rest whose frame glass shows: the composed frame served, or the photo's own.
        Bitmap shown = peek(blurRadiusDp);
        long from = shown != null && shown == servedComposed(blurRadiusDp)
            ? composedKey(blurRadiusDp) : LayeredGlassFrame.FLAT;
        if (mGliding) {
            float at = slot < 0 || mGlideFrom[slot] != from ? Float.NaN
                : LayeredGlassFrame.along(from, mGlideNow, mGlideTo[slot]);
            if (Float.isNaN(at) || at < -GLIDE_SLACK || at > 1f + GLIDE_SLACK) {
                slot = pickGlide(blurRadiusDp, from, slot);
                if (slot < 0) return null;
                at = LayeredGlassFrame.along(from, mGlideNow, mGlideTo[slot]);
            }
            mGlideAt[slot] = Math.max(0f, Math.min(1f, at));
        } else {
            if (slot < 0) return null;
            // At rest: shown in full until the rest's own frame is served (the one glided to, or
            // a re-cut of the same place), then let go; let go at once on another rest.
            if (!LayeredGlassFrame.samePlace(mGlideTo[slot], mWantKey)
                    || servesWanted(blurRadiusDp, shown)) {
                dropGlide(slot);
                return null;
            }
            mGlideAt[slot] = 1f;
        }
        Bitmap frame = mGlideFrame[slot];
        if (frame == null || frame.isRecycled()) {
            dropGlide(slot);
            return null;
        }
        return frame;
    }

    /** Whether {@code shown}, what {@link #peek} gives for the radius, is the wanted rest's frame. */
    private boolean servesWanted(int blurRadiusDp, @Nullable Bitmap shown) {
        if (shown == null || mCompositionHeld) return false;
        if (shown == servedComposed(blurRadiusDp)) return composedKey(blurRadiusDp) == mWantKey;
        return mWantKey == LayeredGlassFrame.FLAT && shown == mByRadius.get(blurRadiusDp);
    }

    /** How much of {@link #glideFrame} shows over the frame glass has, 0 to 1; 0 with none. */
    public float glideWeight(int blurRadiusDp) {
        int slot = glideSlot(blurRadiusDp);
        return slot < 0 ? 0f : mGlideAt[slot];
    }

    /** How far past either rest the layers may stand before glass looks for another rest ahead. */
    private static final float GLIDE_SLACK = 0.05f;

    private int glideSlot(int blurRadiusDp) {
        for (int i = 0; i < mGlideCount; i++) if (mGlideRadius[i] == blurRadiusDp) return i;
        return -1;
    }

    /**
     * Picks the rest the layers head for from {@code from}: among the frames kept for the radius
     * and the photo's own, the one whose line from {@code from} the layers lie nearest, once they
     * have set out along it. Returns its slot, or -1 (and none kept) when there is none.
     */
    private int pickGlide(int blurRadiusDp, long from, int slot) {
        mGlideBestKey = LayeredGlassFrame.FLAT;
        mGlideBest = null;
        mGlideBestOff = Float.MAX_VALUE;
        mGlideBestReach = Float.MAX_VALUE;
        java.util.LinkedHashMap<Long, Bitmap> byKey = mComposed.get(blurRadiusDp);
        if (byKey != null) {
            for (Map.Entry<Long, Bitmap> entry : byKey.entrySet()) {
                considerGlide(from, entry.getKey(), entry.getValue());
            }
        }
        if (from != LayeredGlassFrame.FLAT) {
            considerGlide(from, LayeredGlassFrame.FLAT, mByRadius.get(blurRadiusDp));
        }
        Bitmap best = mGlideBest;
        long bestKey = mGlideBestKey;
        mGlideBest = null;
        if (best == null) {
            if (slot >= 0) dropGlide(slot);
            return -1;
        }
        if (slot < 0) {
            if (mGlideCount >= mGlideRadius.length) return -1;
            slot = mGlideCount++;
            mGlideRadius[slot] = blurRadiusDp;
        }
        mGlideFrom[slot] = from;
        mGlideTo[slot] = bestKey;
        mGlideFrame[slot] = best;
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "glide r=" + blurRadiusDp + " from=" + Long.toHexString(from)
                + " to=" + Long.toHexString(bestKey) + " f=" + MotionLog.tag(best));
        }
        return slot;
    }

    private long mGlideBestKey;
    @Nullable private Bitmap mGlideBest;
    private float mGlideBestOff;
    private float mGlideBestReach;

    /**
     * One candidate rest for {@link #pickGlide}: taken when the layers lie nearer its line, or as
     * near (within {@link #GLIDE_ON_LINE_PX}) and it is the nearer rest, so a slide past one page
     * toward the next heads for the page it reaches first.
     */
    private void considerGlide(long from, long key, @Nullable Bitmap frame) {
        if (frame == null || frame.isRecycled() || LayeredGlassFrame.samePlace(key, from)) return;
        float at = LayeredGlassFrame.along(from, mGlideNow, key);
        if (Float.isNaN(at) || at <= GLIDE_SLACK || at > 1f + GLIDE_SLACK) return;
        float off = LayeredGlassFrame.offLine(from, mGlideNow, key, at);
        float reach = LayeredGlassFrame.offLine(from, key, key, 0f);
        boolean nearer = off < mGlideBestOff - GLIDE_ON_LINE_PX * GLIDE_ON_LINE_PX;
        boolean asNear = off <= mGlideBestOff + GLIDE_ON_LINE_PX * GLIDE_ON_LINE_PX;
        if (!nearer && !(asNear && reach < mGlideBestReach)) return;
        mGlideBestKey = key;
        mGlideBest = frame;
        mGlideBestOff = off;
        mGlideBestReach = reach;
    }

    /** How far off a rest's line (px) the layers may lie and still count as on it. */
    private static final float GLIDE_ON_LINE_PX = 2f;

    private void dropGlide(int slot) {
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "glide-end r=" + mGlideRadius[slot] + " f="
                + MotionLog.tag(mGlideFrame[slot]) + " at=" + mGlideAt[slot]);
        }
        int last = --mGlideCount;
        mGlideRadius[slot] = mGlideRadius[last];
        mGlideFrom[slot] = mGlideFrom[last];
        mGlideTo[slot] = mGlideTo[last];
        mGlideFrame[slot] = mGlideFrame[last];
        mGlideAt[slot] = mGlideAt[last];
        mGlideFrame[last] = null;
    }

    private void dropGlides() {
        boolean had = mGliding || mGlideCount > 0;
        mGliding = false;
        while (mGlideCount > 0) dropGlide(mGlideCount - 1);
        if (had) {
            mGlideGeneration++;
            FrameGlide.moved();
        }
    }

    @Override
    public void layersChanged() {
        dropGlides();
        supersedeRecuts();
        java.util.Iterator<Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>>> radii =
            mComposed.entrySet().iterator();
        while (radii.hasNext()) {
            Map.Entry<Integer, java.util.LinkedHashMap<Long, Bitmap>> entry = radii.next();
            Long served = mComposedKeys.get(entry.getKey());
            Bitmap shown = served == null ? null : entry.getValue().get(served);
            // Dropped, never recycled: a surface may still be drawing one.
            entry.getValue().clear();
            if (shown == null) {
                mComposedKeys.remove(entry.getKey());
                radii.remove();
                continue;
            }
            entry.getValue().put(served, shown);
            mStaleComposed.add(entry.getKey());
        }
        if (mWantKey != LayeredGlassFrame.FLAT) requestPass();
    }

    /**
     * The least blurred resident frame, or null; never captures or blurs (edit mode's Look tiles
     * blur a small crop of it again at each Look's radius).
     */
    @Nullable
    public Bitmap peekSharpest() {
        Bitmap best = null;
        int bestRadius = Integer.MAX_VALUE;
        for (java.util.Map.Entry<Integer, Bitmap> entry : mByRadius.entrySet()) {
            Bitmap frame = entry.getValue();
            if (frame == null || frame.isRecycled() || entry.getKey() >= bestRadius) continue;
            best = frame;
            bestRadius = entry.getKey();
        }
        return best;
    }

    /** Visible for tests: how many radii are resident right now. */
    public int residentRadiiCount() {
        return mByRadius.size();
    }

    /** Visible for tests: whether this radius is resident without touching LRU recency order. */
    public boolean hasRadius(int blurRadiusDp) {
        return mByRadius.containsKey(blurRadiusDp);
    }

    /** Bytes the resident frames hold, the figure the byte budget is charged against. */
    public long residentBytes() {
        long total = 0L;
        for (Bitmap frame : mByRadius.values())
            if (frame != null && !frame.isRecycled()) total += frame.getAllocationByteCount();
        for (java.util.LinkedHashMap<Long, Bitmap> byKey : mComposed.values())
            for (Bitmap frame : byKey.values())
                if (frame != null && !frame.isRecycled()) total += frame.getAllocationByteCount();
        return total;
    }

    /** Visible for tests: how many composed frames are resident right now. */
    public int composedCount() {
        int count = 0;
        for (java.util.LinkedHashMap<Long, Bitmap> byKey : mComposed.values()) count += byKey.size();
        return count;
    }

    /** Visible for tests: the key the composed frame for {@code blurRadiusDp} was cut for. */
    public long composedKeyOf(int blurRadiusDp) {
        return composedKey(blurRadiusDp);
    }

    /** Debug counter: how many composed captures the cache has begun. */
    public int composedCapturesBegun() {
        return mComposedCapturesBegun;
    }

    /** True while a re-cut job is out for {@code blurRadiusDp}. */
    public boolean isComposedPending(int blurRadiusDp) {
        return mComposedPending.contains(blurRadiusDp);
    }

    /**
     * The pre-blurred frame for {@code blurRadiusDp}, or null while there is none: nothing could
     * be captured, or — with a worker — the capture and blur are running off the main thread and
     * {@code onFrameReady} will ask for a re-render when they land. A miss used to decode the
     * wallpaper and blur it right here, ~100 ms per radius on the main thread (Pong, 2026-09-09).
     */
    @Nullable
    public Bitmap obtain(int blurRadiusDp, @NonNull View wallpaperFrame) {
        Bitmap flat = obtainFlat(blurRadiusDp, wallpaperFrame);
        // No Layered photo parted anywhere: one compare, nothing else.
        if (blurRadiusDp <= 0 || (mWantKey == LayeredGlassFrame.FLAT && mComposedKeys.isEmpty())) {
            return flat;
        }
        return composedOr(blurRadiusDp, flat, wallpaperFrame);
    }

    /**
     * Applies {@link LayeredGlassFrame#decide} to one radius: the composed frame held for it, or
     * the photo's own {@code flat}; a re-cut started, or a composed frame let go.
     */
    @Nullable
    private Bitmap composedOr(int blurRadiusDp, @Nullable Bitmap flat, @NonNull View wallpaperFrame) {
        java.util.LinkedHashMap<Long, Bitmap> byKey = mComposed.get(blurRadiusDp);
        if (byKey != null) byKey.values().removeIf(frame -> frame == null || frame.isRecycled());
        Bitmap held = servedComposed(blurRadiusDp);
        if (held == null) {
            mComposedKeys.remove(blurRadiusDp);
            mStaleComposed.remove(blurRadiusDp);
        }
        // A rest cut before, and kept: served again at once, eased in as a re-cut is.
        if (!mCompositionHeld && mWantKey != LayeredGlassFrame.FLAT && byKey != null
                && composedKey(blurRadiusDp) != mWantKey) {
            Bitmap kept = byKey.get(mWantKey);
            if (kept != null) {
                if (MotionLog.enabled) {
                    MotionLog.log("glass-cache", "kept r=" + blurRadiusDp + " key="
                        + Long.toHexString(mWantKey) + " f=" + MotionLog.tag(kept));
                }
                held = kept;
                mComposedKeys.put(blurRadiusDp, mWantKey);
                mCrossfadedRadii.add(blurRadiusDp);
            }
        }
        boolean flatReady = flat != null && mByRadius.get(blurRadiusDp) == flat;
        int answer = LayeredGlassFrame.decide(mWantKey, mCompositionHeld, held != null,
            heldKey(blurRadiusDp), flatReady, mFrameBakesHeld);
        if ((answer & LayeredGlassFrame.DROP_COMPOSED) != 0) {
            // Back to the photo; the composed frame stays kept for a return to its rest, unless
            // it was cut from layers since changed.
            Long served = mComposedKeys.remove(blurRadiusDp);
            if (mStaleComposed.remove(blurRadiusDp) && served != null && byKey != null) {
                byKey.remove(served);
                if (byKey.isEmpty()) mComposed.remove(blurRadiusDp);
            }
            // Eased back to the photo, as a re-cut is eased in.
            mCrossfadedRadii.add(blurRadiusDp);
        }
        if (MotionLog.enabled && (answer & LayeredGlassFrame.DROP_COMPOSED) != 0) {
            MotionLog.log("glass-cache", "photo r=" + blurRadiusDp + " f=" + MotionLog.tag(flat));
        }
        if ((answer & LayeredGlassFrame.RECUT) != 0) startRecut(blurRadiusDp, wallpaperFrame);
        return (answer & LayeredGlassFrame.SERVE_COMPOSED) != 0 ? held : flat;
    }

    @Nullable
    private Bitmap obtainFlat(int blurRadiusDp, @NonNull View wallpaperFrame) {
        // The wallpaper scene's live frame is blurred at the radius glass is asking for.
        com.termux.app.chrome.scene.LiveSceneFrame.noteBlurRadius(blurRadiusDp);
        mLastAskedMs.put(blurRadiusDp, mClockMs.getAsLong());
        Rect frameRect = mSource.wallpaperFrameRect();
        boolean managedSource = mSource.useManagedWallpaperSource();
        int systemWallpaperId = mSource.systemWallpaperId();
        long managedLastModified = managedSource ? mSource.managedWallpaperLastModified() : -1L;
        long managedLength = managedSource ? mSource.managedWallpaperLength() : -1L;
        // A new Vibrancy or frame tint makes every resident frame wrong, as a new wallpaper does;
        // held, both wait for the release and the frames keep what they were baked at. While the
        // program applies them the frames bake neither.
        refreshColour();
        final boolean onDraw = !mFrameBakesHeld && mSource.glassColourOnDraw();
        final int vibrancy = mFrameBakesHeld ? mVibrancy
            : onDraw ? GlassVibrancy.NO_VIBRANCY : mColour.vibrancyPercent;
        final int frameTint = mFrameBakesHeld ? mFrameTint
            : onDraw ? GlassFrameTint.NONE : mColour.frameTint;
        boolean sameSource = sourceStillMatches(frameRect, managedSource, systemWallpaperId,
            managedLastModified, managedLength);
        boolean sourceValid = sameSource && vibrancy == mVibrancy && frameTint == mFrameTint;
        if (sourceValid) {
            Bitmap cached = mByRadius.get(blurRadiusDp);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
            if (mFrameBakesHeld) {
                // A held drag never captures or bakes: a radius with no frame is answered with the
                // nearest one resident, and the release bakes the one radius it settled on.
                return heldStandIn(blurRadiusDp);
            }
        } else if (!mByRadius.isEmpty() || !mPending.isEmpty()) {
            // Only a cache holding frames of another source needs emptying. Right after a clear the
            // recorded source is blank and nothing is resident, and clearing again would throw
            // away the crossfade marks the wallpaper-change clear has just set. A re-bake (same
            // picture, a new Vibrancy or tint) keeps the capture to blur again.
            doClear(false, sameSource);
        }
        if (mWorker != null && mMainThread != null && mPending.contains(blurRadiusDp)) {
            return null;
        }
        final int orientation = mSource.orientation();
        final SharedCapture capture = captureFor(frameRect, orientation, managedSource,
            systemWallpaperId, managedLastModified, managedLength, wallpaperFrame);
        if (capture == null) {
            return null;
        }
        final Rect frameRectCopy = new Rect(frameRect);
        mVibrancy = vibrancy;
        mFrameTint = frameTint;
        capture.users++;
        if (mWorker == null || mMainThread == null) {
            Bitmap blurred = captureAndBlur(capture, blurRadiusDp, vibrancy, frameTint);
            capture.users--;
            if (blurred != null) {
                store(capture, blurRadiusDp, blurred, frameRectCopy, orientation, managedSource,
                    systemWallpaperId, managedLastModified, managedLength);
            }
            settleCapture(capture);
            return blurred;
        }
        mPending.add(blurRadiusDp);
        // The source is recorded now, so the next request for another radius sees a valid source
        // with a frame in flight rather than a source it has never seen — which would clear the
        // cache, forget the pending job and drop its result as stale.
        recordSource(frameRectCopy, orientation, managedSource, systemWallpaperId,
            managedLastModified, managedLength);
        final int generation = mGeneration;
        final MainThread mainThread = mMainThread;
        final Runnable job = () -> {
            final Bitmap blurred = captureAndBlur(capture, blurRadiusDp, vibrancy, frameTint);
            mainThread.post(() -> {
                capture.users--;
                mPending.remove(blurRadiusDp);
                if (blurred == null) {
                    settleCapture(capture);
                    return;
                }
                if (generation != mGeneration) {
                    // The wallpaper, orientation or frame moved while this was in flight. This
                    // result was never handed out, so it may be recycled; radius 0 is the capture
                    // itself, which the capture's own release decides about.
                    if (blurred != capture.bitmap()) blurred.recycle();
                    settleCapture(capture);
                    return;
                }
                store(capture, blurRadiusDp, blurred, frameRectCopy, orientation, managedSource,
                    systemWallpaperId, managedLastModified, managedLength);
                settleCapture(capture);
                if (mOnFrameReady != null) mOnFrameReady.run();
            });
        };
        try {
            mWorker.execute(job);
        } catch (RejectedExecutionException rejected) {
            capture.users--;
            settleCapture(capture);
            // The worker was shut down under us: the renderer is being destroyed while a commit it
            // had already booked is still landing (a night-mode flip recreates the activity, and
            // the last commit of the old one ran after its onDestroy). There is no frame to fill
            // and nobody left to hand it to — answer the miss with null, as for any capture that
            // cannot happen right now, and forget the radius so a live cache never waits on it.
            mPending.remove(blurRadiusDp);
            return null;
        }
        return null;
    }

    /**
     * Holds a new frame tint back while {@code held}: the resident frames stay, and a radius
     * filled meanwhile takes the tint they were baked with. A drag of Tint or Opacity moves the
     * frame tint on every tick, and each move would re-bake every frame; held, the release bakes
     * once, on the next obtain. Vibrancy is held the same way.
     *
     * <p>The blur radius is held too. A Glass drag moves the radius a dp at a time, and each new
     * radius was a capture and a blur — on the managed wallpaper a full-size bitmap drawn on the
     * main thread — that also pushed other surfaces' radii out of the LRU. Held, a radius with no
     * frame is answered with the nearest resident one ({@link #heldStandIn}) and nothing is
     * captured, blurred or stored; the release asks every surface to render again, so each asks
     * for its real radius and the one the drag settled on is baked once.</p>
     */
    public void holdFrameBakes(boolean held) {
        if (mFrameBakesHeld == held) return;
        mFrameBakesHeld = held;
        if (held) return;
        mHeldStandIns.clear();
        boolean served = mServedStandIn;
        mServedStandIn = false;
        // A surface drawing a stand-in recorded the radius it asked for, so nothing would ask
        // again by itself; the same re-render a landed frame triggers sends every one back.
        if (served && mOnFrameReady != null) {
            if (mMainThread != null) mMainThread.post(mOnFrameReady);
            else mOnFrameReady.run();
        }
    }

    /** True while {@link #holdFrameBakes} holds. */
    public boolean areFrameBakesHeld() {
        return mFrameBakesHeld;
    }

    // ---- The composed frames ---------------------------------------------------------------------

    /**
     * The row moves: every radius keeps the frame it serves now, composed or not, and a re-cut
     * still in flight is dropped (skipped before it decodes when it has not begun). Once per move.
     */
    @Override
    public void holdComposition() {
        if (mCompositionHeld) return;
        mCompositionHeld = true;
        if (MotionLog.enabled) MotionLog.log("glass-cache", "hold want=" + Long.toHexString(mWantKey));
        supersedeRecuts();
    }

    /**
     * The row rests where the layers stand as {@code key} says. A new key drops any re-cut in
     * flight; the next pass re-cuts each radius a visible surface asks for (or, for
     * {@link LayeredGlassFrame#FLAT}, eases back to the photo's frames), each landing eased in.
     */
    @Override
    public void wantComposition(long key, @Nullable Composer composer) {
        if (key == LayeredGlassFrame.FLAT) composer = null;
        // At rest: a glide toward this rest stays up until its frame is served (glideFrame).
        if (mGliding) FrameGlide.moved();
        mGliding = false;
        boolean changed = key != mWantKey || composer != mComposer;
        boolean wasHeld = mCompositionHeld;
        mCompositionHeld = false;
        if (changed) supersedeRecuts();
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "want key=" + Long.toHexString(key) + " changed=" + changed
                + " wasHeld=" + wasHeld);
        }
        mWantKey = key;
        mComposer = composer;
        if (!changed && !wasHeld) return;
        if (key == LayeredGlassFrame.FLAT && mComposedKeys.isEmpty()) return;
        // The surfaces ask for their frames on a pass; this rest wants one, once.
        requestPass();
    }

    /** The composed frame the row's rest wants now; {@link LayeredGlassFrame#FLAT} for the photo. */
    public long wantedComposition() {
        return mWantKey;
    }

    private void requestPass() {
        Runnable ready = mOnFrameReady;
        if (ready == null) return;
        if (mMainThread != null) mMainThread.post(ready);
        else ready.run();
    }

    /** Every re-cut out or begun is from an older rest: none of them will be filed. */
    private void supersedeRecuts() {
        mComposedGeneration.incrementAndGet();
        mComposedPending.clear();
        mRecutFailed = false;
        SharedCapture capture = mComposedCapture;
        mComposedCapture = null;
        if (capture != null) settleCapture(capture);
    }

    /**
     * Cuts the composed frame {@link #mWantKey} wants for {@code blurRadiusDp}: one capture of the
     * photo, the layers drawn onto it and the blur, all on the worker, shared by every radius
     * asked for meanwhile. Lands through {@link #landRecut}.
     */
    private void startRecut(int blurRadiusDp, @NonNull View wallpaperFrame) {
        if (mRecutFailed || mComposedPending.contains(blurRadiusDp) || mComposer == null) return;
        final long key = mWantKey;
        final SharedCapture capture = composedCaptureFor(key, wallpaperFrame);
        if (capture == null) return;
        final int vibrancy = mVibrancy;
        final int frameTint = mFrameTint;
        final int composedGeneration = mComposedGeneration.get();
        final int generation = mGeneration;
        final Composer composer = mComposer;
        final java.util.concurrent.atomic.AtomicInteger current = mComposedGeneration;
        capture.users++;
        mComposedPending.add(blurRadiusDp);
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "recut r=" + blurRadiusDp + " key=" + Long.toHexString(key));
        }
        if (mWorker == null || mMainThread == null) {
            Bitmap blurred = composeAndBake(capture, composer, key, blurRadiusDp, vibrancy,
                frameTint, current, composedGeneration);
            landRecut(capture, blurRadiusDp, blurred, key, composedGeneration, generation);
            return;
        }
        final MainThread mainThread = mMainThread;
        final Runnable job = () -> {
            final Bitmap blurred = composeAndBake(capture, composer, key, blurRadiusDp, vibrancy,
                frameTint, current, composedGeneration);
            mainThread.post(() -> landRecut(capture, blurRadiusDp, blurred, key,
                composedGeneration, generation));
        };
        try {
            mWorker.execute(job);
        } catch (RejectedExecutionException rejected) {
            capture.users--;
            mComposedPending.remove(blurRadiusDp);
            settleCapture(capture);
        }
    }

    /**
     * Main thread: files a re-cut if it is still for the rest the row is at, eased in; anything
     * else is dropped and glass keeps the frame it has.
     */
    private void landRecut(@NonNull SharedCapture capture, int blurRadiusDp,
                           @Nullable Bitmap blurred, long key, int composedGeneration,
                           int generation) {
        capture.users--;
        boolean current = composedGeneration == mComposedGeneration.get()
            && generation == mGeneration && key == mWantKey;
        if (current) mComposedPending.remove(blurRadiusDp);
        if (current && blurred == null) mRecutFailed = true;
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "landed r=" + blurRadiusDp + " key=" + Long.toHexString(key)
                + " f=" + MotionLog.tag(blurred) + " filed=" + (blurred != null && current));
        }
        if (blurred == null || !current) {
            // Never handed out: recycled, unless it is the capture itself, which settles below.
            if (blurred != null && blurred != capture.bitmap()) blurred.recycle();
            settleCapture(capture);
            return;
        }
        java.util.LinkedHashMap<Long, Bitmap> byKey = mComposed.get(blurRadiusDp);
        if (byKey == null) {
            byKey = new java.util.LinkedHashMap<>(4, 0.75f, true);
            mComposed.put(blurRadiusDp, byKey);
        }
        // The same rest with an older picture of the widget behind is never wanted again, nor a
        // frame cut from layers since changed.
        byKey.keySet().removeIf(held -> LayeredGlassFrame.samePlace(held, key));
        Long stale = mStaleComposed.remove(blurRadiusDp) ? mComposedKeys.get(blurRadiusDp) : null;
        if (stale != null) byKey.remove(stale);
        byKey.put(key, blurred);
        mComposedKeys.put(blurRadiusDp, key);
        trimRests(blurRadiusDp);
        mCrossfadedRadii.add(blurRadiusDp);
        evictForBudget(blurRadiusDp, true);
        settleCapture(capture);
        if (mOnFrameReady != null) mOnFrameReady.run();
    }

    /**
     * The composed capture for {@code key}: the one in flight when it still is, else a new one: a
     * fresh capture of the photo, with {@link #mComposer} drawing the layers onto it inside the
     * same worker job that decodes it. Null when nothing can be captured right now.
     */
    @Nullable
    private SharedCapture composedCaptureFor(long key, @NonNull View wallpaperFrame) {
        SharedCapture held = mComposedCapture;
        if (held != null && mComposedCaptureKey == key && !held.failed()) return held;
        if (held != null) {
            mComposedCapture = null;
            settleCapture(held);
        }
        if (mComposer == null || mFrameRect.isEmpty()) return null;
        final Rect frameRect = new Rect(mFrameRect);
        final FrameCapture photo = mSource.beginCapture(frameRect, wallpaperFrame);
        if (photo == null) return null;
        // The photo itself: its composed drawing is made from it once, by the first job.
        SharedCapture capture = new SharedCapture(photo, frameRect, mOrientation,
            mManagedSource, mSystemId, mManagedLastModified, mManagedLength);
        mComposedCapture = capture;
        mComposedCaptureKey = key;
        mLiveCaptures.add(capture);
        mComposedCapturesBegun++;
        return capture;
    }

    /**
     * Worker: the composed frame for {@code key} at one radius, drawn straight into the bake. A
     * rest the row has already left is skipped before anything is drawn.
     */
    @Nullable
    private Bitmap composeAndBake(@NonNull SharedCapture capture, @NonNull Composer composer,
                                  long key, int blurRadiusDp, int vibrancy, int frameTint,
                                  @NonNull java.util.concurrent.atomic.AtomicInteger current,
                                  int generation) {
        if (current.get() != generation) return null;
        Trace.beginSection("Blur.compose");
        capture.beginDraw();
        try {
            // Abandoned before this job began: what it borrows may be gone already.
            if (capture.abandoned()) return null;
            FrameDrawing composed = capture.composed(composer, capture.frameRect, key);
            if (composed == null || current.get() != generation) return null;
            mBlursRun.incrementAndGet();
            return mSource.bakeDrawing(composed, blurRadiusDp, vibrancy, frameTint,
                mSource.publishesHardwareFrames());
        } catch (RuntimeException | OutOfMemoryError failed) {
            return null;
        } finally {
            capture.endDraw();
            Trace.endSection();
        }
    }

    /**
     * Any thread: {@code drawing} drawn into a new software bitmap of its size, or null when it
     * can no longer be drawn or the bitmap cannot be made.
     */
    @Nullable
    public static Bitmap drawnInSoftware(@NonNull FrameDrawing drawing) {
        Bitmap[] out = {null};
        try {
            boolean ran = drawing.whileHeld(() -> {
                out[0] = Bitmap.createBitmap(Math.max(1, drawing.width()),
                    Math.max(1, drawing.height()), Bitmap.Config.ARGB_8888);
                drawing.draw(new android.graphics.Canvas(out[0]));
            });
            return ran ? out[0] : null;
        } catch (RuntimeException | OutOfMemoryError failed) {
            if (out[0] != null) out[0].recycle();
            return null;
        }
    }

    /**
     * Held: the resident frame that stands in for {@code blurRadiusDp}, or null when nothing is
     * resident. The nearest radius asked for earlier in the hold passes its stand-in on, so a
     * surface dragged away from its radius keeps the frame it began with; a resident radius
     * strictly nearer than any of those is taken instead, being that much closer to the look.
     * Touches no capture and no blur.
     */
    @Nullable
    private Bitmap heldStandIn(int blurRadiusDp) {
        int bestRadius = 0;
        int bestDistance = Integer.MAX_VALUE;
        for (Map.Entry<Integer, Integer> entry : mHeldStandIns.entrySet()) {
            Bitmap frame = mByRadius.get(entry.getValue());
            if (frame == null || frame.isRecycled()) continue;
            int distance = Math.abs(entry.getKey() - blurRadiusDp);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestRadius = entry.getValue();
            }
        }
        for (Map.Entry<Integer, Bitmap> entry : mByRadius.entrySet()) {
            Bitmap frame = entry.getValue();
            if (frame == null || frame.isRecycled()) continue;
            int distance = Math.abs(entry.getKey() - blurRadiusDp);
            // Strictly nearer: a tie stays with the frame the drag began from.
            if (distance < bestDistance) {
                bestDistance = distance;
                bestRadius = entry.getKey();
            }
        }
        if (bestDistance == Integer.MAX_VALUE) return null;
        mHeldStandIns.put(blurRadiusDp, bestRadius);
        mServedStandIn = true;
        return mByRadius.get(bestRadius);
    }

    /**
     * Keeps the unblurred capture between blurs while {@code retain}: every re-bake the Look
     * editor causes (a Tint, Opacity or Vibrancy release, a Glass release) blurs the one capture
     * again rather than reading the wallpaper again. Off, a capture lives only as long as the jobs
     * that read it. The capture is the frame rect at full size — a 1.5×-wide frame on 1080x2412 is
     * ~15.6 MB — and the radius-0 frame, when resident, is that same bitmap, so it then costs
     * nothing more. Dropped on every {@link #clear}, a wallpaper change and a trim.
     */
    public void retainCapture(boolean retain) {
        if (mRetainCapture == retain) return;
        mRetainCapture = retain;
        if (!retain && mCapture != null) settleCapture(mCapture);
        if (!retain && mLevelHolders.isEmpty() && mOnSettled != null) mOnSettled.run();
    }

    /**
     * Keeps every resident level while {@code holder} holds: edit mode, or the setup flow's Look
     * step, is showing and the person may come back to any Frost or Look they crossed, so nothing
     * they tried is let go until they leave. The last holder letting go settles the levels
     * ({@link #mOnSettled}). Costs nothing by itself; unlike {@link #retainCapture} it keeps no
     * capture.
     */
    public void holdLevels(@NonNull String holder, boolean hold) {
        boolean changed = hold ? mLevelHolders.add(holder) : mLevelHolders.remove(holder);
        if (changed && !hold && !choosing() && mOnSettled != null) mOnSettled.run();
    }

    /** Whether the person is still choosing: the Look editor holds the capture or someone the levels. */
    private boolean choosing() {
        return mRetainCapture || !mLevelHolders.isEmpty();
    }

    /** See {@link #mOnSettled}; null for none. */
    public void setOnSettled(@Nullable Runnable onSettled) {
        mOnSettled = onSettled;
    }

    /**
     * Lets go of every resident level outside {@code wanted}, flat and composed: the levels a Look
     * the person tried and left still held. Nothing while the person is choosing (the Look editor
     * holds the capture, or edit mode or the setup flow holds the levels: a drag may come back to
     * any level it crossed), and never a level asked for within
     * {@link #IN_USE_WINDOW_MS}: a surface drawing it is still asking. Frames are dropped, never
     * recycled, as {@link #evictForBudget} drops them; a level let go too eagerly is simply baked
     * again when it is next asked for.
     *
     * @return how many levels were let go
     */
    public int releaseUnwanted(@NonNull java.util.Set<Integer> wanted) {
        if (choosing()) return 0;
        long now = mClockMs.getAsLong();
        int released = 0;
        java.util.Iterator<Integer> radii = mByRadius.keySet().iterator();
        while (radii.hasNext()) {
            int radius = radii.next();
            if (radius == 0 || wanted.contains(radius) || isInUse(radius, now)) continue;
            radii.remove();
            mLastAskedMs.remove(radius);
            released++;
        }
        java.util.Iterator<Integer> composed = mComposed.keySet().iterator();
        while (composed.hasNext()) {
            int radius = composed.next();
            if (wanted.contains(radius) || isInUse(radius, now)) continue;
            composed.remove();
            mComposedKeys.remove(radius);
            mStaleComposed.remove(radius);
        }
        // A stand-in that pointed at a level let go points nowhere now.
        mHeldStandIns.values().removeIf(standIn -> !mByRadius.containsKey(standIn));
        return released;
    }

    /** Visible for tests: true while an unblurred capture is held for the next blur. */
    public boolean holdsCapture() {
        return mCapture != null;
    }

    /** Debug counter: how many wallpaper captures the cache has begun. */
    public int capturesBegun() {
        return mCapturesBegun;
    }

    /** Debug counter: how many blur-and-bake jobs have run (each one a {@code Blur.miss}). */
    public int blursRun() {
        return mBlursRun.get();
    }

    /**
     * The capture for this source and frame rect: the one held or in flight when it still
     * matches, else a new one begun. Null when nothing can be captured right now.
     */
    @Nullable
    private SharedCapture captureFor(@NonNull Rect frameRect, int orientation,
                                     boolean managedSource, int systemWallpaperId,
                                     long managedLastModified, long managedLength,
                                     @NonNull View wallpaperFrame) {
        SharedCapture held = mCapture;
        if (held != null && held.matches(frameRect, orientation, managedSource,
                systemWallpaperId, managedLastModified, managedLength) && !held.failed()) {
            return held;
        }
        dropCapture();
        FrameCapture begun = mSource.beginCapture(frameRect, wallpaperFrame);
        if (begun == null) return null;
        mCapturesBegun++;
        SharedCapture capture = new SharedCapture(begun, frameRect, orientation, managedSource,
            systemWallpaperId, managedLastModified, managedLength);
        mCapture = capture;
        mLiveCaptures.add(capture);
        return capture;
    }

    /** Lets the current capture go; recycled once no job reads it. */
    private void dropCapture() {
        SharedCapture capture = mCapture;
        mCapture = null;
        if (capture != null) settleCapture(capture);
    }

    /**
     * Main thread: releases {@code capture} if nothing needs it — no job reading it, and not the
     * capture held for the next blur. What its decode borrowed is given back if no job ever read
     * it. Its pixels are recycled only if they were never handed out as a frame (radius 0 is the
     * capture itself): a view may still be drawing a frame long after the cache let it go.
     */
    private void settleCapture(@NonNull SharedCapture capture) {
        if (capture.users > 0) return;
        if (capture == mCapture) {
            if (mRetainCapture && !capture.failed()) return;
            mCapture = null;
        }
        // A composed capture lives only as long as its jobs: it is never handed out.
        if (capture == mComposedCapture) mComposedCapture = null;
        if (!mLiveCaptures.remove(capture)) return;
        capture.abandon();
        if (!capture.handedOut) recycleUnlessHeld(capture.bitmap());
    }

    /**
     * The worker was shut down ({@code shutdownNow}): a job it never ran will never post back,
     * so its capture is never settled. What each such capture's decode borrowed is given back
     * now; a job already reading gives it back itself. Main thread.
     */
    public void abandonQueuedJobs() {
        for (SharedCapture capture : new ArrayList<>(mLiveCaptures)) capture.abandon();
        mPending.clear();
        mComposedPending.clear();
    }

    /**
     * Recycles {@code bitmap}, a capture never handed out, unless something still holds it: a
     * resident frame, a live capture (a job may be reading it on the worker), or a view drawing
     * it. A frame that was handed out is never passed here.
     */
    private void recycleUnlessHeld(@Nullable Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return;
        if (mByRadius.containsValue(bitmap)) return;
        for (SharedCapture capture : mLiveCaptures)
            if (capture.bitmap() == bitmap) return;
        if (mSource.isFrameInUse(bitmap)) return;
        bitmap.recycle();
    }

    /** True while a worker job is out for {@code blurRadiusDp}. */
    public boolean isPending(int blurRadiusDp) {
        return mPending.contains(blurRadiusDp);
    }

    /**
     * Decode (if still to do), blur and bake one frame at {@code vibrancy} with
     * {@code frameTint}. Runs on the worker when there is one.
     */
    @Nullable
    private Bitmap captureAndBlur(@NonNull SharedCapture capture, int blurRadiusDp, int vibrancy,
                                 int frameTint) {
        Trace.beginSection("Blur.miss");
        try {
            mBlursRun.incrementAndGet();
            // The capture is shared, and released on the main thread once no job reads it; it is
            // only read here, never recycled.
            Bitmap wallpaperBitmap = capture.resolve();
            if (wallpaperBitmap == null || wallpaperBitmap.isRecycled()) {
                return null;
            }
            // Vibrancy and the frame tint are the glass's, baked with the blur in one pass.
            return mSource.bakeFrame(wallpaperBitmap, blurRadiusDp, vibrancy, frameTint,
                mSource.publishesHardwareFrames());
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Main thread: files a finished frame under its radius and records the source it came from.
     * From here on the frame is handed out: views keep it, and draw it, past its eviction or a
     * clear, so the cache only ever drops a frame and never recycles one.
     */
    private void store(@NonNull SharedCapture capture, int blurRadiusDp,
                       @NonNull Bitmap blurredBitmap, @NonNull Rect frameRect,
                       int orientation, boolean managedSource, int systemWallpaperId,
                       long managedLastModified, long managedLength) {
        if (blurredBitmap == capture.bitmap()) capture.handedOut = true;
        mByRadius.put(blurRadiusDp, blurredBitmap);
        if (MotionLog.enabled) {
            MotionLog.log("glass-cache", "frame r=" + blurRadiusDp + " f=" + MotionLog.tag(blurredBitmap)
                + " " + blurredBitmap.getWidth() + "x" + blurredBitmap.getHeight());
        }
        evictForBudget(blurRadiusDp, false);
        // A level stored while nobody is choosing is a settled change: what it replaced may go.
        if (!choosing() && mOnSettled != null) mOnSettled.run();
        recordSource(frameRect, orientation, managedSource, systemWallpaperId,
            managedLastModified, managedLength);
        if (mPendingCrossfadeRadii.remove(blurRadiusDp)) {
            mCrossfadedRadii.add(blurRadiusDp);
        } else {
            mCrossfadedRadii.remove(blurRadiusDp);
        }
    }

    /**
     * Drops frames until the count cap and the byte budget hold. Eldest first, but a radius asked
     * for within the window is spared the byte budget, and the frame just stored ({@code kept},
     * composed or the photo's) is spared always. Only the count cap, on the photo's frames, may
     * take one in use. Composed frames nobody asks for go before any of the photo's: they are the
     * cheapest to lose, the photo's frame standing in for them.
     */
    private void evictForBudget(int keptRadiusDp, boolean keptComposed) {
        long now = mClockMs.getAsLong();
        while (true) {
            boolean overCount = mByRadius.size() > MAX_CACHED_WALLPAPER_BLUR_RADII;
            boolean overBytes = mByRadius.size() + composedCount() > 1
                && residentBytes() > mMaxBytes;
            if (!overCount && !overBytes) break;
            if (overBytes) {
                // A kept rest not on screen goes before anything a surface draws.
                if (dropOneRestNotServed()) continue;
                Integer composedVictim = null;
                for (Integer radius : mComposed.keySet()) {
                    if (keptComposed && radius == keptRadiusDp) continue;
                    if (isInUse(radius, now)) continue;
                    composedVictim = radius;
                    break;
                }
                if (composedVictim != null) {
                    // Dropped, never recycled, as the photo's frames are.
                    mComposed.remove(composedVictim);
                    mComposedKeys.remove(composedVictim);
                    mStaleComposed.remove(composedVictim);
                    continue;
                }
            }
            Integer victim = null;
            for (Map.Entry<Integer, Bitmap> entry : mByRadius.entrySet()) {
                int radius = entry.getKey();
                if (!keptComposed && radius == keptRadiusDp) continue;
                if (!overCount && isInUse(radius, now)) continue;
                victim = radius;
                break;
            }
            if (victim == null) {
                if (!mOverBudgetLogged) {
                    mOverBudgetLogged = true;
                    Logger.logWarn(LOG_TAG, "Radii in use hold " + residentBytes()
                        + " bytes, over the " + mMaxBytes + " byte wallpaper blur budget; keeping them");
                }
                break;
            }
            // Dropped, never recycled: a surface may still be drawing it (an X11 pane's corner
            // mask keeps the wall-behind frame across passes), and the collector reclaims it.
            mByRadius.remove(victim);
        }
    }

    private boolean isInUse(int blurRadiusDp, long nowMs) {
        Long asked = mLastAskedMs.get(blurRadiusDp);
        return asked != null && nowMs - asked <= IN_USE_WINDOW_MS;
    }

    /**
     * True while the frame now resident for {@code blurRadiusDp} arrived to replace one a wallpaper
     * change displaced, rather than a rotation, a radius change, or the first fill of a radius. A
     * surface reads this once, at the moment it notices the bitmap it is drawing changed identity,
     * to decide whether that swap crossfades or lands outright; it stays true until the radius is
     * next refilled for some other reason, but a surface that swaps only once per fresh bitmap never
     * asks twice.
     */
    public boolean isCrossfadedRadius(int blurRadiusDp) {
        return mCrossfadedRadii.contains(blurRadiusDp);
    }

    private void recordSource(@NonNull Rect frameRect, int orientation, boolean managedSource,
                              int systemWallpaperId, long managedLastModified, long managedLength) {
        mFrameRect.set(frameRect);
        mOrientation = orientation;
        mManagedSource = managedSource;
        mSystemId = systemWallpaperId;
        mManagedLastModified = managedLastModified;
        mManagedLength = managedLength;
    }

    /** True while the resident frames still describe the wallpaper, orientation and frame rect. */
    private boolean sourceStillMatches(@NonNull Rect frameRect, boolean managedSource,
                                       int systemWallpaperId, long managedLastModified,
                                       long managedLength) {
        return mManagedSource == managedSource
            && mSystemId == systemWallpaperId
            && mManagedLastModified == managedLastModified
            && mManagedLength == managedLength
            && mOrientation == mSource.orientation()
            && mFrameRect.equals(frameRect);
    }

    /**
     * Drops the frames only if the source they were captured from has moved: a rotation, a
     * resized frame, another wallpaper. For the configuration-change path, which used to clear
     * unconditionally — a hardware keyboard, a navigation or screen-layout change arrives through
     * the same callback as a rotation and none of them makes a portrait frame wrong, yet each cost
     * a decode and a blur per radius on the next frame.
     */
    public void dropIfSourceMoved() {
        if (mByRadius.isEmpty()) return;
        boolean managedSource = mSource.useManagedWallpaperSource();
        if (!sourceStillMatches(mSource.wallpaperFrameRect(), managedSource,
                mSource.systemWallpaperId(),
                managedSource ? mSource.managedWallpaperLastModified() : -1L,
                managedSource ? mSource.managedWallpaperLength() : -1L)) {
            clear();
        }
    }

    /**
     * Empties the cache, dropping every frame (surfaces may still draw them). Traced as {@code Blur.clear} so
     * a system trace shows which event emptied it before a run of {@code Blur.miss}. The swap that
     * follows lands outright — a rotation, a radius change, a zoom, a managed file landing, a trim —
     * none of those is a picture the viewer should watch fade in.
     */
    public void clear() {
        doClear(false, false);
    }

    /**
     * The wallpaper itself changed. Emptied the same way {@link #clear()} does, except the radii
     * this displaces are marked so whichever surface refills one first crossfades into it instead
     * of swapping outright — see {@link #isCrossfadedRadius}.
     */
    public void clearForWallpaperChange() {
        doClear(true, false);
    }

    /**
     * @param keepCapture a re-bake: the same picture at a new Vibrancy or frame tint, so the
     *                    unblurred capture still holds and is blurred again
     */
    private void doClear(boolean crossfade, boolean keepCapture) {
        Trace.beginSection(keepCapture ? "Blur.rebake" : "Blur.clear");
        try {
            doClearTraced(crossfade, keepCapture);
        } finally {
            Trace.endSection();
        }
    }

    private void doClearTraced(boolean crossfade, boolean keepCapture) {
        mGeneration++;
        mOverBudgetLogged = false;
        mPending.clear();
        mHeldStandIns.clear();
        // A radius still waiting from an earlier wallpaper-change clear keeps its mark through a
        // second wallpaper change: the surface is still drawing its last good frame, and the frame
        // that finally lands should fade in over it just the same. A plain clear drops every mark.
        if (!crossfade) mPendingCrossfadeRadii.clear();
        mCrossfadedRadii.clear();
        if (crossfade) mPendingCrossfadeRadii.addAll(mByRadius.keySet());
        // Every resident frame was handed out, and the surfaces keep drawing it until the next
        // pass hands them its replacement: dropped, never recycled (the collector reclaims them).
        mByRadius.clear();
        // The composed frames were cut from the same source; the rest they were wanted for still
        // stands, so the next pass re-cuts them once the photo's frames are back.
        mComposed.clear();
        mComposedKeys.clear();
        mStaleComposed.clear();
        dropGlides();
        supersedeRecuts();
        if (!keepCapture) dropCapture();
        mFrameRect.setEmpty();
        mOrientation = Configuration.ORIENTATION_UNDEFINED;
        mManagedSource = false;
        mSystemId = -1;
        mManagedLastModified = -1L;
        mManagedLength = -1L;
        mSource.onCacheCleared();
        if (mOnCleared != null) mOnCleared.run();
    }
}
