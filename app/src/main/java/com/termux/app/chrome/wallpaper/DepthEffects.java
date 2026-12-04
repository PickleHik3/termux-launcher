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
 * subject's outline), and Done writes the choices and sets the Layered photo after the
 * wallpaper's own commit. Back and Revert put the live screen back.</p>
 *
 * <p>A draft is for one photo ({@link DepthDraft.Values#photo}). The wallpaper tells which photo
 * the live screen shows ({@link #shown}) and which Done set ({@link #committed}): a draft for
 * another photo shows nothing, and Done never sets it.</p>
 */
public final class DepthEffects implements ThingProvider, EditWallpaper.PhotoWatcher {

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
        /** The automatic subject and every tap's object. */
        @Nullable @WorkerThread LayeredPhotoActivity.Loaded taps(@NonNull File dir,
                                                                 @NonNull LayeredStore.Choices choices);

        /** The depth map; null when the folder has none. */
        @Nullable @WorkerThread LayeredPhotoActivity.Gray depth(@NonNull File dir);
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
    /** Bumped on every attach, so a worker's answer for an older visit is dropped. */
    private int mVisit;
    /** Bumped when the switch is turned off or a make is asked again: an answer for an older ask is dropped. */
    private int mRequest;

    /** The tried photo the live screen shows, or null for the committed picture. */
    @Nullable private File mShown;
    private int mPhotoSeq;
    /** The Layered photo on the phone when edit mode opened; empty for none. */
    @NonNull private String mActiveId = "";
    /** Its front is a depth cut (the In front slider) or the subject model's (taps). */
    private boolean mDepthCut;
    private boolean mTappable;
    /** There is a photo to make Depth effects from. */
    private boolean mHasPhoto;

    // The make started in this visit.
    @Nullable private String mMakeId;
    @Nullable private File mMakeFor;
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
    private float mStartHeight;
    @NonNull private final Rect mBox = new Rect();
    @NonNull private final float[] mPoint = new float[2];
    @NonNull private final float[] mPhotoPoint = new float[2];

    // The live screen.
    /** The id {@link LayeredPhotoWallpaper#setPreview} holds for this visit; null while not previewing. */
    @Nullable private String mPreviewId;

    // The front: the tap tool's state, or the depth map to cut.
    @Nullable private LayeredTapSession mTapSession;
    private boolean mTapsLoading;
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
    private static final class Edge {
        @NonNull final byte[] pixels;
        final int width;
        final int height;

        Edge(@NonNull byte[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /** What Done writes once the wallpaper has set its photo (when the draft is for a tried one). */
    @Nullable private Runnable mPendingWrite;
    /** Writes queued or waiting: the preview stays until they have landed. */
    private int mWrites;

    public DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper) {
        this(context, host, wallpaper, realMaker(context.getApplicationContext()), realPlanes(), TAPS);
    }

    @VisibleForTesting
    DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper,
                 @NonNull Maker maker, @NonNull Planes planes, @NonNull Executor taps) {
        mApp = context.getApplicationContext();
        mHost = host;
        mWallpaper = wallpaper;
        mMaker = maker;
        mPlanes = planes;
        mTaps = taps;
        mDraft = new DepthDraft(this::onDraftChanged);
        mSteps = back -> mWallpaper.recordOther(back);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mRow = new DepthEffectsRow(context);
        mRow.setActions(new DepthEffectsRow.Actions() {
            @Override public void onSwitch(boolean on) {
                switchTurned(on);
            }

            @Override public void onDownload() {
                mAgreed = true;
                startMake();
            }

            @Override public void onRetry() {
                retry();
            }
        });
        mDepthCard = new DepthCards.Depth(this);
        mClockCard = new DepthCards.Clock(this);
        wallpaper.setDepthRow(mRow);
        wallpaper.setPhotoWatcher(this);
        renderRow();
    }

    // ---- What the cards read and change -----------------------------------------------------

    @Nullable
    DepthDraft.Values values() {
        return mDraft.now();
    }

    boolean depthCut() {
        return mDepthCut;
    }

    /** The level the slider shows: the draft's, or what the depth map gives when it has none; NaN until known. */
    float shownLevel() {
        DepthDraft.Values now = mDraft.now();
        if (now == null || Float.isNaN(now.level) || now.defaultLevel()) return mDefaultLevel;
        return now.level;
    }

    boolean tappable() {
        return mTappable && mTapSession != null;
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

    /** The reset arrow: back to the subject the make found, at the level it was made with. */
    @MainThread
    void reset() {
        DepthDraft.Values now = mDraft.now();
        if (now == null) return;
        change(now.withTaps(Collections.<LayeredTaps.Tap>emptyList())
            .withLevel(mDepthCut ? DepthDraft.Values.DEFAULT_LEVEL : now.level));
    }

    // ---- Which photo ---------------------------------------------------------------------------

    private static boolean sameFile(@Nullable File a, @Nullable File b) {
        return a == null ? b == null : b != null && a.getPath().equals(b.getPath());
    }

    /** The draft's Depth effects is on, made, and for the photo the live screen shows. */
    private boolean live(@Nullable DepthDraft.Values now) {
        return now != null && now.on && !now.id.isEmpty() && sameFile(now.photo, mShown);
    }

    @MainThread
    @Override
    public void shown(@Nullable File tried) {
        if (mDraft.now() == null) return;
        mShown = tried;
        mPhotoSeq++;
        if (tried != null) {
            mHasPhoto = true;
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
    public void committed(@Nullable File photo) {
        Runnable write = mPendingWrite;
        mPendingWrite = null;
        if (write == null) return;
        if (photo == null) {
            // Done set no photo: the draft was for the one that was tried, which did not land.
            mWrites--;
            endPreview(true);
            return;
        }
        mWallpaper.queue(write);
    }

    // ---- ThingProvider ------------------------------------------------------------------------

    @Nullable
    @Override
    public Thing hitTest(float x, float y) {
        if (!live(mDraft.now())) return null;
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null) return null;
        if (backdrop.clockBoxOnScreen(mBox) && mBox.contains(Math.round(x), Math.round(y))) return clockThing();
        // While Depth effects is selected the picture is its: a tap there chooses the subject.
        if (mDepthSelected && backdrop.frameAt(x, y, mPoint)) return depthThing();
        return null;
    }

    @Override
    public void things(@NonNull List<Thing> out) {
        if (!live(mDraft.now())) return;
        out.add(depthThing());
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop != null && backdrop.clockBoxOnScreen(mBox)) out.add(clockThing());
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
        return new Thing(ThingIds.CLOCK, ThingIds.CLOCK, ThingIds.WALLPAPER,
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
                backdrop.setClockRing(clock ? EditSurfaceLook.ring(backdrop.getContext(), true,
                    backdrop.getResources().getDisplayMetrics().density * 12f) : null);
            }
        }
        if (depth != mDepthSelected) {
            mDepthSelected = depth;
            applyOutline();
        }
        if (mDepthSelected) loadFront();
    }

    @Override
    public boolean beginMove(@NonNull Thing thing, float x, float y) {
        DepthDraft.Values now = mDraft.now();
        if (now == null) return false;
        mMoving = thing;
        mDownX = x;
        mDownY = y;
        mTravelled = false;
        mStartHeight = now.clock.height;
        return ThingIds.DEPTH.equals(thing.id) || ThingIds.CLOCK.equals(thing.id);
    }

    @Override
    public void move(float x, float y) {
        Thing thing = mMoving;
        if (thing == null) return;
        if (Math.abs(x - mDownX) > mTouchSlop || Math.abs(y - mDownY) > mTouchSlop) mTravelled = true;
        if (!ThingIds.CLOCK.equals(thing.id)) return;
        DepthDraft.Values now = mDraft.now();
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (now == null || backdrop == null) return;
        // The height is a share of the home view's, not of the whole window.
        WallpaperClockScene scene = backdrop.wallpaperClock();
        float home = scene != null && scene.homeHeight() > 0f ? scene.homeHeight() : backdrop.getHeight();
        if (home <= 0f) return;
        float height = Math.max(0f, Math.min(1f, mStartHeight + (y - mDownY) / home));
        LayeredStore.Clock c = now.clock;
        mDraft.preview(now.withClock(new LayeredStore.Clock(c.on, c.face, c.size, height, c.colour, c.measured,
            c.date)));
    }

    @Override
    public void endMove(boolean canceled) {
        Thing thing = mMoving;
        mMoving = null;
        if (thing == null) return;
        if (ThingIds.CLOCK.equals(thing.id)) {
            if (canceled) mDraft.cancelDrag();
            else mDraft.settle(mSteps);
        } else if (!canceled && !mTravelled) {
            subjectTap(mDownX, mDownY);
        }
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

    @MainThread
    @Override
    public void attach(@Nullable EditJournal journal) {
        mJournal = journal;
        mVisit++;
        if (journal == null) {
            mMaker.listen(null);
            LayeredPhotoNotice.showing(mApp, null);
            endVisit();
            return;
        }
        mShown = null;
        mPhotoSeq++;
        mActiveId = LayeredPhotoWallpaper.activeId(mHost.prefs());
        mDraft.open(DepthDraft.Values.off());
        mMaker.listen(mMakerListener);
        final int visit = mVisit;
        final String active = mActiveId;
        final String resume = sResume;
        sResume = null;
        mWallpaper.queue(() -> {
            boolean hasPhoto = mWallpaper.depthPhoto() != null;
            LayeredStore.Choices choices = active.isEmpty() ? null : choicesOf(active);
            LayeredStore.Choices resumed = resume == null ? null : choicesOf(resume);
            mMain.post(() -> {
                if (visit != mVisit) return;
                mHasPhoto = hasPhoto;
                if (choices != null && choices.made) {
                    readKind(choices);
                    mDraft.open(DepthDraft.Values.of(true, active, null, choices));
                } else {
                    mActiveId = "";
                }
                if (resumed != null && resumed.made) {
                    // A make the user left finished: its Depth card, set on Done, nothing made again.
                    readKind(resumed);
                    mHasPhoto = true;
                    mMadeId = resume;
                    DepthDraft.Values now = mDraft.now();
                    if (now != null) change(DepthDraft.Values.of(true, resume, null, resumed));
                    mHost.select(ThingIds.DEPTH);
                }
                renderRow();
                notifyChanged();
            });
        });
        renderRow();
    }

    /**
     * Edit mode closes: Done writes the draft and sets the Layered photo (after the wallpaper's own
     * commit, on its worker), but only when the photo Done sets is the one the draft is for; any
     * other way out puts the live screen back as it was.
     */
    @MainThread
    @Override
    public void leaving(boolean done) {
        DepthDraft.Values now = mDraft.now();
        DepthDraft.Values saved = mDraft.saved();
        if (now == null || saved == null) return;
        boolean bound = sameFile(now.photo, mShown);
        boolean write = done && bound && (mDraft.changed() || (mMadeId != null && now.on));
        if (!write) {
            endPreview(true);
            return;
        }
        final String id = now.on ? now.id : "";
        final boolean wasOn = saved.on;
        final boolean depthCut = mDepthCut;
        final List<LayeredTaps.Tap> folderTaps = saved.on && !saved.id.isEmpty() && saved.id.equals(now.id)
            ? saved.taps : Collections.<LayeredTaps.Tap>emptyList();
        final Context app = mApp;
        Runnable job = () -> {
            boolean ok = true;
            if (!id.isEmpty()) {
                ok = writeChoices(app, id, now, folderTaps, depthCut);
                String error = ok ? LayeredPhotoWallpaper.applyNow(app, id) : "write_failed";
                if (error != null) Logger.logError(LOG_TAG, "Setting Depth effects failed: " + error);
                ok = error == null;
            } else if (wasOn) {
                LayeredPhotoWallpaper.clearNow(app);
            }
            final boolean landed = ok || wasOn;
            mMain.post(() -> {
                mWrites--;
                endPreview(!landed);
                if (landed) mHost.landed();
            });
        };
        mWrites++;
        if (mShown == null) {
            // No photo of the wallpaper's own to wait for: after its commit on the same worker.
            mWallpaper.queue(job);
        } else {
            // The tried photo this draft is for is set first; committed() says whether it was.
            mPendingWrite = job;
        }
    }

    @WorkerThread
    private boolean writeChoices(@NonNull Context app, @NonNull String id, @NonNull DepthDraft.Values now,
                                 @NonNull List<LayeredTaps.Tap> folderTaps, boolean depthCut) {
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        boolean ok = true;
        if (depthCut && !Float.isNaN(now.level)) {
            float level = levelToWrite(now, now.defaultLevel() ? mPlanes.depth(dir) : null);
            if (!Float.isNaN(level)) ok = LayeredRecut.commit(app, id, level);
        }
        if (ok && !now.taps.equals(folderTaps)) ok = LayeredTapping.commit(app, id, now.taps);
        if (ok) ok = LayeredStore.writeClock(dir, now.clock);
        if (ok) ok = LayeredStore.writeTilt(dir, now.tilt);
        if (ok) ok = LayeredStore.writeLock(dir, now.lock);
        return ok;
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
        mTapSession = null;
        mTapsLoading = false;
        mTapFailure = 0;
        mTapRunning = false;
        mDepthMap = null;
        mDepthLoading = false;
        mDefaultLevel = Float.NaN;
        mFrontSeq++;
        mOutline = null;
        mOutlineBitmap = null;
        mMaking = false;
        mRequest++;
        mMake = null;
        mMakeId = null;
        mMakeFor = null;
        mMadeId = null;
        mStartFailure = null;
        mAgreed = false;
        mMissing = -1L;
        mDepthSelected = false;
        mShown = null;
        mMoving = null;
        if (mPendingWrite == null && mWrites <= 0) endPreview(true);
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
        mWallpaper.queue(() -> {
            long missing = Math.max(0L, TaiLayeredPhoto.status(mApp).optLong("missingBytes", 0L));
            mMain.post(() -> {
                if (visit != mVisit || request != mRequest || !mMaking) return;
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
        mWallpaper.queue(() -> {
            // The tried copy can go when its step is dropped: the make reads its own copy of it.
            File own = copyForMake(mWallpaper.depthPhoto());
            Started started = own == null ? new Started(false, "", "not_found") : mMaker.start(own, null);
            mMain.post(() -> madeStarted(visit, request, own, started));
        });
    }

    @MainThread
    private void madeStarted(int visit, int request, @Nullable File own, @NonNull Started started) {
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
            mWallpaper.queue(() -> {
                LayeredStore.Choices choices = choicesOf(id);
                mMain.post(() -> adopt(visit, request, id, choices));
            });
        }
        if (make.phase != LayeredMaker.Phase.RUNNING && make.phase != LayeredMaker.Phase.DONE) dropSourceCopy();
        renderRow();
    }

    /** The make finished and its choices are read: they become the draft, shown on the live screen. */
    @MainThread
    private void adopt(int visit, int request, @NonNull String id, @Nullable LayeredStore.Choices choices) {
        // A switch that went off since, or another visit, answers nothing.
        if (visit != mVisit || request != mRequest || !mMaking || !id.equals(mMakeId)) return;
        mMaking = false;
        mMake = null;
        mMadeId = id;
        dropSourceCopy();
        if (choices != null) readKind(choices);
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
        }
    }

    private void readKind(@NonNull LayeredStore.Choices choices) {
        mDepthCut = choices.front == LayeredStore.Front.DEPTH;
        mTappable = choices.front == LayeredStore.Front.SUBJECT;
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
        // The switch stays on from the ask until the make is adopted or turned off.
        boolean on = live(now) || showsMake;
        LayeredMaking.Shown making = null;
        if (showsMake) {
            LayeredMaking.Make make = mMake;
            if (mStartFailure != null) {
                make = new LayeredMaking.Make(LayeredMaker.Phase.FAILED, "", 0, 0, mStartFailure, "", false);
            }
            making = LayeredMaking.of(make, null, true, mMissing < 0L ? 0L : mMissing, mAgreed);
        }
        mRow.show(DepthRow.of(on, mHasPhoto && now != null, making));
    }

    // ---- The live screen ----------------------------------------------------------------------

    /** A change or its undo: the live screen shows it, and the cards follow. */
    @MainThread
    private void onDraftChanged(@NonNull DepthDraft.Values now, @NonNull DepthDraft.Values was) {
        updateScreen();
        if (!now.taps.equals(was.taps)) {
            LayeredTapSession session = mTapSession;
            if (session != null && !session.draft().taps().equals(now.taps)) session.draft().restore(now.taps);
            combine();
        }
        if (Float.compare(now.level, was.level) != 0 || !now.id.equals(was.id)) cutFront();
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
            if (mPreviewId != null) endPreview(true);
            return;
        }
        String id = live(now) ? now.id : "";
        boolean tilt = live(now) && now.tilt;
        boolean changed = !id.equals(mPreviewId);
        mPreviewId = id;
        layered.setPreviewLoaded(this::previewLoaded);
        layered.setPreview(id, tilt);
        if (changed) mHost.syncLayered();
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

    /** Loads what the front is drawn from, once per visit, off the main thread. */
    @MainThread
    private void loadFront() {
        if (mDepthCut) loadDepth();
        else loadTaps();
    }

    @MainThread
    private void loadTaps() {
        DepthDraft.Values now = mDraft.now();
        String id = now == null ? "" : now.id;
        if (mTapSession != null || mTapsLoading || id.isEmpty() || !mTappable) return;
        mTapsLoading = true;
        final int visit = mVisit;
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
                if (visit != mVisit) return;
                mTapsLoading = false;
                if (read == null || read.autoPlane == null || read.objects == null) return;
                DepthDraft.Values current = mDraft.now();
                List<LayeredTaps.Tap> saved = read.savedTaps == null
                    ? Collections.<LayeredTaps.Tap>emptyList() : read.savedTaps;
                LayeredTapDraft draft = new LayeredTapDraft(saved, current != null ? current.taps : saved, 0);
                mTapSession = new LayeredTapSession(read.autoPlane, read.autoWidth, read.autoHeight,
                    read.objects, draft);
                combine();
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
        final int visit = mVisit;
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
                if (visit != mVisit) return;
                mDepthLoading = false;
                if (read == null) return;
                mDepthMap = read;
                mDefaultLevel = level;
                cutFront();
                mDepthCard.refresh();
            });
        });
    }

    /** The front of a depth cut at the draft's level, as an outline; the newest ask wins. */
    @MainThread
    private void cutFront() {
        final LayeredPhotoActivity.Gray depth = mDepthMap;
        DepthDraft.Values now = mDraft.now();
        if (depth == null || now == null || !mDepthCut) return;
        float wanted = now.level;
        final float level = Float.isNaN(wanted) || now.defaultLevel() ? mDefaultLevel : wanted;
        if (Float.isNaN(level)) return;
        final int seq = ++mFrontSeq;
        final int visit = mVisit;
        mTaps.execute(() -> {
            if (seq != mFrontSeq) return;
            byte[] front = LayeredRecut.cut(depth.pixels, depth.width, depth.height, level);
            Edge outline = outlineOf(front, depth.width, depth.height);
            mMain.post(() -> {
                if (visit != mVisit || seq != mFrontSeq) return;
                showOutline(outline);
            });
        });
    }

    /** The front from the automatic subject and the taps, so the next tap knows add from remove. */
    @MainThread
    private void combine() {
        LayeredTapSession session = mTapSession;
        if (session == null) return;
        LayeredTapSession.Plan plan = session.plan();
        final int seq = ++mFrontSeq;
        final int visit = mVisit;
        final int w = session.width();
        final int h = session.height();
        mTaps.execute(() -> {
            byte[] plane = plan.make();
            Edge outline = outlineOf(plane, w, h);
            mMain.post(() -> {
                if (visit != mVisit || session != mTapSession) return;
                session.shown(plane);
                if (seq == mFrontSeq) showOutline(outline);
            });
        });
    }

    /** The line round {@code front}; null when nothing is in front. */
    @Nullable
    private static Edge outlineOf(@NonNull byte[] front, int width, int height) {
        byte[] edge = SubjectOutline.edgeOf(front, width, height);
        return SubjectOutline.any(edge) ? new Edge(edge, width, height) : null;
    }

    @MainThread
    private void showOutline(@Nullable Edge outline) {
        // The old picture is not recycled: the view may still draw it for a frame.
        mOutline = outline;
        mOutlineBitmap = null;
        mOutlineFailed = false;
        applyOutline();
    }

    /** The picture of {@link #mOutline}; null when there is none or it could not be made. */
    @Nullable
    private Bitmap outlineBitmap() {
        Edge edge = mOutline;
        if (edge == null || mOutlineFailed) return null;
        if (mOutlineBitmap == null) {
            try {
                Bitmap bitmap = Bitmap.createBitmap(edge.width, edge.height, Bitmap.Config.ALPHA_8);
                bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(edge.pixels));
                mOutlineBitmap = bitmap;
            } catch (RuntimeException | OutOfMemoryError e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Drawing the subject's outline failed", e);
                mOutlineFailed = true;
            }
        }
        return mOutlineBitmap;
    }

    /** The subject's outline is on the live screen while Depth effects is selected and its photo shows. */
    @MainThread
    private void applyOutline() {
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null) return;
        LayeredPhotoWallpaper layered = mHost.layered();
        LayeredPhotoPictures.Placement placement = layered == null ? null : layered.placement();
        if (mOutline == null || !mDepthSelected || !live(mDraft.now()) || placement == null) {
            backdrop.setSubjectOutline(null, null, 0);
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
                if (next != null) runTap(id, session, session.start(next.x, next.y));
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
