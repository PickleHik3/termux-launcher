package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewConfiguration;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredMaker;
import com.termux.ai.LayeredRecut;
import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTapping;
import com.termux.ai.LayeredTaps;
import com.termux.ai.TaiLayeredPhoto;
import com.termux.R;
import com.termux.app.chrome.WallpaperBackdropView;
import com.termux.app.journal.EditJournal;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.wall.WallpaperClockPolicy;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Depth effects and the wallpaper clock in edit mode: the Wallpaper card's switch row
 * ({@link DepthEffectsRow}, handed over through {@link EditWallpaper#setDepthRow}), the make it
 * starts (download gate, six steps, failure and Try again, all in the row), and two things:
 * {@link ThingIds#DEPTH} (its card; while it is selected the subject is outlined on the live
 * screen and a tap on the picture puts something in front or takes it out) and
 * {@link ThingIds#CLOCK} (the clock drawn on the wallpaper: a ring, height by drag, its card).
 *
 * <p>Nothing is written while edit mode is open: each change is a {@link DepthDraft} step in the
 * wallpaper's Undo domain and previews on the live screen (the made layers, the clock, tilt, the
 * subject's outline). On Done the wallpaper takes the draft as a {@link LayersWrite}
 * ({@link #doneWrite}) and runs it in its own commit job, right after the photo is set or kept;
 * the outcome then reaches {@link #committed} only to end the preview. Back and Revert put the
 * live screen back.</p>
 *
 * <p>A draft is for one photo ({@link DepthDraft.Values#photo}). The wallpaper tells which photo
 * the live screen shows ({@link #shown}): a draft for another photo shows nothing, and its write
 * runs only when Done set the draft's photo, or kept the committed picture it was made for.</p>
 */
public final class DepthEffects implements ThingProvider, EditWallpaper.PhotoWatcher,
    EditWallpaper.DoneParticipant {

    private static final String LOG_TAG = "DepthEffects";

    /** The Intent extra a make's notice carries to reopen its Depth card in edit mode. */
    public static final String EXTRA_MAKE = "com.termux.app.extra.DEPTH_MAKE";

    /** What Depth effects needs from the launcher. */
    public interface Host {
        @Nullable WallpaperBackdropView backdrop();

        /** The active Layered photo's pictures and clock; null while there is none. */
        @Nullable LayeredPhotoWallpaper layered();

        @Nullable SharedPreferences prefs();

        /** Selects {@code thingId} in edit mode. */
        void select(@NonNull String thingId);

        /** A Layered photo became the wallpaper (or stopped being one) on Done. */
        void landed();

        /** The wallpaper's own view is dressed again: the preview {@link LayeredPhotoWallpaper#setPreview} names shows. */
        void syncLayered();

        /**
         * The bottom, in screen pixels, of the bars over the top of the screen (the system's
         * status bar and the launcher's own bar when it sits at the top): the clock is not
         * dragged above it. 0 when nothing covers the top.
         */
        default int topBarsBottomOnScreen() {
            return 0;
        }

        /**
         * How small edit mode draws the desktop now (its miniature), 1 at full size: a handle's
         * touch box keeps its size on the glass at any scale.
         */
        default float miniatureScale() {
            return 1f;
        }

        /** Edit mode's rows, which the Depth cards and the Wallpaper card's row are built from. */
        @NonNull CardRows rows();
    }

    /** What the maker says about one make. */
    interface MakerListener {
        void onMake(@NonNull String id, @NonNull LayeredMaking.Make make);
    }

    /** What a start answers. */
    static final class Started {
        final boolean accepted;
        @NonNull final String id;
        @NonNull final String code;

        Started(boolean accepted, @NonNull String id, @NonNull String code) {
            this.accepted = accepted;
            this.id = id;
            this.code = code;
        }
    }

    /** {@link LayeredMaker} as Depth effects uses it; a fake in tests. */
    interface Maker {
        /** Starts a make (a retry of {@code retryId} when given). Does file work: not on the main thread. */
        @NonNull @WorkerThread Started start(@Nullable File photo, @Nullable String retryId);

        /**
         * {@link LayeredStore#madeFromIn}: the Layered photo already made of {@code photo}
         * ({@code prefer} where it is one of several), or null.
         */
        @Nullable @WorkerThread String saved(@NonNull File photo, @NonNull String prefer);

        /**
         * {@link LayeredPhotoWallpaper#prune}: before a new make, the made Layered photos that
         * cannot come back are removed, never one of {@code held} (those this visit works with).
         */
        @WorkerThread void makeRoom(@NonNull java.util.Set<String> held);

        boolean cancel();

        boolean isMaking(@NonNull String id);

        /** A make is running, whichever one. */
        boolean isMakingAnything();

        /** The make {@code id} as it is now, or null when it is not the one the maker holds. */
        @Nullable LayeredMaking.Make current(@NonNull String id);

        /** Hears every make (main thread) until {@code null}; a newly attached one is told the current state at once. */
        void listen(@Nullable MakerListener listener);
    }

    /** The planes the front is drawn from; the real files in the app, fakes in tests. Worker thread. */
    interface Planes {
        /** The subject found (where the make found one) and every tap's object. */
        @Nullable @WorkerThread LayeredPhotoActivity.Loaded taps(@NonNull File dir,
                                                                 @NonNull LayeredStore.Choices choices);

        /** The depth map; null when the folder has none. */
        @Nullable @WorkerThread LayeredPhotoActivity.Gray depth(@NonNull File dir);
    }

    /** Done's writes to a made Layered photo and the wallpaper; the real ones in the app, fakes in tests. Worker thread. */
    interface Writes {
        /**
         * {@link LayeredTapping#commit(Context, String, float, List)}: the front made again over its
         * base with {@code taps}, the background filled behind it. {@code level} is the depth cut's
         * (0..1), NaN for the subject found, or {@link LayeredTapping#KEEP_BASE}.
         */
        @WorkerThread boolean front(@NonNull Context app, @NonNull String id, float level,
                                    @NonNull List<LayeredTaps.Tap> taps);

        /** {@link LayeredPhotoWallpaper#applyNow}: null when it is the wallpaper now, else why not. */
        @WorkerThread @Nullable String apply(@NonNull Context app, @NonNull String id);

        /** {@link LayeredPhotoWallpaper#clearNow}. */
        @WorkerThread void clear(@NonNull Context app);
    }

    /**
     * Which photo a make was made from: the tried copy (each has a name of its own), or (null) the
     * committed picture by its kept original's identity then ({@link PhotoOriginals#identity},
     * which survives a restart). A make is taken only for the photo it was made from.
     */
    static final class Source {
        @Nullable final File tried;
        @NonNull final String identity;

        Source(@Nullable File tried, @NonNull String identity) {
            this.tried = tried;
            this.identity = identity;
        }
    }

    /** The tap model and the depth cuts run here, one at a time, never on the main thread. */
    private static final ExecutorService TAPS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "depth-taps");
        t.setDaemon(true);
        return t;
    });

    /** A make's id the notice should send back to edit mode; set by the intent, taken by the next visit. */
    @Nullable private static volatile String sResume;

    /** Edit mode opens next on the finished make {@code id}: its Depth card, without making again. */
    public static void offerResume(@Nullable String id) {
        sResume = id == null || id.isEmpty() ? null : id;
    }

    /**
     * What a visit carries over a rebuild of the window: the draft's steps as data, and its made
     * photo. Plain data only: nothing here reaches a Context or View ({@code owner} is an id).
     */
    private static final class Parked {
        final long owner;
        @NonNull final DepthDraft.Carried draft;
        @Nullable final String madeId;

        Parked(long owner, @NonNull DepthDraft.Carried draft, @Nullable String madeId) {
            this.owner = owner;
            this.draft = draft;
            this.madeId = madeId;
        }
    }

    /** The visit parked over a rebuild; taken by the rebuilt window's first attach (main thread). */
    @Nullable private static Parked sParked;

    private static final java.util.concurrent.atomic.AtomicLong INSTANCES = new java.util.concurrent.atomic.AtomicLong();
    /** Which Depth effects this is, for the park to name its parker without holding it. */
    private final long mInstance = INSTANCES.incrementAndGet();

    @NonNull private final Context mApp;
    @NonNull private final Host mHost;
    @NonNull private final EditWallpaper mWallpaper;
    @NonNull private final Maker mMaker;
    @NonNull private final Planes mPlanes;
    @NonNull private final Executor mTaps;
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final DepthDraft mDraft;
    @NonNull private final DepthDraft.Steps mSteps;
    @NonNull private final DepthEffectsRow mRow;
    @NonNull private final DepthCards.Depth mDepthCard;
    @NonNull private final DepthCards.Clock mClockCard;
    @NonNull private final MakerListener mMakerListener = this::onMake;
    private final int mTouchSlop;

    @Nullable private EditJournal mJournal;
    @Nullable private Runnable mChanged;
    /** The next attach takes this object's own park back ({@link #keepParkForReopen}). */
    private boolean mTakeOwnPark;
    /** Bumped on every attach, so a worker's answer for an older visit is dropped. */
    private int mVisit;
    /** Bumped when the switch is turned off or a make is asked again: an answer for an older ask is dropped. */
    private int mRequest;

    /** The tried photo the live screen shows, or null for the committed picture. */
    @Nullable private File mShown;
    private int mPhotoSeq;
    /** The Layered photo on the phone when edit mode opened; empty for none. */
    @NonNull private String mActiveId = "";
    /** The chosen copies (by path) that took their saved layers back in this visit: each does once. */
    @NonNull private final java.util.Set<String> mTakenBack = new java.util.HashSet<>();
    /**
     * Each Layered photo of this visit as its folder holds it (its kind of front, its level and
     * taps): the draft can move between them (a make, its Undo), and each keeps its own.
     */
    @NonNull private final java.util.Map<String, LayeredStore.Choices> mFolders = new java.util.HashMap<>();
    /** There is a photo to make Depth effects from. */
    private boolean mHasPhoto;

    // The make started in this visit.
    @Nullable private String mMakeId;
    /** The tried photo the switch asked a make for (null: the committed picture); the make reads this one. */
    @Nullable private File mMakeFor;
    /** What the running make was made from, as the worker read it when it started. */
    @Nullable private Source mMakeSource;
    @Nullable private LayeredMaking.Make mMake;
    @Nullable private String mStartFailure;
    /** Bytes the first download fetches; negative while not known. */
    private long mMissing = -1L;
    private boolean mAgreed;
    /** The switch asked for a make: the row follows it until it ends. */
    private boolean mMaking;
    /** The Layered photo made in this visit; the draft's id once adopted. */
    @Nullable private String mMadeId;
    @Nullable private File mSourceCopy;

    // Selection and gestures.
    private boolean mDepthSelected;
    private boolean mClockSelected;
    @Nullable private Thing mMoving;
    private float mDownX, mDownY;
    private boolean mTravelled;
    /**
     * Choosing by tapping the picture (Fine tune's finger is lit): presses on the picture are taps
     * that put a thing in front or take it out. Never outside it: a tap meant to leave edit mode
     * never runs the model.
     */
    private boolean mPicking;
    /** A press on the picture is down while choosing by tapping. */
    private boolean mChooseDown;
    /** What a hand on the clock is doing: nothing, moving it, pulling its corner, or pinching it. */
    private int mClockHand = HAND_NONE;
    static final int HAND_NONE = 0;
    static final int HAND_MOVE = 1;
    static final int HAND_CORNER = 2;
    static final int HAND_SCALE = 3;
    /** Where the clock's box and its home view stood on screen as the hand began, and the clock then. */
    @NonNull private final android.graphics.RectF mHandBox = new android.graphics.RectF();
    @NonNull private final android.graphics.RectF mHandHome = new android.graphics.RectF();
    @Nullable private LayeredStore.Clock mHandClock;
    /** The highest the clock's top may go on screen while a hand moves it: under the bars. */
    private float mHandFloor;
    @NonNull private final float[] mHandOut = new float[WallpaperClockPolicy.PLACE_SIZE_OUT];
    @NonNull private final float[] mBoxes = new float[WallpaperClockPolicy.OUT_SIZE];
    @NonNull private final android.graphics.RectF mRingOnScreen = new android.graphics.RectF();
    @NonNull private final float[] mVertex = new float[2];
    /** The subject photo's taps could not be read (its objects were never found): tapping is off. */
    private boolean mTapsUnavailable;
    /** What the row and the card last showed. */
    @Nullable private DepthRow mRowShown;
    /** The highest step number and share this make has shown: neither goes back within a make. */
    private int mStepHigh;
    private float mShareHigh;
    @NonNull private final Rect mBox = new Rect();
    @NonNull private final float[] mPoint = new float[2];
    @NonNull private final float[] mPhotoPoint = new float[2];

    // The live screen.
    /** The id {@link LayeredPhotoWallpaper#setPreview} holds for this visit; null while not previewing. */
    @Nullable private String mPreviewId;

    // The front: the tap tool's state, or the depth map to cut, for one Layered photo.
    /** The Layered photo the front below was loaded for; empty while none. */
    @NonNull private String mFrontId = "";
    /** Bumped whenever the front is let go: a load or cut asked for before is dropped. */
    private int mFrontGen;
    @Nullable private LayeredTapSession mTapSession;
    private boolean mTapsLoading;
    /** The tap tool's planes were read for this photo and it has the slider alone: they are not asked for again. */
    private boolean mTapsRead;
    /** A plain reason for the last tap that found nothing, or 0. */
    private int mTapFailure;
    private boolean mTapRunning;
    @Nullable private LayeredPhotoActivity.Gray mDepthMap;
    private boolean mDepthLoading;
    private float mDefaultLevel = Float.NaN;
    private int mFrontSeq;
    /** The front now shown as an outline: its pixels' edge, drawn over the photo. */
    @Nullable private Edge mOutline;
    /** {@link #mOutline} as the picture the view draws; made when it is first drawn. */
    @Nullable private Bitmap mOutlineBitmap;
    /** The picture of this edge could not be made; it is not tried again. */
    private boolean mOutlineFailed;

    /** The edge of a front (255 on the line) at the front's own resolution. */
    static final class Edge {
        @NonNull final byte[] pixels;
        final int width;
        final int height;

        Edge(@NonNull byte[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * The most pixels the outline keeps (its edge, and the same again as its picture): a front
     * larger than this is outlined at a smaller size, which the view scales up.
     */
    @VisibleForTesting
    static final int OUTLINE_PIXEL_BUDGET = 1024 * 1024;

    /**
     * Done took this visit's write: the preview it leaves up is ended by the commit job
     * ({@link LayersWrite#finished}), not by this object, so Home never flashes the old picture and
     * nothing here can keep it up.
     */
    private boolean mDoneTaken;
    @NonNull private final Writes mWrites;
    /** A front is held for the draft's live moment: cut while not previewing or not live, pushed then. */
    private boolean mFrontUnsent;
    @Nullable private LayeredPhotoPictures.Front mUnsentFront;

    private static final Writes REAL_WRITES = new Writes() {
        @Override public boolean front(@NonNull Context app, @NonNull String id, float level,
                                       @NonNull List<LayeredTaps.Tap> taps) {
            return LayeredTapping.commit(app, id, level, taps);
        }

        @Nullable @Override public String apply(@NonNull Context app, @NonNull String id) {
            return LayeredPhotoWallpaper.applyNow(app, id);
        }

        @Override public void clear(@NonNull Context app) {
            LayeredPhotoWallpaper.clearNow(app);
        }
    };

    public DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper) {
        this(context, host, wallpaper, realMaker(context.getApplicationContext()), realPlanes(), TAPS, REAL_WRITES);
    }

    @VisibleForTesting
    DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper,
                 @NonNull Maker maker, @NonNull Planes planes, @NonNull Executor taps) {
        this(context, host, wallpaper, maker, planes, taps, REAL_WRITES);
    }

    @VisibleForTesting
    DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper,
                 @NonNull Maker maker, @NonNull Planes planes, @NonNull Executor taps,
                 @NonNull Writes writes) {
        mWrites = writes;
        mApp = context.getApplicationContext();
        mHost = host;
        mWallpaper = wallpaper;
        mMaker = maker;
        mPlanes = planes;
        mTaps = taps;
        mDraft = new DepthDraft(this::onDraftChanged);
        mSteps = back -> mWallpaper.recordOther(back);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mRow = new DepthEffectsRow(context, host.rows());
        mRow.setActions(new DepthEffectsRow.Actions() {
            @Override public void onOpen() {
                if (mDraft.now() != null) mHost.select(ThingIds.DEPTH);
            }

            @Override public void onSwitch(boolean on) {
                switchTurned(on);
            }
        });
        mDepthCard = new DepthCards.Depth(this);
        mClockCard = new DepthCards.Clock(this);
        wallpaper.setDepthRow(mRow);
        wallpaper.setPhotoWatcher(this);
        wallpaper.addDoneParticipant(this);
        renderRow();
    }

    // ---- What the cards read and change -----------------------------------------------------

    /** Edit mode's rows, for the Depth cards. */
    @NonNull
    CardRows rows() {
        return mHost.rows();
    }

    @Nullable
    DepthDraft.Values values() {
        return mDraft.now();
    }

    /** Where Depth effects stands for the photo on screen, as the row and the card show it. */
    @NonNull
    DepthRow row() {
        DepthRow row = mRowShown;
        return row != null ? row : DepthRow.of(false, false, false, null, 0);
    }

    /** The make's share done, 0..1, never going back within one make: the card's bar. */
    float makeShare() {
        return mShareHigh;
    }

    /** The card's Make: the photo on screen gets its layers. */
    @MainThread
    void make() {
        switchTurned(true);
    }

    /** The card's "Download and make": the one-time download is agreed. */
    @MainThread
    void download() {
        mAgreed = true;
        startMake();
    }

    /** The card's Try again after a failure. */
    @MainThread
    void retryMake() {
        retry();
    }

    /** The card's Stop: the make is let go; what was made before stays as it was. */
    @MainThread
    void stop() {
        mRequest++;
        if (mMaking && mMakeId != null && mMaker.isMaking(mMakeId)) mMaker.cancel();
        mMaking = false;
        mMake = null;
        mMakeId = null;
        mStartFailure = null;
        renderRow();
    }

    /** The Clock card's ‹: up to the Depth card. */
    @MainThread
    void upFromClock() {
        mHost.select(ThingIds.DEPTH);
    }

    /** The card's ‹: up to the Wallpaper card. */
    @MainThread
    void up() {
        mHost.select(ThingIds.WALLPAPER);
    }

    /** "Clock ›": the Clock card, the clock turned on first when it is off. */
    @MainThread
    void openClock() {
        DepthDraft.Values now = turnOnIfMade();
        if (now == null || !live(now)) return;
        if (!now.clock.on) change(now.withClock(now.clock.withOn(true)));
        mHost.select(ThingIds.CLOCK);
    }

    /**
     * The card's doors on a made photo whose row switch is off: what they open needs the layers
     * shown, so they come on first, one step. The draft as it is then; null with none.
     */
    @MainThread
    @Nullable
    private DepthDraft.Values turnOnIfMade() {
        DepthDraft.Values now = mDraft.now();
        if (now != null && !now.on && !now.id.isEmpty() && sameFile(now.photo, mShown)) {
            change(now.withOn(true));
            renderRow();
            now = mDraft.now();
        }
        return now;
    }

    /** Whether a tap on the picture chooses what is in front now (Fine tune's finger is lit). */
    boolean picking() {
        return mPicking;
    }

    /** The subject found could not be read, so taps cannot be used: Fine tune says so. */
    boolean tapsUnavailable() {
        return mTapsUnavailable;
    }

    /**
     * Fine tune's finger: taps on the picture choose what is in front, or stop choosing; the taps
     * made stay. The photo's layers come on first when they are off.
     */
    @MainThread
    void togglePicking() {
        if (mPicking) {
            stopPicking();
            return;
        }
        if (!live(turnOnIfMade())) return;
        mPicking = true;
        loadFront();
        mDepthCard.refresh();
        notifyChanged();
    }

    /** Taps on the picture stop choosing (the finger, Back, or the card left); the taps made stay. */
    @MainThread
    void stopPicking() {
        if (!mPicking) return;
        mPicking = false;
        mDepthCard.refresh();
        notifyChanged();
    }

    /** Fine tune's Undo last tap: the taps before it, one step. */
    @MainThread
    void undoTap() {
        DepthDraft.Values now = mDraft.now();
        if (now == null || now.taps.isEmpty()) return;
        change(now.withTaps(new java.util.ArrayList<>(now.taps.subList(0, now.taps.size() - 1))));
    }

    @Override
    public boolean back() {
        if (!mPicking) return false;
        stopPicking();
        return true;
    }

    /** The selected clock's ring's corner radius, dp. */
    static final float CLOCK_RING_RADIUS_DP = 12f;

    /** The handle a press on the picture takes while choosing: wins over anything standing on it. */
    static final String CHOOSE_HANDLE = "choose";
    /** The selected clock's resize corner, its bracket. */
    static final String CORNER_HANDLE = "corner";

    @Nullable
    @Override
    public Handle handleAt(float x, float y, @NonNull Selection selection) {
        if (mClockSelected && cornerAt(x, y)) return new Handle(ThingIds.CLOCK, CORNER_HANDLE);
        // Only where a tap can choose: a photo with the slider alone leaves presses to what stands on it.
        if (!mPicking || !mDepthSelected || !(mTapSession != null || mTapsLoading) || !live(mDraft.now())) {
            return null;
        }
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null || !backdrop.frameAt(x, y, mPoint)) return null;
        // The clock stays the clock's: a press on it is not a tap on the subject.
        if (backdrop.clockBoxOnScreen(mBox) && mBox.contains(Math.round(x), Math.round(y))) return null;
        return new Handle(ThingIds.DEPTH, CHOOSE_HANDLE);
    }

    /** Whether ({@code x}, {@code y}) is on the selected clock's resize bracket, as it is drawn. */
    private boolean cornerAt(float x, float y) {
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null || !live(mDraft.now()) || !backdrop.clockBracketOnScreen(mRingOnScreen, mVertex)) {
            return false;
        }
        float scale = mHost.miniatureScale();
        float hit = com.termux.app.things.ResizeBracket.HIT_DP
            * backdrop.getResources().getDisplayMetrics().density / (scale > 0f ? scale : 1f);
        return com.termux.app.things.ResizeBracket.hits(mRingOnScreen, mVertex[0], mVertex[1],
            hit, backdrop.clockBracketRtl(), x, y);
    }

    @Override
    public boolean beginSize(@NonNull Handle handle, float x, float y) {
        if (CORNER_HANDLE.equals(handle.handle)) {
            if (!beginHand(HAND_CORNER)) return false;
            mDownX = x;
            mDownY = y;
            return true;
        }
        if (!CHOOSE_HANDLE.equals(handle.handle)) return false;
        mChooseDown = true;
        mDownX = x;
        mDownY = y;
        mTravelled = false;
        return true;
    }

    @Override
    public void size(float x, float y) {
        if (mClockHand == HAND_CORNER) {
            pullCorner(x - mDownX, y - mDownY);
            return;
        }
        if (Math.abs(x - mDownX) > mTouchSlop || Math.abs(y - mDownY) > mTouchSlop) mTravelled = true;
    }

    @Override
    public void endSize(boolean canceled) {
        if (mClockHand == HAND_CORNER) {
            endHand(canceled);
            return;
        }
        boolean down = mChooseDown;
        mChooseDown = false;
        // A still tap chooses; a slip or a swipe chooses nothing.
        if (down && !canceled && !mTravelled && mPicking) subjectTap(mDownX, mDownY);
    }

    @Override
    public boolean beginScale(@NonNull Thing thing) {
        if (!ThingIds.CLOCK.equals(thing.id)) return false;
        // A move under way hands over: what it did stays in the draft, and settles with the scale.
        boolean moving = mClockHand == HAND_MOVE;
        mMoving = null;
        if (moving) mClockHand = HAND_NONE;
        if (beginHand(HAND_SCALE)) return true;
        if (moving) mDraft.cancelDrag();
        return false;
    }

    @Override
    public void scale(float factor) {
        if (mClockHand != HAND_SCALE || Float.isNaN(factor) || factor <= 0f) return;
        LayeredStore.Clock start = mHandClock;
        if (start == null) return;
        float width = WallpaperClockPolicy.heldWidth(mHandBox.width() * factor, mHandHome.width());
        float group = WallpaperClockPolicy.groupHeight(width, start.date);
        placeHand(mHandBox.centerX() - width / 2f, mHandBox.centerY() - group / 2f, width, false, true);
    }

    @Override
    public void endScale(boolean canceled) {
        if (mClockHand == HAND_SCALE) endHand(canceled);
    }

    // ---- The clock under a hand ---------------------------------------------------------------

    /**
     * A hand on the clock begins ({@code hand}): its box and home view on screen are taken from
     * the draft, as the policy places it, so a hand that takes over from another starts where the
     * clock is drawn. False with no live draft or no clock placed.
     */
    private boolean beginHand(int hand) {
        DepthDraft.Values now = mDraft.now();
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (now == null || !live(now) || backdrop == null || !backdrop.clockHomeOnScreen(mHandHome)) return false;
        LayeredStore.Clock c = now.clock;
        WallpaperClockPolicy.boxesInto(mHandHome.left, mHandHome.top, mHandHome.right, mHandHome.bottom,
            c.size, c.across, c.height, c.date, mBoxes);
        mHandBox.set(mBoxes[WallpaperClockPolicy.CLOCK_LEFT], mBoxes[WallpaperClockPolicy.CLOCK_TOP],
            mBoxes[WallpaperClockPolicy.CLOCK_RIGHT], mBoxes[WallpaperClockPolicy.CLOCK_TOP]
                + WallpaperClockPolicy.groupHeight(mBoxes[WallpaperClockPolicy.CLOCK_RIGHT]
                    - mBoxes[WallpaperClockPolicy.CLOCK_LEFT], c.date));
        if (mHandBox.width() <= 0f) return false;
        // The clock stops under the bars at the top of the screen, where it can still be held.
        mHandFloor = mHost.topBarsBottomOnScreen();
        Logger.logDebug(LOG_TAG, "Clock hand " + hand + ": box " + mHandBox.toShortString() + ", home "
            + mHandHome.toShortString() + ", bars " + mHandFloor);
        mHandClock = c;
        mClockHand = hand;
        return true;
    }

    /** The corner pulled by ({@code dx}, {@code dy}): the clock grows or shrinks from its far top corner. */
    private void pullCorner(float dx, float dy) {
        LayeredStore.Clock start = mHandClock;
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (start == null || backdrop == null) return;
        boolean rtl = backdrop.clockBracketRtl();
        float width = WallpaperClockPolicy.heldWidth(
            WallpaperClockPolicy.pulledWidth(mHandBox.width(), mHandBox.height(), dx, dy, rtl), mHandHome.width());
        placeHand(rtl ? mHandBox.right - width : mHandBox.left, mHandBox.top, width, false, true);
    }

    /**
     * Previews the clock with its box's top left at ({@code left}, {@code top}) on screen and
     * {@code width} wide, held inside its home view and under the bars; the size kept as it began
     * unless {@code resized}, and the middle snapped when {@code snap}.
     */
    private void placeHand(float left, float top, float width, boolean snap, boolean resized) {
        LayeredStore.Clock start = mHandClock;
        DepthDraft.Values now = mDraft.now();
        if (start == null || now == null) return;
        WallpaperClockPolicy.placeBoxInto(mHandHome.left, mHandHome.top, mHandHome.right, mHandHome.bottom,
            left, top, width, start.date, mHandFloor, snap, mHandOut);
        float size = resized ? mHandOut[WallpaperClockPolicy.PLACE_SIZE] : start.size;
        mDraft.preview(now.withClock(now.clock.withBox(size, mHandOut[WallpaperClockPolicy.PLACE_ACROSS],
            mHandOut[WallpaperClockPolicy.PLACE_HEIGHT])));
    }

    /** The hand let go: one step for what it did, or put back when {@code canceled}. */
    private void endHand(boolean canceled) {
        mClockHand = HAND_NONE;
        mHandClock = null;
        if (canceled) mDraft.cancelDrag();
        else mDraft.settle(mSteps);
    }

    /** What a hand on the clock is doing now, for tests. */
    @VisibleForTesting
    int clockHand() {
        return mClockHand;
    }

    /**
     * The draft's front stands on a depth cut: the slider gave it a level, or its make found no
     * subject. Otherwise it stands on the subject found. False while the photo's folder is not read.
     */
    boolean depthCut() {
        DepthDraft.Values now = mDraft.now();
        LayeredStore.Choices folder = now == null ? null : mFolders.get(now.id);
        return folder != null && (!Float.isNaN(now.level) || !folder.foundSubject());
    }

    /** The draft's Layered photo keeps a subject its make found: the reset arrow goes back to it. */
    private boolean foundSubject() {
        DepthDraft.Values now = mDraft.now();
        LayeredStore.Choices folder = now == null ? null : mFolders.get(now.id);
        return folder != null && folder.foundSubject();
    }

    /** The level the slider shows: the draft's, or what the depth map gives when it has none; NaN until known. */
    float shownLevel() {
        DepthDraft.Values now = mDraft.now();
        if (now == null || Float.isNaN(now.level) || now.defaultLevel()) return mDefaultLevel;
        return now.level;
    }

    boolean tappable() {
        return mTapSession != null;
    }

    int tapFailure() {
        return mTapFailure;
    }

    boolean tapRunning() {
        return mTapRunning;
    }

    /** One change, one Undo step. */
    @MainThread
    void change(@NonNull DepthDraft.Values next) {
        mDraft.change(next, mSteps);
    }

    /** A slider moving: shows {@code next}; {@link #settle} makes the step. */
    @MainThread
    void preview(@NonNull DepthDraft.Values next) {
        mDraft.preview(next);
    }

    @MainThread
    void settle() {
        mDraft.settle(mSteps);
    }

    /** The reset arrow: back to what the make found, with no taps: its subject, or the depth map's own cut. */
    @MainThread
    void reset() {
        DepthDraft.Values now = mDraft.now();
        if (now == null) return;
        change(now.withTaps(Collections.<LayeredTaps.Tap>emptyList())
            .withLevel(foundSubject() ? Float.NaN : DepthDraft.Values.DEFAULT_LEVEL));
    }

    // ---- Which photo ---------------------------------------------------------------------------

    private static boolean sameFile(@Nullable File a, @Nullable File b) {
        return a == null ? b == null : b != null && a.getPath().equals(b.getPath());
    }

    /** The draft's Depth effects is on, made, and for the photo the live screen shows. */
    private boolean live(@Nullable DepthDraft.Values now) {
        return now != null && now.on && !now.id.isEmpty() && sameFile(now.photo, mShown);
    }

    /**
     * A photo chosen again comes back with the layers made of it before and the choices made over
     * them (front, clock, tilt), Depth effects on: nothing is made again. A photo never made, or
     * one whose layers the draft holds already, is left as it is. It happens once per chosen copy:
     * after that Undo and Redo own it, and the photo shown again by an Undo stays as Undo left it.
     */
    @MainThread
    private void takeSavedFor(@NonNull File tried) {
        DepthDraft.Values held = mDraft.now();
        if (held != null && !held.id.isEmpty() && sameFile(held.photo, tried)) return;
        if (mTakenBack.contains(tried.getPath())) return;
        final int visit = mVisit;
        final int seq = mPhotoSeq;
        final int request = mRequest;
        final String active = mActiveId;
        mWallpaper.queue(() -> {
            String saved = mMaker.saved(tried, active);
            LayeredStore.Choices choices = saved == null ? null : choicesOf(saved);
            if (saved == null || choices == null) return;
            mMain.post(() -> {
                // Another photo shows by now, or the switch was touched meanwhile: not this one's.
                if (visit != mVisit || seq != mPhotoSeq || request != mRequest || mMaking) return;
                DepthDraft.Values now = mDraft.now();
                if (now == null || (!now.id.isEmpty() && sameFile(now.photo, tried))) return;
                mTakenBack.add(tried.getPath());
                mFolders.put(saved, choices);
                change(DepthDraft.Values.of(true, saved, tried, choices));
                renderRow();
                notifyChanged();
            });
        });
    }

    @MainThread
    @Override
    public void shown(@Nullable File tried) {
        if (mDraft.now() == null) return;
        mShown = tried;
        mPhotoSeq++;
        if (tried != null) {
            mHasPhoto = true;
            takeSavedFor(tried);
        } else {
            final int visit = mVisit;
            final int seq = mPhotoSeq;
            mWallpaper.queue(() -> {
                boolean has = mWallpaper.depthPhoto() != null;
                mMain.post(() -> {
                    if (visit != mVisit || seq != mPhotoSeq) return;
                    mHasPhoto = has;
                    renderRow();
                });
            });
        }
        updateScreen();
        renderRow();
        mDepthCard.refresh();
        mClockCard.refresh();
        notifyChanged();
    }

    @MainThread
    @Override
    public void committed(@NonNull EditWallpaper.Outcome outcome) {
        // Only this object's own state: the preview's end belongs to the commit job.
        if (outcome.wroteAny()) mHost.landed();
        if (mDraft.now() != null) updateScreen();
    }

    /**
     * Done was pressed: the draft as a write the wallpaper runs in its commit job, or null when
     * there is nothing to write (no change, or a draft for another photo than the one shown).
     */
    @MainThread
    @Nullable
    @Override
    public EditWallpaper.DoneWrite doneWrite() {
        DepthDraft.Values now = mDraft.now();
        DepthDraft.Values saved = mDraft.saved();
        if (now == null || saved == null) return null;
        boolean bound = sameFile(now.photo, mShown);
        if (!bound || !(mDraft.changed() || (mMadeId != null && now.on))) return null;
        LayeredStore.Choices folder = mFolders.get(now.id);
        List<LayeredTaps.Tap> folderTaps = folder != null
            ? folder.taps : Collections.<LayeredTaps.Tap>emptyList();
        LayeredPhotoWallpaper layered = mHost.layered();
        int epoch = layered != null && layered.previewing()
            ? LayeredPhotoWallpaper.previewEpoch() : LayersWrite.NO_PREVIEW;
        mDoneTaken = true;
        // The front is written when its taps or what they stand on differ from the folder's.
        boolean cut = depthCut();
        boolean baseMoved = folder != null && (cut != (folder.front == LayeredStore.Front.DEPTH)
            || (cut && !Float.isNaN(now.level) && Float.compare(now.level, folder.level) != 0));
        return new LayersWrite(mApp, mWrites, mPlanes, now, saved.on, cut, baseMoved, folderTaps, epoch);
    }

    /**
     * Done's Depth effects write, made on the main thread from the draft and run in the
     * wallpaper's commit job: plain data only (the application context, the draft, the photo it is
     * for), never a view or the activity, so it lands whatever happens to the visit or activity.
     */
    static final class LayersWrite implements EditWallpaper.DoneWrite {
        @NonNull private final Context mApp;
        @NonNull private final Writes mWrites;
        @NonNull private final Planes mPlanes;
        @NonNull private final DepthDraft.Values mNow;
        private final boolean mWasOn;
        private final boolean mDepthCut;
        /** The draft's base is not the folder's: another level, or the other of cut and subject found. */
        private final boolean mBaseMoved;
        @NonNull private final List<LayeredTaps.Tap> mFolderTaps;
        /** The preview count when Done began; {@link #NO_PREVIEW} when none was up. */
        private final int mEpoch;
        static final int NO_PREVIEW = -1;

        LayersWrite(@NonNull Context app, @NonNull Writes writes, @NonNull Planes planes,
                    @NonNull DepthDraft.Values now, boolean wasOn, boolean depthCut, boolean baseMoved,
                    @NonNull List<LayeredTaps.Tap> folderTaps, int epoch) {
            mApp = app;
            mWrites = writes;
            mPlanes = planes;
            mNow = now;
            mWasOn = wasOn;
            mDepthCut = depthCut;
            mBaseMoved = baseMoved;
            mFolderTaps = folderTaps;
            mEpoch = epoch;
        }

        /** The job is over: the preview Done left up ends, unless a newer one was asked for since. */
        @MainThread
        @Override
        public void finished(@NonNull EditWallpaper.Outcome outcome) {
            if (mEpoch != NO_PREVIEW) LayeredPhotoWallpaper.endPreviewAfter(mEpoch);
        }

        /**
         * Whether the layers belong on Home after {@code outcome}: Done set the draft's own photo,
         * or kept the committed picture the draft is for. Not when a video or shader won, the set
         * failed, the preview was not ours, or another photo was set.
         */
        boolean isFor(@NonNull EditWallpaper.Outcome outcome) {
            switch (outcome.kind) {
                case SET:
                    return mNow.photo != null && sameFile(outcome.photo, mNow.photo);
                case KEPT:
                    return mNow.photo == null;
                default:
                    return false;
            }
        }

        @WorkerThread
        @Override
        public boolean runIf(@NonNull EditWallpaper.Outcome outcome) {
            if (!isFor(outcome)) return false;
            String id = mNow.on ? mNow.id : "";
            boolean ok = true;
            if (!id.isEmpty()) {
                ok = writeChoices(id);
                String error = ok ? mWrites.apply(mApp, id) : "write_failed";
                if (error != null) Logger.logError(LOG_TAG, "Setting Depth effects failed: " + error);
                ok = error == null;
            } else if (mWasOn) {
                mWrites.clear(mApp);
            }
            return ok || mWasOn;
        }

        @WorkerThread
        private boolean writeChoices(@NonNull String id) {
            File dir;
            try {
                dir = LayeredStore.dir(mApp, id);
            } catch (IllegalArgumentException e) {
                return false;
            }
            boolean ok = true;
            if (mBaseMoved || !mNow.taps.equals(mFolderTaps)) {
                // One write: the base and the taps over it make one front and one filled background.
                float level = !mDepthCut ? Float.NaN
                    : Float.isNaN(mNow.level) ? LayeredTapping.KEEP_BASE
                    : levelToWrite(mNow, mNow.defaultLevel() ? mPlanes.depth(dir) : null);
                // No depth map to take the default from: the base stays as it is.
                if (mDepthCut && Float.isNaN(level)) level = LayeredTapping.KEEP_BASE;
                ok = mWrites.front(mApp, id, level, mNow.taps);
            }
            if (ok) ok = LayeredStore.writeClock(dir, mNow.clock);
            if (ok) ok = LayeredStore.writeTilt(dir, mNow.tilt);
            if (ok) ok = LayeredStore.writeParallax(dir, mNow.strength);
            if (ok) ok = LayeredStore.writeLock(dir, mNow.lock);
            return ok;
        }
    }

    // ---- ThingProvider ------------------------------------------------------------------------

    @Nullable
    @Override
    public Thing hitTest(float x, float y) {
        if (!live(mDraft.now())) return null;
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null) return null;
        if (backdrop.clockBoxOnScreen(mBox) && mBox.contains(Math.round(x), Math.round(y))) return clockThing();
        // The picture is Depth effects' only while choosing, through handleAt: elsewhere a tap there
        // is the screen's, so a tap meant to leave never runs the model.
        return null;
    }

    @Override
    public void things(@NonNull List<Thing> out) {
        DepthDraft.Values now = mDraft.now();
        if (now == null) return;
        // The Depth card opens before anything is made: to make it, to watch it, to try again.
        if (live(now) || mHasPhoto || mMaking) out.add(depthThing());
        if (!live(now)) return;
        // Listed whenever the draft draws a clock, not only while its box is known: a face, size or
        // colour change rebuilds the drawing, and edit mode reads a thing gone from the list as
        // removed and drops its card. The box itself is asked for when needed, and may be null.
        if (now.clock.on) out.add(clockThing());
    }

    @NonNull
    private Thing depthThing() {
        return new Thing(ThingIds.DEPTH, ThingIds.DEPTH, ThingIds.WALLPAPER,
            mApp.getString(R.string.depth_effects), () -> {
                WallpaperBackdropView backdrop = mHost.backdrop();
                if (!mDepthSelected || backdrop == null || !backdrop.isShown()) return null;
                int[] at = new int[2];
                backdrop.getLocationOnScreen(at);
                return new Thing.Box(at[0], at[1], at[0] + backdrop.getWidth(), at[1] + backdrop.getHeight());
            });
    }

    @NonNull
    private Thing clockThing() {
        // Under Depth effects: the bar's path reads Wallpaper › Depth effects › Clock, as Back goes.
        return new Thing(ThingIds.CLOCK, ThingIds.CLOCK, ThingIds.DEPTH,
            mApp.getString(R.string.wallpaper_clock), () -> {
                WallpaperBackdropView backdrop = mHost.backdrop();
                Rect box = new Rect();
                if (backdrop == null || !backdrop.clockBoxOnScreen(box)) return null;
                return new Thing.Box(box.left, box.top, box.right, box.bottom);
            });
    }

    @Override
    public void selectionChanged(@NonNull Selection selection) {
        boolean depth = selection.contains(ThingIds.DEPTH);
        boolean clock = selection.contains(ThingIds.CLOCK);
        if (clock != mClockSelected) {
            mClockSelected = clock;
            WallpaperBackdropView backdrop = mHost.backdrop();
            if (backdrop != null) {
                // Ringed with its resize bracket at the corner, as the Dock's selected item is.
                float radius = backdrop.getResources().getDisplayMetrics().density * CLOCK_RING_RADIUS_DP;
                backdrop.setClockRing(clock ? EditSurfaceLook.ring(backdrop.getContext(), true, radius) : null,
                    radius, clock ? EditSurfaceLook.accent(backdrop.getContext()) : 0);
            }
        }
        if (depth != mDepthSelected) {
            mDepthSelected = depth;
            if (!depth) mPicking = false;
            // Deselected: the outline's pixels go; selected again: it is drawn again.
            applyOutline();
            if (depth) loadFront();
        } else if (depth && mOutline == null) {
            loadFront();
        }
    }

    @Override
    public boolean beginMove(@NonNull Thing thing, float x, float y) {
        DepthDraft.Values now = mDraft.now();
        if (now == null) return false;
        mMoving = thing;
        mDownX = x;
        mDownY = y;
        mTravelled = false;
        if (ThingIds.CLOCK.equals(thing.id)) {
            // Moved anywhere on its home view, held under the bars at the top.
            if (!beginHand(HAND_MOVE)) {
                mMoving = null;
                return false;
            }
            return true;
        }
        return ThingIds.DEPTH.equals(thing.id);
    }

    @Override
    public void move(float x, float y) {
        Thing thing = mMoving;
        if (thing == null) return;
        if (Math.abs(x - mDownX) > mTouchSlop || Math.abs(y - mDownY) > mTouchSlop) mTravelled = true;
        if (!ThingIds.CLOCK.equals(thing.id) || mClockHand != HAND_MOVE) return;
        placeHand(mHandBox.left + x - mDownX, mHandBox.top + y - mDownY, mHandBox.width(), true, false);
    }

    @Override
    public void endMove(boolean canceled) {
        Thing thing = mMoving;
        mMoving = null;
        if (thing == null) return;
        if (ThingIds.CLOCK.equals(thing.id) && mClockHand == HAND_MOVE) endHand(canceled);
    }

    @Nullable
    @Override
    public String backTo(@NonNull Thing thing) {
        if (ThingIds.DEPTH.equals(thing.id)) return ThingIds.WALLPAPER;
        if (ThingIds.CLOCK.equals(thing.id)) return ThingIds.DEPTH;
        return null;
    }

    @Nullable
    @Override
    public ThingCard card(@NonNull Thing thing) {
        if (ThingIds.DEPTH.equals(thing.id)) return mDepthCard;
        if (ThingIds.CLOCK.equals(thing.id)) return mClockCard;
        return null;
    }

    @Override
    public void listen(@Nullable Runnable changed) {
        mChanged = changed;
    }

    /**
     * Edit mode is carried over a rebuild of the window: the draft's steps wait as plain data
     * (looks, never this window's objects) for the rebuilt window's Depth effects to take back.
     */
    @MainThread
    @Override
    public void park() {
        DepthDraft.Carried carried = mDraft.carry();
        sParked = carried == null ? null : new Parked(mInstance, carried, mMadeId);
    }

    /**
     * Edit mode is rebuilt in this same window (a theme change or a turn of the phone): the visit
     * just parked is this object's own, and the next attach takes it back instead of letting it go
     * as a visit that resumed. Cleared by that attach, or by {@link #unpark}.
     */
    @MainThread
    public void keepParkForReopen() {
        mTakeOwnPark = true;
    }

    /**
     * The window that parked this visit came back without being rebuilt (it resumed, or edit mode
     * left for good): the park is let go, so a later window never takes a dead visit back.
     */
    @MainThread
    public void unpark() {
        mTakeOwnPark = false;
        Parked parked = sParked;
        if (parked != null && parked.owner == mInstance) sParked = null;
    }

    /**
     * The rebuilt window did not reopen edit mode, so no visit will take the park back: it is let
     * go, so a later visit on the same photo never takes a dead visit back.
     */
    @MainThread
    public static void dropParked() {
        sParked = null;
    }

    @MainThread
    @Override
    public void attach(@Nullable EditJournal journal) {
        mJournal = journal;
        mVisit++;
        // A visit another window parked continues here; one this window parked itself (it resumed
        // instead of being rebuilt) is let go.
        Parked taken = null;
        if (journal != null) {
            if (sParked != null && (sParked.owner != mInstance || mTakeOwnPark)) taken = sParked;
            sParked = null;
            mTakeOwnPark = false;
        }
        final Parked parked = taken;
        if (journal == null) {
            mMaker.listen(null);
            LayeredPhotoNotice.showing(mApp, null);
            endVisit();
            return;
        }
        // A preview a Done left up is the job's to end, not this visit's.
        if (mDoneTaken) {
            mDoneTaken = false;
            mPreviewId = null;
        }
        mShown = null;
        mPhotoSeq++;
        mActiveId = LayeredPhotoWallpaper.activeId(mHost.prefs());
        mDraft.open(DepthDraft.Values.off());
        mMaker.listen(mMakerListener);
        final int visit = mVisit;
        final SharedPreferences prefs = mHost.prefs();
        final String resume = sResume;
        sResume = null;
        LayeredPhotoWallpaper layered = mHost.layered();
        final LayeredPhotoPictures.Placement placement = layered == null ? null : layered.syncedPlacement();
        mWallpaper.queue(() -> {
            boolean hasPhoto = mWallpaper.depthPhoto() != null;
            // Read behind any Done still on the worker: the Layered photo it set is the one open.
            String active = LayeredPhotoWallpaper.activeId(prefs);
            LayeredStore.Choices choices = active.isEmpty() ? null : choicesOf(active);
            // Only a make of the committed picture as it is now comes back: one of a photo that
            // was tried and let go, or of a picture Home has since replaced, is not this photo's.
            // The folder keeps its photo, so "made of the committed picture" is read from the
            // folder (it survives a restart), not remembered.
            File kept = resume == null ? null : mWallpaper.keptOriginal();
            boolean ours = kept != null && resume.equals(mMaker.saved(kept, resume));
            LayeredStore.Choices left = resume == null || !ours ? null : choicesOf(resume);
            // A make the person left comes back with its clock placed as one taken up at once is.
            final LayeredStore.Choices resumed = left != null && left.made && placement != null
                ? placeNewClock(resume, left, placement) : left;
            // A parked visit is this one's only when it opened on the same Layered photo.
            final DepthDraft.Carried carried = parked != null && !active.isEmpty()
                && parked.draft.saved().id.equals(active)
                ? parked.draft : null;
            java.util.Map<String, LayeredStore.Choices> carriedFolders = new java.util.HashMap<>();
            if (carried != null) {
                for (String id : carried.ids()) {
                    LayeredStore.Choices read = id.equals(active) ? choices : choicesOf(id);
                    if (read != null) carriedFolders.put(id, read);
                }
            }
            mMain.post(() -> {
                if (visit != mVisit) return;
                mHasPhoto = hasPhoto;
                mActiveId = active;
                if (choices != null && choices.made) {
                    mFolders.put(active, choices);
                    mDraft.open(DepthDraft.Values.of(true, active, null, choices));
                } else {
                    mActiveId = "";
                }
                boolean resumedNow = resumed != null && resumed.made;
                if (resumedNow) {
                    // A make the user left finished: its Depth card, set on Done, nothing made again.
                    mFolders.put(resume, resumed);
                    mHasPhoto = true;
                    mMadeId = resume;
                    DepthDraft.Values now = mDraft.now();
                    if (now != null) change(DepthDraft.Values.of(true, resume, null, resumed));
                    mHost.select(ThingIds.DEPTH);
                }
                if (carried != null && !resumedNow && mDraft.now() != null) {
                    // The rebuilt window continues the visit: its looks, and each step bound to this window's draft.
                    mFolders.putAll(carriedFolders);
                    mMadeId = parked.madeId;
                    mDraft.takeBack(carried, mSteps);
                }
                renderRow();
                notifyChanged();
            });
        });
        renderRow();
    }

    /**
     * Edit mode closes. Done's write was taken by the wallpaper already ({@link #doneWrite}) and
     * runs in its commit job, which also ends the preview once it is over. Any other way out puts
     * the live screen back as it was.
     */
    @MainThread
    @Override
    public void leaving(boolean done) {
        if (!mDoneTaken) endPreview(true);
    }

    /** The visit is over: a preview a Done took is the job's to end; any other ends here. */
    @MainThread
    private void endVisitPreview() {
        if (mDoneTaken) {
            mDoneTaken = false;
            mPreviewId = null;
        } else {
            endPreview(true);
        }
    }

    /**
     * The depth-cut level Done writes for {@code now}: its own; the one the depth map gives when the
     * reset arrow asked for the default ({@code depth} is that map); NaN when there is nothing to cut.
     */
    @VisibleForTesting
    static float levelToWrite(@NonNull DepthDraft.Values now, @Nullable LayeredPhotoActivity.Gray depth) {
        if (!now.defaultLevel()) return now.level;
        return depth == null ? Float.NaN : LayeredRecut.defaultLevel(depth.pixels);
    }

    private void endVisit() {
        mDraft.close();
        dropFront();
        mFolders.clear();
        mTakenBack.clear();
        mMaking = false;
        mRequest++;
        mMake = null;
        mMakeId = null;
        mMakeFor = null;
        mMakeSource = null;
        mMadeId = null;
        mStartFailure = null;
        mAgreed = false;
        mMissing = -1L;
        mDepthSelected = false;
        mPicking = false;
        mChooseDown = false;
        mShown = null;
        mMoving = null;
        mClockHand = HAND_NONE;
        mHandClock = null;
        endVisitPreview();
        applyOutline();
        if (mClockSelected) {
            mClockSelected = false;
            WallpaperBackdropView backdrop = mHost.backdrop();
            if (backdrop != null) backdrop.setClockRing(null);
        }
        renderRow();
    }

    // ---- The switch and the make --------------------------------------------------------------

    @MainThread
    private void switchTurned(boolean on) {
        DepthDraft.Values now = mDraft.now();
        if (now == null) {
            renderRow();
            return;
        }
        if (!on) {
            // Whatever was asked of the maker is let go: a completion in flight no longer counts.
            mRequest++;
            if (mMaking && mMakeId != null && mMaker.isMaking(mMakeId)) mMaker.cancel();
            mMaking = false;
            mMake = null;
            mMakeId = null;
            mStartFailure = null;
            if (live(now)) change(now.withOn(false));
            renderRow();
            return;
        }
        if (!now.id.isEmpty() && sameFile(now.photo, mShown)) {
            change(now.withOn(true));
            renderRow();
            mHost.select(ThingIds.DEPTH);
            return;
        }
        mRequest++;
        mMaking = true;
        mMakeFor = mShown;
        mStartFailure = null;
        mMake = null;
        mMakeId = null;
        renderRow();
        final int visit = mVisit;
        final int request = mRequest;
        final File tried = mMakeFor;
        final String active = mActiveId;
        mWallpaper.queue(() -> {
            // Layers made of this photo before are taken back: no download, no make.
            File photo = tried != null ? tried : mWallpaper.keptOriginal();
            String saved = photo == null ? null : mMaker.saved(photo, active);
            LayeredStore.Choices savedChoices = saved == null ? null : choicesOf(saved);
            long missing = savedChoices != null ? 0L
                : Math.max(0L, TaiLayeredPhoto.status(mApp).optLong("missingBytes", 0L));
            mMain.post(() -> {
                if (visit != mVisit || request != mRequest || !mMaking) return;
                if (saved != null && savedChoices != null) {
                    mMaking = false;
                    mMake = null;
                    mFolders.put(saved, savedChoices);
                    if (tried != null) mTakenBack.add(tried.getPath());
                    if (mDraft.now() != null) change(DepthDraft.Values.of(true, saved, tried, savedChoices));
                    renderRow();
                    notifyChanged();
                    if (live(mDraft.now())) mHost.select(ThingIds.DEPTH);
                    return;
                }
                mMissing = missing;
                if (missing <= 0L || mAgreed) startMake();
                else renderRow();
            });
        });
    }

    /** Copies the photo and starts the make on the wallpaper's worker; the answer comes back to main. */
    @MainThread
    private void startMake() {
        if (!mMaking) return;
        final int visit = mVisit;
        final int request = mRequest;
        // The photo the switch was turned on for, whatever shows by the time the worker runs.
        final File tried = mMakeFor;
        // Every Layered photo this visit has had in its draft: Undo may bring any of them back.
        final java.util.Set<String> held = new java.util.HashSet<>(mFolders.keySet());
        DepthDraft.Values drafted = mDraft.now();
        if (drafted != null && !drafted.id.isEmpty()) held.add(drafted.id);
        mWallpaper.queue(() -> {
            File photo = tried != null ? tried : mWallpaper.keptOriginal();
            Source source = new Source(tried, tried != null ? tried.getAbsolutePath() : mWallpaper.keptIdentity());
            // The tried copy can go when its step is dropped: the make reads its own copy of it.
            File own = copyForMake(photo);
            if (own != null) mMaker.makeRoom(held);
            Started started = own == null ? new Started(false, "", "not_found") : mMaker.start(own, null);
            mMain.post(() -> madeStarted(visit, request, own, started, source));
        });
    }

    @MainThread
    private void madeStarted(int visit, int request, @Nullable File own, @NonNull Started started,
                             @NonNull Source source) {
        if (started.accepted) {
            mSourceCopy = own;
            LayeredPhotoNotice.watch(mApp);
            LayeredPhotoNotice.editModeMake(started.id);
        } else if (own != null) {
            //noinspection ResultOfMethodCallIgnored
            own.delete();
        }
        if (visit != mVisit || request != mRequest || !mMaking) {
            // The switch went off while it was starting: that make is not wanted.
            if (started.accepted && visit == mVisit && mMaker.isMaking(started.id)) mMaker.cancel();
            return;
        }
        if (!started.accepted) {
            mStartFailure = started.code;
        } else {
            mMakeId = started.id;
            mMakeSource = source;
            mStartFailure = null;
            // The notice stays quiet while this screen shows the make.
            LayeredPhotoNotice.showing(mApp, started.id);
        }
        renderRow();
        // A make quick enough to have ended before this ran: its end is read from the maker.
        if (started.accepted) {
            LayeredMaking.Make current = mMaker.current(started.id);
            if (current != null) onMake(started.id, current);
        }
    }

    /**
     * An original kept with no home view beside it (kept before originals carried one) takes the
     * view Home shows, when that view fits the photo's size: Home's copy is the same picture.
     */
    @VisibleForTesting
    @WorkerThread
    static void homeViewFromHome(@NonNull File photo, @NonNull File copy, @NonNull File home) {
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(photo.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return;
        com.termux.app.chrome.WallCanvasRecord record =
            com.termux.app.chrome.WallCanvasRecord.read(home, bounds.outWidth, bounds.outHeight);
        if (record != null) com.termux.app.chrome.WallCanvasRecord.write(copy, record);
    }

    @WorkerThread
    @Nullable
    private File copyForMake(@Nullable File photo) {
        if (photo == null || !photo.isFile()) return null;
        File cache = mApp.getCacheDir();
        File[] old = cache.listFiles((d, name) -> name.startsWith("depth-source-"));
        if (old != null && !mMaker.isMakingAnything()) {
            for (File file : old) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
        String name = photo.getName();
        int dot = name.lastIndexOf('.');
        String extension = dot >= 0 && name.length() - dot <= 6 ? name.substring(dot) : "";
        File out = new File(cache, "depth-source-" + System.nanoTime() + extension);
        try (InputStream in = new FileInputStream(photo); OutputStream sink = new FileOutputStream(out)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) sink.write(buffer, 0, read);
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return null;
        }
        // The make takes the photo with its home view: the record beside it goes to the copy.
        com.termux.app.chrome.WallCanvasRecord.carry(photo, out);
        if (!com.termux.app.chrome.WallCanvasRecord.fileFor(out).isFile()) {
            homeViewFromHome(photo, out,
                com.termux.app.chrome.WallpaperPictureReader.managedWallpaperExactFile(mApp));
        }
        return out;
    }

    @MainThread
    private void retry() {
        mStartFailure = null;
        String id = mMakeId;
        LayeredMaking.Make make = mMake;
        if (id != null && make != null && make.phase == LayeredMaker.Phase.FAILED) {
            final int visit = mVisit;
            final int request = mRequest;
            mWallpaper.queue(() -> {
                Started started = mMaker.start(null, id);
                mMain.post(() -> {
                    if (visit != mVisit || request != mRequest || !mMaking) return;
                    if (!started.accepted) mStartFailure = started.code;
                    renderRow();
                });
            });
            renderRow();
            return;
        }
        mRequest++;
        mMaking = true;
        mMake = null;
        mMakeId = null;
        mMakeFor = mShown;
        startMake();
    }

    @MainThread
    private void onMake(@NonNull String id, @NonNull LayeredMaking.Make make) {
        if (!mMaking || mMakeId == null || !id.equals(mMakeId)) return;
        LayeredMaking.Make before = mMake;
        mMake = make;
        if (make.phase == LayeredMaker.Phase.CANCELLED) {
            mMaking = false;
            mMake = null;
        } else if (make.phase == LayeredMaker.Phase.DONE
            && (before == null || before.phase != LayeredMaker.Phase.DONE)) {
            final int visit = mVisit;
            final int request = mRequest;
            final Source source = mMakeSource;
            LayeredPhotoWallpaper layered = mHost.layered();
            final LayeredPhotoPictures.Placement placement = layered == null ? null : layered.syncedPlacement();
            mWallpaper.queue(() -> {
                // A make of the committed picture is its only while Home still holds that picture.
                boolean same = source != null && (source.tried != null
                    || (!source.identity.isEmpty() && source.identity.equals(mWallpaper.keptIdentity())));
                LayeredStore.Choices read = choicesOf(id);
                final LayeredStore.Choices choices = same && read != null && placement != null
                    ? placeNewClock(id, read, placement) : read;
                mMain.post(() -> adopt(visit, request, id, same ? choices : null, same));
            });
        }
        if (make.phase != LayeredMaker.Phase.RUNNING && make.phase != LayeredMaker.Phase.DONE) dropSourceCopy();
        renderRow();
    }

    /** The make finished and its choices are read: they become the draft, shown on the live screen. */
    @MainThread
    private void adopt(int visit, int request, @NonNull String id, @Nullable LayeredStore.Choices choices,
                       boolean sameSource) {
        // A switch that went off since, or another visit, answers nothing.
        if (visit != mVisit || request != mRequest || !mMaking || !id.equals(mMakeId)) return;
        mMaking = false;
        mMake = null;
        dropSourceCopy();
        if (!sameSource) {
            // Home changed while it was made: it is not this photo's.
            renderRow();
            return;
        }
        mMadeId = id;
        // Its layers are the draft's from here: Undo and Redo own them, as for layers taken back.
        if (mMakeFor != null) mTakenBack.add(mMakeFor.getPath());
        if (choices != null) mFolders.put(id, choices);
        if (mDraft.now() != null) change(DepthDraft.Values.of(true, id, mMakeFor, choices));
        renderRow();
        notifyChanged();
        if (live(mDraft.now())) mHost.select(ThingIds.DEPTH);
    }

    private void dropSourceCopy() {
        File copy = mSourceCopy;
        mSourceCopy = null;
        if (copy != null) {
            //noinspection ResultOfMethodCallIgnored
            copy.delete();
            //noinspection ResultOfMethodCallIgnored
            com.termux.app.chrome.WallCanvasRecord.fileFor(copy).delete();
        }
    }

    /**
     * A clock still where every new make starts it goes where the subject hides it least, saved
     * with the make so the draft and Undo begin from there. A clock the user placed stays. Worker.
     */
    @WorkerThread
    @NonNull
    private LayeredStore.Choices placeNewClock(@NonNull String id, @NonNull LayeredStore.Choices choices,
                                               @NonNull LayeredPhotoPictures.Placement placement) {
        LayeredStore.Clock c = choices.clock;
        if (!c.equals(LayeredStore.Clock.NEW_MAKE)) return choices;
        File dir;
        try {
            dir = LayeredStore.dir(mApp, id);
        } catch (IllegalArgumentException e) {
            return choices;
        }
        float height = WallpaperClockScene.leastHiddenHeight(dir, placement, c);
        if (height == c.height) return choices;
        LayeredStore.Clock placed = c.withPlace(c.across, height);
        if (!LayeredStore.writeClock(dir, placed)) return choices;
        LayeredStore.Choices read = choicesOf(id);
        return read != null ? read : choices.withClock(placed);
    }

    @Nullable
    private LayeredStore.Choices choicesOf(@NonNull String id) {
        try {
            return LayeredStore.readChoices(LayeredStore.dir(mApp, id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @MainThread
    private void renderRow() {
        DepthDraft.Values now = mDraft.now();
        boolean showsMake = mMaking && sameFile(mMakeFor, mShown);
        LayeredMaking.Shown making = null;
        if (showsMake) {
            LayeredMaking.Make make = mMake;
            if (mStartFailure != null) {
                make = new LayeredMaking.Make(LayeredMaker.Phase.FAILED, "", 0, 0, mStartFailure, "", false);
            }
            making = LayeredMaking.of(make, null, true, mMissing < 0L ? 0L : mMissing, mAgreed);
        }
        boolean made = now != null && !now.id.isEmpty() && sameFile(now.photo, mShown);
        DepthRow row = DepthRow.of(live(now), made, mHasPhoto && now != null, making, mStepHigh);
        if (row.line == DepthRow.Line.STEP) {
            mStepHigh = Math.max(mStepHigh, row.stepNumber);
            mShareHigh = Math.max(mShareHigh, row.share(making.percent));
        } else {
            mStepHigh = 0;
            mShareHigh = 0f;
        }
        mRow.show(row);
        boolean changed = !row.equals(mRowShown);
        mRowShown = row;
        if (changed) {
            mDepthCard.refresh();
            notifyChanged();
        } else {
            mDepthCard.refreshProgress();
        }
    }

    // ---- The live screen ----------------------------------------------------------------------

    /** A change or its undo: the live screen shows it, and the cards follow. */
    @MainThread
    private void onDraftChanged(@NonNull DepthDraft.Values now, @NonNull DepthDraft.Values was) {
        // Another Layered photo (a make, its Undo): the front loaded for the last one is not its.
        boolean other = !now.id.equals(was.id);
        if (other) dropFront();
        updateScreen();
        if (other) {
            if (mDepthSelected) loadFront();
        } else {
            boolean taps = !now.taps.equals(was.taps);
            if (taps) {
                LayeredTapSession session = mTapSession;
                if (session != null && !session.draft().taps().equals(now.taps)) session.draft().restore(now.taps);
            }
            if (taps || Float.compare(now.level, was.level) != 0) makeFront();
        }
        renderRow();
        mDepthCard.refresh();
        mClockCard.refresh();
        notifyChanged();
    }

    /**
     * Puts on the live screen what the draft says: the made layers (or the plain photo), the clock,
     * tilt, and the subject's outline. A Layered photo the phone has but this draft is not for (a
     * photo was tried over it) is not drawn either; the layers load again only when the preview's
     * photo changes.
     */
    @MainThread
    private void updateScreen() {
        DepthDraft.Values now = mDraft.now();
        LayeredPhotoWallpaper layered = mHost.layered();
        if (now == null || layered == null) return;
        boolean parked = !sameFile(now.photo, mShown);
        boolean engaged = mDraft.changed() || mMadeId != null || (parked && !mActiveId.isEmpty());
        if (!engaged) {
            // A Done that took the preview ends it in its own job.
            if (mPreviewId != null && !mDoneTaken) endPreview(true);
            return;
        }
        String id = live(now) ? now.id : "";
        boolean tilt = live(now) && now.tilt;
        boolean changed = !id.equals(mPreviewId);
        mPreviewId = id;
        layered.setPreviewLoaded(this::previewLoaded);
        layered.setPreview(id, tilt, now.strength);
        if (changed) mHost.syncLayered();
        pushHeldFront();
        applyClock();
        applyOutline();
    }

    /** The previewed photo's pictures landed: its clock and the line round its subject can go on. */
    @MainThread
    private void previewLoaded() {
        applyClock();
        applyOutline();
    }

    /** The clock the draft shows on the live screen, built over the previewed photo's own place for it. */
    private void applyClock() {
        DepthDraft.Values now = mDraft.now();
        LayeredPhotoWallpaper layered = mHost.layered();
        if (now == null || layered == null || !layered.previewing()) return;
        WallpaperClockScene base = layered.clockBase();
        layered.setClockPreview(base != null && live(now) && now.clock.on ? base.withClock(now.clock) : null);
    }

    /** Back or Revert, or the write is over: the live screen as the phone has it. */
    @MainThread
    private void endPreview(boolean sync) {
        LayeredPhotoWallpaper layered = mHost.layered();
        if (layered == null || (mPreviewId == null && !layered.previewing())) {
            mPreviewId = null;
            return;
        }
        mPreviewId = null;
        layered.setPreviewLoaded(null);
        layered.setPreview(null, false);
        layered.setClockPreview(null);
        if (sync) mHost.syncLayered();
    }

    private void notifyChanged() {
        Runnable changed = mChanged;
        if (changed != null) changed.run();
    }

    // ---- The front and its outline -------------------------------------------------------------

    /**
     * Loads what the draft's Layered photo's front is made from, once per photo, off the main
     * thread: the tap tool's planes and the depth map the slider cuts. When they are loaded
     * already, the front is made and outlined again.
     */
    @MainThread
    private void loadFront() {
        DepthDraft.Values now = mDraft.now();
        String id = now == null ? "" : now.id;
        if (!id.equals(mFrontId)) dropFront();
        if (id.isEmpty() || mFolders.get(id) == null) return;
        mFrontId = id;
        loadTaps();
        // Every photo has the slider: the map also says where its thumb rests.
        if (mDepthMap == null) loadDepth();
        makeFront();
    }

    /** Lets go of the front, its outline and anything asked for it: another photo, or the visit ends. */
    @MainThread
    private void dropFront() {
        mFrontId = "";
        mFrontUnsent = false;
        mUnsentFront = null;
        mFrontGen++;
        mFrontSeq++;
        mTapSession = null;
        mTapsLoading = false;
        mTapsRead = false;
        mTapsUnavailable = false;
        mTapFailure = 0;
        mTapRunning = false;
        mDepthMap = null;
        mDepthLoading = false;
        mDefaultLevel = Float.NaN;
        dropOutline();
        applyOutline();
    }

    @MainThread
    private void loadTaps() {
        DepthDraft.Values now = mDraft.now();
        String id = now == null ? "" : now.id;
        if (mTapSession != null || mTapsLoading || mTapsRead || id.isEmpty()) return;
        mTapsLoading = true;
        mFrontId = id;
        final int visit = mVisit;
        final int gen = mFrontGen;
        mTaps.execute(() -> {
            LayeredPhotoActivity.Loaded loaded = null;
            LayeredStore.Choices choices = choicesOf(id);
            try {
                if (choices != null) loaded = mPlanes.taps(LayeredStore.dir(mApp, id), choices);
            } catch (RuntimeException | OutOfMemoryError e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the taps failed", e);
            }
            final LayeredPhotoActivity.Loaded read = loaded;
            mMain.post(() -> {
                // Read for another visit or another photo: not this front's.
                if (visit != mVisit || gen != mFrontGen) return;
                mTapsLoading = false;
                boolean found = foundSubject();
                if (read == null || read.objects == null || (found && read.autoPlane == null)) {
                    // A subject was found but cannot be read: a tap has nothing to stand on. Say so
                    // in the choosing bar, never fail silently (pong, 2026-12-10). A photo with no
                    // subject found keeps its slider and says nothing.
                    mTapsUnavailable = found;
                    if (found) {
                        Logger.logInfo(LOG_TAG, "Taps unavailable: " + (read == null ? "nothing read"
                            : read.autoPlane == null ? "no subject plane" : "no objects"));
                    }
                    // A front asked for while this was read (the reset arrow) is made now.
                    makeFront();
                    mDepthCard.refresh();
                    return;
                }
                // A read that failed earlier in the visit and works now: the tool is back.
                mTapsUnavailable = false;
                // Over a depth cut with no subject behind it, taps need the objects the make found.
                // This answer stands for the visit; a read that failed is asked for again.
                if (read.autoPlane == null && !read.tapFeatures) {
                    mTapsRead = true;
                    mDepthCard.refresh();
                    return;
                }
                DepthDraft.Values current = mDraft.now();
                List<LayeredTaps.Tap> saved = read.savedTaps == null
                    ? Collections.<LayeredTaps.Tap>emptyList() : read.savedTaps;
                LayeredTapDraft draft = new LayeredTapDraft(saved, current != null ? current.taps : saved, 0);
                mTapSession = new LayeredTapSession(read.autoPlane, read.autoWidth, read.autoHeight,
                    read.objects, draft);
                makeFront();
                chargeVisit();
                mDepthCard.refresh();
            });
        });
    }

    @MainThread
    private void loadDepth() {
        DepthDraft.Values now = mDraft.now();
        String id = now == null ? "" : now.id;
        if (mDepthMap != null || mDepthLoading || id.isEmpty()) return;
        mDepthLoading = true;
        mFrontId = id;
        final int visit = mVisit;
        final int gen = mFrontGen;
        mTaps.execute(() -> {
            LayeredPhotoActivity.Gray depth = null;
            try {
                depth = mPlanes.depth(LayeredStore.dir(mApp, id));
            } catch (RuntimeException | OutOfMemoryError e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the depth map failed", e);
            }
            final LayeredPhotoActivity.Gray read = depth;
            final float level = read == null ? Float.NaN : LayeredRecut.defaultLevel(read.pixels);
            mMain.post(() -> {
                if (visit != mVisit || gen != mFrontGen) return;
                mDepthLoading = false;
                if (read == null) return;
                mDepthMap = read;
                mDefaultLevel = level;
                // The cut keeps the map it was asked with: charging may let go of it afterwards.
                if (depthCut()) makeFront();
                chargeVisit();
                mDepthCard.refresh();
            });
        });
    }

    /**
     * The draft's front on the live screen and as an outline: its base (the subject found, or the
     * depth map cut at the draft's level) with the taps over it, so the next tap knows add from
     * remove. Made off the main thread; the newest ask wins.
     */
    @MainThread
    private void makeFront() {
        DepthDraft.Values now = mDraft.now();
        if (now == null || now.id.isEmpty() || !now.id.equals(mFrontId)) return;
        LayeredStore.Choices folder = mFolders.get(now.id);
        if (folder == null) return;
        final LayeredTapSession session = mTapSession;
        final boolean cut = depthCut();
        final LayeredPhotoActivity.Gray depth = mDepthMap;
        final byte[] found = session == null ? null : session.found();
        float wanted = Float.NaN;
        if (cut) {
            if (depth == null) {
                // Charging let the map go (or it is not read yet): the load makes the front when it lands.
                loadDepth();
                return;
            }
            wanted = Float.isNaN(now.level) || now.defaultLevel() ? mDefaultLevel : now.level;
            if (Float.isNaN(wanted)) return;
        } else if (found == null) {
            // The subject found is not read (yet): the load makes the front when it lands. Where it
            // cannot be read and the folder's own front is that subject, the screen goes back to it
            // (the reset arrow after a slide), with no outline to draw.
            if (!mTapsLoading && folder.front == LayeredStore.Front.SUBJECT && folder.taps.equals(now.taps)) {
                ++mFrontSeq;
                showFront(null, null);
            }
            return;
        }
        final float level = wanted;
        // The folder's own front is what the screen draws already.
        boolean ownBase = cut
            ? folder.front == LayeredStore.Front.DEPTH && !Float.isNaN(folder.level)
                && Math.abs(folder.level - level) < 1e-4f
            : folder.front == LayeredStore.Front.SUBJECT;
        final boolean own = ownBase && folder.taps.equals(now.taps);
        final LayeredTapSession.Plan plan = session == null ? null : session.plan();
        final int seq = ++mFrontSeq;
        final int visit = mVisit;
        final int gen = mFrontGen;
        mTaps.execute(() -> {
            // A slider on the move asks many times: only the newest is worth cutting.
            if (seq != mFrontSeq) return;
            byte[] base;
            int w;
            int h;
            if (cut) {
                base = LayeredRecut.cut(depth.pixels, depth.width, depth.height, level);
                w = depth.width;
                h = depth.height;
                if (plan != null && (plan.width != w || plan.height != h)) {
                    base = LayeredTaps.fit(base, w, h, plan.width, plan.height);
                    w = plan.width;
                    h = plan.height;
                }
            } else {
                base = found;
                w = plan.width;
                h = plan.height;
            }
            final byte[] over = base;
            final byte[] plane = plan == null ? base : plan.makeOver(base);
            Edge outline = outlineOf(plane, w, h);
            // Only where something is in front is kept: the plane itself is let go here.
            LayeredPhotoPictures.Front drawn = own ? null : LayeredPhotoPictures.Front.of(plane, w, h);
            mMain.post(() -> {
                if (visit != mVisit || gen != mFrontGen || seq != mFrontSeq) return;
                if (session != null && session == mTapSession) session.shown(plane, over);
                showFront(drawn, outline);
            });
        });
    }

    /**
     * The line round {@code front}, at most {@link #OUTLINE_PIXEL_BUDGET} pixels (a larger front
     * is outlined at a smaller size); null when nothing is in front.
     */
    @VisibleForTesting
    @Nullable
    static Edge outlineOf(@NonNull byte[] front, int width, int height) {
        int step = 1;
        while ((long) ceilDiv(width, step) * ceilDiv(height, step) > OUTLINE_PIXEL_BUDGET) step++;
        byte[] plane = front;
        int w = width;
        int h = height;
        if (step > 1) {
            w = ceilDiv(width, step);
            h = ceilDiv(height, step);
            plane = SubjectOutline.shrink(front, width, height, step);
        }
        byte[] edge = SubjectOutline.edgeOf(plane, w, h);
        return SubjectOutline.any(edge) ? new Edge(edge, w, h) : null;
    }

    private static int ceilDiv(int value, int by) {
        return (value + by - 1) / by;
    }

    /**
     * A front was cut or combined: the live screen draws its subject ({@code drawn}; null for the
     * folder's own), and its outline goes round it.
     */
    @MainThread
    private void showFront(@Nullable LayeredPhotoPictures.Front drawn, @Nullable Edge outline) {
        LayeredPhotoWallpaper layered = mHost.layered();
        if (layered != null && layered.previewing() && live(mDraft.now())) {
            mFrontUnsent = false;
            mUnsentFront = null;
            layered.setPreviewFront(drawn);
        } else {
            // Not drawn now: the latest front waits for the draft to go live (one plane, the newest).
            mFrontUnsent = true;
            mUnsentFront = drawn;
        }
        // The old picture is not recycled: the view may still draw it for a frame.
        mOutline = outline;
        mOutlineBitmap = null;
        mOutlineFailed = false;
        applyOutline();
    }

    /** Pushes a front that was cut when nothing could draw it, once the draft is live and previewing. */
    @MainThread
    private void pushHeldFront() {
        if (!mFrontUnsent) return;
        LayeredPhotoWallpaper layered = mHost.layered();
        if (layered == null || !layered.previewing() || !live(mDraft.now())) return;
        LayeredPhotoPictures.Front front = mUnsentFront;
        mFrontUnsent = false;
        mUnsentFront = null;
        layered.setPreviewFront(front);
        chargeVisit();
    }

    /** The outline's pixels go: nothing shows it any more. */
    private void dropOutline() {
        mOutline = null;
        mOutlineBitmap = null;
        mOutlineFailed = false;
    }

    /** The picture of {@link #mOutline}, row by row at the picture's own stride; null when there is none or it could not be made. */
    @Nullable
    private Bitmap outlineBitmap() {
        Edge edge = mOutline;
        if (edge == null || mOutlineFailed) return null;
        if (mOutlineBitmap == null) {
            try {
                Bitmap bitmap = Bitmap.createBitmap(edge.width, edge.height, Bitmap.Config.ALPHA_8);
                byte[] rows = SubjectOutline.rows(edge.pixels, edge.width, edge.height, bitmap.getRowBytes());
                bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rows));
                mOutlineBitmap = bitmap;
            } catch (RuntimeException | OutOfMemoryError e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Drawing the subject's outline failed", e);
                mOutlineFailed = true;
            }
        }
        return mOutlineBitmap;
    }

    /**
     * The subject's outline is on the live screen while Depth effects is selected and its photo
     * shows; while it is not, its picture is let go (the edge stays until the front changes).
     */
    @MainThread
    private void applyOutline() {
        applyOutlineNow();
        chargeVisit();
    }

    /**
     * Every plane this visit holds beside the pictures (the unsent front, the tap session's planes,
     * the depth map, the outline's edge and picture) is charged against the pictures' budget
     * ({@link LayeredPhotoWallpaper#setVisitBytes}). When the pictures no longer fit beside them,
     * what can be read again goes first: the depth map, which the next cut reads again. The unsent
     * front is the newest cut and is never let go here.
     */
    @MainThread
    private void chargeVisit() {
        LayeredPhotoWallpaper layered = mHost.layered();
        if (layered == null) return;
        if (layered.setVisitBytes(visitBytes())) return;
        if (mDepthMap != null) {
            mDepthMap = null;
            mDefaultLevel = Float.NaN;
            layered.setVisitBytes(visitBytes());
        }
    }

    /** Whether the depth map is held now. For tests. */
    @VisibleForTesting
    boolean depthMapHeld() {
        return mDepthMap != null;
    }

    /** The bytes of the planes this visit holds beside the pictures. */
    @VisibleForTesting
    long visitBytes() {
        long bytes = 0L;
        if (mUnsentFront != null) bytes += mUnsentFront.bytes();
        if (mDepthMap != null) bytes += mDepthMap.pixels.length;
        LayeredTapSession session = mTapSession;
        if (session != null) bytes += session.heldBytes();
        Edge edge = mOutline;
        if (edge != null) bytes += edge.pixels.length;
        Bitmap outline = mOutlineBitmap;
        if (outline != null && !outline.isRecycled()) bytes += outline.getAllocationByteCount();
        return bytes;
    }

    @MainThread
    private void applyOutlineNow() {
        WallpaperBackdropView backdrop = mHost.backdrop();
        LayeredPhotoWallpaper layered = mHost.layered();
        LayeredPhotoPictures.Placement placement = layered == null ? null : layered.placement();
        if (backdrop == null || mOutline == null || !mDepthSelected || !live(mDraft.now()) || placement == null) {
            if (backdrop != null) backdrop.setSubjectOutline(null, null, 0);
            mOutlineBitmap = null;
            if (!mDepthSelected) mOutline = null;
            return;
        }
        Bitmap outline = outlineBitmap();
        backdrop.setSubjectOutline(outline, outline == null ? null : placement,
            EditSurfaceLook.accent(backdrop.getContext()));
    }

    /** The edge of the front now shown, 255 on the line; null when nothing is in front. For tests. */
    @VisibleForTesting
    @Nullable
    byte[] outlineForTest() {
        Edge edge = mOutline;
        return edge == null ? null : edge.pixels;
    }

    /** The bytes the outline holds now: its edge and its picture. For tests. */
    @VisibleForTesting
    long outlineBytesForTest() {
        Edge edge = mOutline;
        Bitmap bitmap = mOutlineBitmap;
        return (edge == null ? 0L : edge.pixels.length)
            + (bitmap == null || bitmap.isRecycled() ? 0L : bitmap.getAllocationByteCount());
    }

    // ---- Taps on the picture ------------------------------------------------------------------

    /** A tap on the picture while Depth effects is selected: runs the model for that place. */
    @MainThread
    private void subjectTap(float rawX, float rawY) {
        LayeredTapSession session = mTapSession;
        WallpaperBackdropView backdrop = mHost.backdrop();
        LayeredPhotoWallpaper layered = mHost.layered();
        LayeredPhotoPictures.Placement placement = layered == null ? null : layered.placement();
        DepthDraft.Values now = mDraft.now();
        String id = now == null ? "" : now.id;
        if (session == null || backdrop == null || placement == null || id.isEmpty()) return;
        if (!backdrop.frameAt(rawX, rawY, mPoint)
            || !DepthTapMap.toPhoto(placement, mPoint[0], mPoint[1], mPhotoPoint)) {
            return;
        }
        // A tap on what an earlier tap changed takes that tap back whole, with no model run.
        if (session.takeBack(mPhotoPoint[0], mPhotoPoint[1])) {
            mTapFailure = 0;
            if (now != null) change(now.withTaps(session.draft().taps()));
            mDepthCard.refresh();
            return;
        }
        if (session.draft().full()) {
            mTapFailure = R.string.layered_photo_tap_failed_too_many;
            mDepthCard.refresh();
            return;
        }
        LayeredTapSession.Run run = session.offer(mPhotoPoint[0], mPhotoPoint[1]);
        if (run != null) runTap(id, session, run);
    }

    @MainThread
    private void runTap(@NonNull String id, @NonNull LayeredTapSession session, @NonNull LayeredTapSession.Run run) {
        int w = session.width();
        int h = session.height();
        int tapId = run.tap.id;
        float x = run.tap.x;
        float y = run.tap.y;
        mTapRunning = true;
        mTapFailure = 0;
        mDepthCard.refresh();
        final int visit = mVisit;
        mTaps.execute(() -> {
            LayeredTapping.Outcome outcome = LayeredTapping.tap(mApp, id, tapId, x, y, () -> { });
            byte[] object = null;
            if (outcome.ok && outcome.object != null) {
                LayeredPhotoActivity.Gray gray = LayeredPhotoActivity.gray(outcome.object);
                if (gray != null) object = LayeredTaps.fit(gray.pixels, gray.width, gray.height, w, h);
            }
            byte[] found = object;
            mMain.post(() -> {
                if (visit != mVisit || session != mTapSession) return;
                mTapRunning = false;
                mTapFailure = found != null ? 0
                    : LayeredPhotoActivity.tapFailureText(LayeredMaking.tapReasonOf(outcome.code));
                LayeredTapDraft.Point next = session.finish(run, found);
                DepthDraft.Values now = mDraft.now();
                if (found != null && now != null) change(now.withTaps(session.draft().taps()));
                mDepthCard.refresh();
                if (next == null) return;
                // The tap that waited: on what a tap changed (this one's object included) it takes
                // that tap back; anywhere else it runs.
                LayeredTapSession.Run after = session.next(next);
                if (after != null) {
                    runTap(id, session, after);
                    return;
                }
                // It ran nothing: it took a tap back, or the list has no room for another.
                if (session.draft().full()) mTapFailure = R.string.layered_photo_tap_failed_too_many;
                DepthDraft.Values latest = mDraft.now();
                if (latest != null) change(latest.withTaps(session.draft().taps()));
                mDepthCard.refresh();
            });
        });
    }

    // ---- The real maker and planes -------------------------------------------------------------

    @NonNull
    private static Maker realMaker(@NonNull Context app) {
        return new Maker() {
            @Nullable private LayeredMaker.Listener mListener;

            @NonNull @Override public Started start(@Nullable File photo, @Nullable String retryId) {
                LayeredMaker.Started s = LayeredMaker.get(app).start(photo, retryId, Float.NaN, true);
                return new Started(s.accepted, s.id, s.code);
            }

            @Nullable @Override public String saved(@NonNull File photo, @NonNull String prefer) {
                return LayeredStore.madeFromIn(LayeredStore.root(app), photo, prefer);
            }

            @Override public void makeRoom(@NonNull java.util.Set<String> held) {
                LayeredPhotoWallpaper.prune(app, held);
            }

            @Override public boolean cancel() {
                return LayeredMaker.get(app).cancel();
            }

            @Override public boolean isMaking(@NonNull String id) {
                return LayeredMaker.get(app).isMaking(id);
            }

            @Override public boolean isMakingAnything() {
                return LayeredMaker.get(app).isRunning();
            }

            @Nullable @Override public LayeredMaking.Make current(@NonNull String id) {
                LayeredMaker.State s = LayeredMaker.get(app).state();
                return s.id.equals(id) ? LayeredMaking.Make.of(s) : null;
            }

            @Override public void listen(@Nullable MakerListener listener) {
                LayeredMaker maker = LayeredMaker.get(app);
                if (mListener != null) maker.removeListener(mListener);
                mListener = null;
                if (listener == null) return;
                mListener = state -> listener.onMake(state.id, LayeredMaking.Make.of(state));
                maker.addListener(mListener);
            }
        };
    }

    @NonNull
    private static Planes realPlanes() {
        return new Planes() {
            @Nullable @Override public LayeredPhotoActivity.Loaded taps(@NonNull File dir,
                                                                       @NonNull LayeredStore.Choices choices) {
                LayeredPhotoActivity.Loaded loaded = new LayeredPhotoActivity.Loaded();
                LayeredPhotoActivity.readTaps(dir, choices, loaded);
                return loaded;
            }

            @Nullable @Override public LayeredPhotoActivity.Gray depth(@NonNull File dir) {
                File file = new File(dir, LayeredStore.DEPTH_FILE);
                return file.isFile() ? LayeredPhotoActivity.gray(file) : null;
            }
        };
    }
}
