package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.journal.EditJournal;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingProvider;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Edit mode's wallpaper: a picked photo is tried on the live screen ({@link PendingWallpaper}),
 * goes into the one Undo journal as a step ({@link WallpaperSteps}), and reaches the phone once, on
 * Done ({@link #leaving}). Revert, Back and any other way out put the committed picture back.
 *
 * <p>The engine is the process's one (a recreated activity keeps a live preview); its calls block,
 * so they run in order on one worker thread, and the screen is told to re-read its picture
 * ({@link Refresh}) on the main thread after each. {@link #recoverOnce} settles a preview a dead
 * process left, once per process start.</p>
 *
 * <p>How the rules hold:
 * <ul>
 * <li>Each tried photo is a copy of its own in {@link Env#candidateDir}, so the picker clearing
 * its pending files never takes a picture Undo or Done still needs; a copy goes when the engine
 * lets go of its candidate, and every one when the visit ends.</li>
 * <li>Where the photo goes is decided on Done, not when it was tried: the Lock slot then follows
 * Home only if it still does, and a launcher-only pick (named in its copy) is set for the
 * launcher alone.</li>
 * <li>Each request belongs to the visit it was made in ({@code mVisit}); a request whose visit
 * ended before it reached the worker does nothing.</li>
 * <li>A photo's Undo is confirmed by the worker before its step goes, and undoes only the candidate
 * its step showed; after every worker step the photo steps are made the engine's chain again
 * ({@link WallpaperSteps#syncPhotos}), so Undo always matches the screen. Revert puts the committed
 * picture back whatever steps are left.</li>
 * <li>A running video or shader scene ends only when a photo is set on Done.</li>
 * <li>The engine hears this visit's listener only while the visit is open.</li>
 * <li>Done plans where the photo goes inside the commit's own transaction, and a commit that set
 * nothing (a newer scene replaced the preview) ends no scene.</li>
 * <li>An activity torn down mid-visit ({@link #release}) puts back the preview it made; should
 * that fail, the engine keeps only a detached token as the preview's owner (never the activity),
 * and the next visit puts it back before anything else, so no later Done can set it.</li>
 * <li>A pick asked for before Done (a thumbnail, a returned photo, a crop's cut) is tried before
 * Done's commit and set by it; one asked for after a visit ended does nothing.</li>
 * <li>The last choice wins: Done sets the newest of a tried photo and the card's video, shader
 * or Back to Photo ({@link Motion}), and only that one reaches the phone.</li>
 * <li>The copy Done set stays on disk until the watcher has heard of it, whatever other
 * previews run meanwhile.</li>
 * <li>Another provider's part of Done ({@link DoneWrite}, Depth effects' layers) is taken on Done
 * and runs in the same commit job, right after the photo is set or kept; the watcher hears the
 * outcome afterwards only to end its preview.</li>
 * </ul></p>
 */
public final class EditWallpaper implements ThingProvider {

    private static final String LOG_TAG = "EditWallpaper";

    /** Re-reads the picture after the exact copy changed, as a landed managed file does. */
    public interface Refresh {
        @MainThread void wallpaperChanged();
    }

    /** Hears which photo the live screen shows and how a visit ended. Main thread. */
    public interface PhotoWatcher {
        /** The live screen now shows {@code tried} (a tried copy), or the committed picture when null. */
        void shown(@Nullable File tried);

        /**
         * How a visit ended, on every Done and Back, after its commit job (and the Done writes in
         * it) ran. A {@link Outcome#photo} is the tried copy, deleted after this call returns; the
         * photo's kept original is {@link PhotoOriginals#current}. Only for ending a preview: the
         * writes have already run. An instance released before it came passes it to the newest one's
         * watcher.
         */
        void committed(@NonNull Outcome outcome);
    }

    /**
     * A part of Done another provider owns (Depth effects' layers): it runs in Done's own commit
     * job on the wallpaper's worker, right after the photo was set or kept, so nothing about it
     * waits for the main thread, the visit or the activity. Holds plain data, never a view or an
     * activity.
     */
    public interface DoneWrite {
        /**
         * Writes, when {@code outcome} is the one it is for; true when it changed Home. Worker; a
         * failure is logged and leaves Home's photo as set.
         */
        @WorkerThread boolean runIf(@NonNull Outcome outcome);

        /**
         * The job is over, whatever became of the write (it ran, did not apply, threw, or the job
         * failed before it): the last thing Done does, on the main thread, after the refresh. For
         * what a write leaves up until then (Depth effects' preview). Must not throw.
         */
        @MainThread default void finished(@NonNull Outcome outcome) {
        }
    }

    /** A provider with a part in Done. */
    public interface DoneParticipant {
        /** Done was pressed: its write, or null when there is nothing to write. Main thread, before the commit job is posted. */
        @MainThread @Nullable DoneWrite doneWrite();

        /**
         * The Revert button: what this provider held when edit mode opened comes back, as one step
         * recorded like any other; nothing when it holds that already.
         */
        @MainThread default void putOpeningBack() {
        }
    }

    /** What a Done or Back left on Home. */
    public static final class Outcome {
        public enum Kind {
            /** Done set {@link Outcome#photo} on Home. */
            SET,
            /** The committed picture stays and nothing else won (also every Back). */
            KEPT,
            /** A video or shader chosen last won. */
            MOTION,
            /** Setting the photo failed; the phone keeps its wallpaper. */
            FAILED,
            /** The preview was another visit's or another app's: Done set nothing. */
            NOT_OURS
        }

        @NonNull public final Kind kind;
        /** The photo set; non-null only for {@link Kind#SET}. */
        @Nullable public final File photo;
        /** How many Done writes this Done carried, and how many of them changed Home (counts only: no write data is pinned). */
        private final int mCarried;
        private final int mWrote;

        private Outcome(@NonNull Kind kind, @Nullable File photo, int carried, int wrote) {
            this.kind = kind;
            this.photo = photo;
            mCarried = carried;
            mWrote = wrote;
        }

        public static Outcome set(@NonNull File photo) {
            return new Outcome(Kind.SET, photo, 0, 0);
        }

        public static Outcome of(@NonNull Kind kind) {
            return new Outcome(kind, null, 0, 0);
        }

        /** This outcome once {@code carried} ran against it, {@code wrote} being those that changed Home. */
        @NonNull
        Outcome after(@NonNull List<DoneWrite> carried, @NonNull List<DoneWrite> wrote) {
            return new Outcome(kind, photo, carried.size(), wrote.size());
        }

        /** How many writes this Done carried. */
        public int carriedCount() {
            return mCarried;
        }

        /** Whether any write of this Done changed Home. */
        public boolean wroteAny() {
            return mWrote > 0;
        }
    }

    /** What a visit needs from the process; the Android one in the app, a fake in tests. */
    interface Env {
        /** Runs {@code task} on the one wallpaper worker, in order. */
        void onWorker(@NonNull Runnable task);

        /** Runs {@code task} on the main thread. */
        void onMain(@NonNull Runnable task);

        /** The current managed photo's kept original (Depth effects' source); null when none. Worker. */
        @Nullable @WorkerThread default File keptOriginal() {
            return null;
        }

        /** {@link PhotoOriginals#identity} of the kept original; empty when none. Worker. */
        @NonNull @WorkerThread default String keptIdentity() {
            return "";
        }

        /** Where the tried photos' own copies live. */
        @NonNull File candidateDir();

        /** The stored slots as the plan reads them, now. Worker. */
        @NonNull @WorkerThread WallpaperSlotPlan.Inputs inputs();

        /** A photo was set on Home: a running video or shader scene ends. Main thread. */
        @MainThread void photoChosen();

        /** {@link PendingWallpaper#recoverAfterProcessDeath} on the app's files. Worker. */
        @WorkerThread boolean recoverAfterProcessDeath();

        /** Sets {@code choice} on the phone's lock screen, as the picker's Lock card does; {@code cb} on the main thread. */
        @MainThread default void setLock(@NonNull WallpaperSlots.Choice choice, @NonNull WallpaperSlots.Callback cb) {
            cb.onDone(false, "no_lock_slot");
        }
    }

    /**
     * The Wallpaper card's side of a visit: a previewed video, shader or Back to Photo, and a crop
     * still up when edit mode closes. Main thread.
     */
    public interface Motion {
        /** Edit mode is closing: on Done ({@code done}) a crop still up is cut first, else dropped. */
        default void beforeLeaving(boolean done) {
        }

        /** Whether a previewed video, shader or Back to Photo waits for Done. */
        boolean pending();

        /** Done, with it as the last choice: it goes to the phone. {@code over} runs once it has, or could not. */
        void commit(@NonNull Runnable over);

        /**
         * The live screen now shows {@code tried} (a tried copy), or the committed picture when
         * null: a crop that is up frames that picture from now on.
         */
        default void shown(@Nullable File tried) {
        }
    }

    /**
     * The card's scene hears the visit's photo tries: a photo tried after a video or shader stops
     * its preview, and Undo of the photo brings it back. Main thread.
     */
    public interface PhotoTries {
        /** {@code photo} is now on the live screen as a try. */
        void tried(@NonNull File photo);

        /** The try that showed {@code photo} is gone (undone, reverted or dropped). */
        void gone(@NonNull File photo);

        /**
         * The Revert button: the scene the visit opened with plays again, as one step recorded like
         * any other; nothing when it plays already.
         */
        default void putOpeningBack() {
        }

        /** The saved shaders {@code ids} were put back: the pages that show them follow. */
        default void shadersChanged(@NonNull Collection<String> ids) {
        }

        /** Done was pressed, whatever wins it: what the scene's page wrote during the visit stays. */
        default void done() {
        }
    }

    /** A picture made on the wallpaper's worker (a crop's cut), written to {@code out}; true when written. */
    public interface Cut {
        @WorkerThread boolean render(@NonNull File out);
    }

    /** A copy for the launcher alone starts with this; one for the phone with {@link #PHONE}. */
    private static final String APP_ONLY = "a-";
    private static final String PHONE = "p-";
    /** A Lock photo's own copy starts with this; it stays pinned while a visit holds it. */
    private static final String LOCK = "l-";
    private static final AtomicLong COPY_SEQ = new AtomicLong();

    /**
     * A visit carried over a rebuild of the window ({@link #park}): the owner of its preview and
     * its Lock tries, for the rebuilt window's instance to take back on its first attach.
     */
    private static final class Parked {
        @NonNull final VisitToken token;
        @NonNull final List<WallpaperSlots.Choice> locks;

        Parked(@NonNull VisitToken token, @NonNull List<WallpaperSlots.Choice> locks) {
            this.token = token;
            this.locks = locks;
        }
    }

    /** The visit parked over a rebuild; taken by the next attach (main thread). */
    @Nullable private static Parked sParked;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "edit-wallpaper");
        t.setDaemon(true);
        return t;
    });
    @Nullable private static PendingWallpaper sEngine;
    private static boolean sRecovered;
    /** The newest activity's instance: told to re-read the picture an older one's teardown put back. */
    @Nullable private static volatile EditWallpaper sNewest;
    /** Copies Done set that the watcher has not heard of yet: no prune takes them (any instance's). */
    private static final Set<String> sPinned = java.util.Collections.synchronizedSet(new HashSet<>());
    /** No visit's commit is waiting on the worker. */
    private static final int NO_VISIT = Integer.MIN_VALUE;

    @NonNull private final PendingWallpaper mEngine;
    @NonNull private final Env mEnv;
    @NonNull private final Refresh mRefresh;
    @NonNull private final WallpaperSteps mSteps = new WallpaperSteps();
    /** The visit's number: written on the main thread, read on the worker to drop a late request. */
    private volatile int mVisit;
    /**
     * The visit Done closed while its commit waits on the worker: requests of that visit queued
     * ahead of the commit are still tried, and the commit sets them.
     */
    private volatile int mCommitVisit = NO_VISIT;
    /** Who made the engine's candidates: one visit of one instance; it holds no part of either. */
    private static final class VisitToken {
        @NonNull final Object instance;

        VisitToken(@NonNull Object instance) {
            this.instance = instance;
        }
    }

    /** This instance, as its visits' tokens name it (not the instance itself). */
    @NonNull private final Object mInstance = new Object();
    /**
     * Who the engine's candidates of this visit belong to: a token, not this instance, so a
     * preview a failed teardown leaves never holds the activity. New for every visit, so a preview
     * an earlier visit could not put back is never this one's to set.
     */
    @NonNull private volatile VisitToken mVisitToken = new VisitToken(mInstance);
    /** Sequence numbers of the photo picks asked for and not answered yet (main thread). */
    private final List<Long> mPicksInFlight = new java.util.ArrayList<>();
    /** Reverts waiting for the worker: until they land, the steps are not the engine's chain (main thread). */
    private int mPuttingBack;
    /** The last request number handed out, to picks and to recorded motion steps alike (main thread). */
    private long mRequestSeq;
    /** The number of the newest recorded motion step: a pick in flight above it is the newer choice (main thread). */
    private long mMotionSeq;
    @Nullable private Motion mMotion;
    @Nullable private PhotoTries mPhotoTries;
    /** The tried photos {@link #mPhotoTries} was told of, oldest first (main thread). */
    private final List<File> mTold = new ArrayList<>();
    /** The engine's candidates as the last worker step told of them, oldest first (main thread). */
    @NonNull private List<File> mChain = Collections.emptyList();
    /** The Lock choices tried in this visit, oldest first (main thread): Done sets the newest, after Home. */
    private final List<WallpaperSlots.Choice> mLockTries = new ArrayList<>();
    /** A journal is attached (main thread). */
    private boolean mOpen;
    @Nullable private EditJournal mJournal;
    /** A photo's Undo is on the worker; another waits for it (main thread). */
    private boolean mUndoing;
    /** A preview's success is being reported to the picker (main thread). */
    private boolean mReportingPreview;
    @Nullable private Runnable mChanged;
    @Nullable private PhotoWatcher mWatcher;
    /** Who hands Done a write of their own (main thread). */
    @NonNull private final List<DoneParticipant> mParticipants = new ArrayList<>();

    private final PendingWallpaper.Listener mListener = new PendingWallpaper.Listener() {
        @Override public void onStep(@NonNull PendingWallpaper.Step step) {
            // The steps are recorded where the pick is made; undo and redo are the journal's.
        }

        // A candidate dropped for the bound loses its step when the show's chain is synced.

        @Override public void onAbandoned() {
            int visit = mVisit;
            mEnv.onMain(() -> {
                if (visit == mVisit) {
                    mSteps.abandoned();
                    syncTold(Collections.<File>emptyList());
                }
                changed();
                // The newer set is the committed picture now.
                watchShown(null);
            });
        }
    };

    public EditWallpaper(@NonNull Context context, @NonNull Refresh refresh) {
        this(processEngine(context.getApplicationContext()), new AndroidEnv(context.getApplicationContext()), refresh);
    }

    EditWallpaper(@NonNull PendingWallpaper engine, @NonNull Env env, @NonNull Refresh refresh) {
        mEngine = engine;
        mEnv = env;
        mRefresh = refresh;
        mSteps.setPhotoRevert(this::revertPhotos);
        mSteps.setOpeningBack(this::putOpeningBack);
        sNewest = this;
    }

    /** Runs {@code task} on the one wallpaper worker, after everything asked of it before. */
    static void onWorker(@NonNull Runnable task) {
        WORKER.execute(task);
    }

    @VisibleForTesting
    static void setProcessEngineForTest(@Nullable PendingWallpaper engine) {
        synchronized (EditWallpaper.class) {
            sEngine = engine;
        }
    }

    @NonNull
    static PendingWallpaper processEngine(@NonNull Context app) {
        synchronized (EditWallpaper.class) {
            if (sEngine == null) sEngine = new PendingWallpaper(new PendingWallpaperPort(app));
            return sEngine;
        }
    }

    /**
     * Settles what a dead process left (see {@link PendingWallpaper#recoverAfterProcessDeath}) and
     * its tried photos' copies; once per process.
     */
    @MainThread
    public void recoverOnce() {
        synchronized (EditWallpaper.class) {
            if (sRecovered) return;
            sRecovered = true;
        }
        mEnv.onWorker(() -> {
            boolean settled;
            try {
                settled = mEnv.recoverAfterProcessDeath();
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Settling the pending wallpaper failed", e);
                return;
            }
            pruneCopies();
            if (settled) mEnv.onMain(mRefresh::wallpaperChanged);
        });
    }

    /** The wallpaper thing itself is edit mode's own; this provider only carries its picture's steps. */
    @Nullable @Override public Thing hitTest(float x, float y) {
        return null;
    }

    @Override public void things(@NonNull List<Thing> out) {
    }

    @Override public void listen(@Nullable Runnable changed) {
        mChanged = changed;
    }

    /** Joins edit mode's journal when it opens (a visit begins); null when it closes. */
    @MainThread
    @Override public void attach(@Nullable EditJournal journal) {
        if (journal == mJournal) return;
        if (journal == null) {
            endVisit();
            return;
        }
        // A visit carried over a rebuild of the window continues here: its preview and Lock tries
        // are this visit's (the first attach after the park takes them, whoever parked them).
        final Parked parked = sParked;
        sParked = null;
        mJournal = journal;
        mOpen = true;
        mVisit++;
        mUndoing = false;
        mPicksInFlight.clear();
        mPuttingBack = 0;
        mMotionSeq = mRequestSeq;
        mTold.clear();
        mChain = Collections.emptyList();
        mVisitToken = new VisitToken(mInstance);
        mSteps.attach(journal);
        if (parked != null) {
            for (WallpaperSlots.Choice lock : parked.locks) recordLock(lock);
        }
        // Not on the engine's monitor: a set running on the worker does not hold this up.
        mEngine.setListener(mListener);
        if (parked == null) VisitShaders.end().letGo();
        else for (VisitShaders.Change each : VisitShaders.current().rebuilt()) recordShaders(Collections.singletonList(each));
        VisitShaders.current().setOnItsWay(mSteps::onItsWay);
        settleForeign(parked == null ? null : parked.token);
    }

    /**
     * Edit mode is carried over a rebuild of the window ({@code EditModeController.carry}): the
     * preview this visit made and its Lock tries stay for the rebuilt window's visit, so neither
     * this visit's leaving nor the activity's teardown puts them back. Resuming instead
     * ({@link #unpark}) cancels it.
     */
    @MainThread
    @Override public void park() {
        // Lock tries a Revert put away are not carried: the rebuilt window could only try them again.
        sParked = mOpen ? new Parked(mVisitToken, newestLock() == null
            ? Collections.<WallpaperSlots.Choice>emptyList() : new ArrayList<>(mLockTries)) : null;
    }

    /**
     * The window that parked this visit came back without being rebuilt (the activity resumed):
     * the visit is its own again, and its way out puts the preview back as usual.
     */
    @MainThread
    public void unpark() {
        Parked parked = sParked;
        if (parked != null && parked.token.instance == mInstance) sParked = null;
    }

    /** Whether this instance's visit is parked for a rebuilt window. */
    private boolean parkedHere() {
        Parked parked = sParked;
        return parked != null && parked.token == mVisitToken;
    }

    /**
     * A preview an earlier activity's teardown could not put back goes back now, before this
     * visit tries anything, so this visit's Done can never set it. One made by {@code adopt}, the
     * visit parked over a rebuild, is this visit's: it stays, with its photo steps.
     */
    private void settleForeign(@Nullable final VisitToken adopt) {
        final VisitToken token = mVisitToken;
        final int visit = mVisit;
        mEnv.onWorker(() -> {
            Object owner = mEngine.owner();
            if (owner == null || owner == token) return;
            // A visit whose Revert put the committed picture back has nothing to carry on with.
            if (owner == adopt && mEngine.candidate() != null) {
                mEngine.setOwner(token);
                final List<File> chain = mEngine.shownChain();
                final File now = mEngine.candidate();
                mEnv.onMain(() -> {
                    if (visit == mVisit) syncSteps(chain);
                    changed();
                    mRefresh.wallpaperChanged();
                    watchShown(now);
                });
                return;
            }
            boolean wasPending = mEngine.isPending();
            if (!mEngine.discard()) Logger.logError(LOG_TAG, "Putting an earlier visit's wallpaper back failed");
            if (mEngine.candidateFiles().isEmpty()) mEngine.setOwner(null);
            pruneCopies();
            if (!wasPending) return;
            File now = mEngine.candidate();
            mEnv.onMain(() -> {
                mRefresh.wallpaperChanged();
                watchShown(now);
            });
        });
    }

    /** The Wallpaper card's part of each visit (null takes it away). */
    @MainThread
    public void setMotion(@Nullable Motion motion) {
        mMotion = motion;
    }

    /** The Wallpaper card's scene hears each photo try and its end; null stops it. */
    @MainThread
    public void setPhotoTries(@Nullable PhotoTries tries) {
        mPhotoTries = tries;
        mTold.clear();
    }

    /** Hears what the live screen shows and how a visit ended (Depth effects); null stops it. */
    @MainThread
    public void setPhotoWatcher(@Nullable PhotoWatcher watcher) {
        mWatcher = watcher;
    }

    /** {@code participant} hands each Done a write of its own ({@link DoneParticipant}). */
    @MainThread
    public void addDoneParticipant(@NonNull DoneParticipant participant) {
        if (!mParticipants.contains(participant)) mParticipants.add(participant);
    }

    /** Done's writes, asked of every participant now; a participant that fails hands none. */
    @MainThread
    @NonNull
    private List<DoneWrite> collectWrites() {
        if (mParticipants.isEmpty()) return Collections.emptyList();
        List<DoneWrite> writes = new ArrayList<>(mParticipants.size());
        for (DoneParticipant participant : mParticipants) {
            try {
                DoneWrite write = participant.doneWrite();
                if (write != null) writes.add(write);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Collecting a Done write failed", e);
            }
        }
        return writes;
    }

    /** Runs Done's writes against {@code outcome}, in the commit job; the outcome they leave. */
    @WorkerThread
    @NonNull
    private static Outcome runWrites(@NonNull List<DoneWrite> writes, @NonNull Outcome outcome) {
        if (writes.isEmpty()) return outcome;
        List<DoneWrite> wrote = new ArrayList<>(writes.size());
        for (DoneWrite write : writes) {
            try {
                if (write.runIf(outcome)) wrote.add(write);
            } catch (Throwable e) {
                // Home keeps the photo as set; the write's own changes may be partial.
                Logger.logStackTraceWithMessage(LOG_TAG, "A Done write failed", e);
            }
        }
        return outcome.after(writes, wrote);
    }

    /**
     * The activity is going: its visit ends here, and the engine lets go of it. A preview this
     * instance made is put back and its copies deleted, so nothing is left for a later Done to set;
     * one a newer activity made is left alone.
     */
    @MainThread
    public void release() {
        // Parked over a rebuild: the rebuilt window's visit takes the preview, so nothing goes back.
        final boolean parked = parkedHere(), open = mOpen;
        endVisit();
        if (open && !parked) VisitShaders.end().letGo();
        // A Done already posted keeps its writes: they run in its commit job whatever happens here.
        mWatcher = null;
        mParticipants.clear();
        mChanged = null;
        if (sNewest == this) sNewest = null;
        mMotion = null;
        final Object instance = mInstance;
        final PendingWallpaper engine = mEngine;
        final Env env = mEnv;
        if (parked) return;
        // Holds no reference to this instance: should the put-back fail, the engine keeps only the
        // token, and the next visit settles it (settleForeign).
        env.onWorker(() -> {
            Object owner = engine.owner();
            if (!(owner instanceof VisitToken) || ((VisitToken) owner).instance != instance) return;
            boolean wasPending = engine.isPending();
            if (!engine.discard()) Logger.logError(LOG_TAG, "Putting the wallpaper back failed");
            if (engine.candidateFiles().isEmpty()) engine.setOwner(null);
            pruneCopies(engine, env);
            if (!wasPending) return;
            env.onMain(() -> {
                EditWallpaper newest = sNewest;
                if (newest != null) newest.mRefresh.wallpaperChanged();
            });
        });
    }

    private void endVisit() {
        // Lock tries a parked visit carries stay pinned for the rebuilt window's.
        dropLockTries(parkedHere() ? new ArrayList<>(mLockTries) : Collections.<WallpaperSlots.Choice>emptyList());
        mVisit++;
        mOpen = false;
        mJournal = null;
        mUndoing = false;
        mSteps.attach(null);
        mSteps.clear();
        mTold.clear();
        mChain = Collections.emptyList();
        mEngine.clearListener(mListener);
    }

    // ---------------------------------------------------------------- the Lock tries

    /**
     * A Lock choice tried, or none again (null, Revert's): one step, whose Undo takes it back off
     * the visit's tries.
     */
    @MainThread
    private void recordLock(@Nullable final WallpaperSlots.Choice lock) {
        mLockTries.add(lock);
        mSteps.record(WallpaperSteps.Kind.OTHER, () -> {
            int at = mLockTries.lastIndexOf(lock);
            if (at < 0) return false;
            mLockTries.remove(at);
            unpinLock(lock);
            changed();
            return true;
        });
    }

    /** Lets go of every Lock try but those in {@code keep}, their copies with them. */
    @MainThread
    private void dropLockTries(@NonNull List<WallpaperSlots.Choice> keep) {
        for (WallpaperSlots.Choice lock : mLockTries) {
            if (!keep.contains(lock)) unpinLock(lock);
        }
        mLockTries.clear();
    }

    /** A Lock photo's own copy is no longer held: it goes with the next prune. */
    private void unpinLock(@Nullable WallpaperSlots.Choice lock) {
        final File copy = lock == null ? null : lock.photoFile;
        if (copy == null || !copy.getName().startsWith(LOCK)) return;
        mEnv.onWorker(() -> {
            sPinned.remove(copy.getAbsolutePath());
            pruneCopies();
        });
    }

    /** The newest Lock try, or null when the visit tried none. */
    @Nullable
    private WallpaperSlots.Choice newestLock() {
        return mLockTries.isEmpty() ? null : mLockTries.get(mLockTries.size() - 1);
    }

    /**
     * Edit mode is closing: Done sets the last choice, the tried photo or the card's video, shader
     * or Back to Photo ({@link Motion}); any other way out puts the committed picture back. Either
     * way every tried copy goes, also those only redo could reach. A pick asked for before Done is
     * tried first and set; a preview another visit left is put back, never set.
     */
    @MainThread
    @Override public void leaving(boolean done) {
        final Motion motion = mMotion;
        // A crop still up is cut now, so its picture is the newest pick Done sets.
        if (motion != null) motion.beforeLeaving(done);
        if (done && mPhotoTries != null) mPhotoTries.done();
        final boolean motionWins = done && motion != null && !photoIsLast() && motion.pending();
        final boolean commit = done && !motionWins;
        final boolean motionWon = motionWins;
        final int closing = mVisit;
        final VisitToken token = mVisitToken;
        // Done's other writes are taken now and ride the commit job below: they never wait for the
        // main thread, this visit or this activity.
        final List<DoneWrite> writes = done ? collectWrites() : Collections.<DoneWrite>emptyList();
        // A leaving for a rebuild of the window keeps the preview for the rebuilt window's visit.
        final boolean keep = !done && parkedHere();
        // Done sets the newest Lock try after Home; its copy stays pinned until that set answers.
        final WallpaperSlots.Choice lock = done ? newestLock() : null;
        if (lock != null) mLockTries.remove(mLockTries.size() - 1);
        final VisitShaders shaders = keep ? VisitShaders.current() : VisitShaders.end();
        endVisit();
        if (commit) mCommitVisit = closing;
        mEnv.onWorker(() -> {
            if (mCommitVisit == closing) mCommitVisit = NO_VISIT;
            // Whatever happens below, the job ends by telling the main thread (finish): the outcome
            // is heard, the refresh calls run and every write is told it is over.
            boolean wasPending = false;
            File now = null;
            File committed = null;
            // The writes have not run: nothing carried until runWrites says so.
            Outcome result = Outcome.of(Outcome.Kind.FAILED);
            try {
                wasPending = mEngine.isPending();
                Object owner = mEngine.owner();
                // A preview an earlier visit left is not this Done's to set.
                boolean ours = owner == null || owner == token;
                File set = null;
                boolean failed = false;
                if (commit && ours) {
                    PendingWallpaper.Committed outcome = mEngine.commitShown(this::doneFlags);
                    set = outcome.photo;
                    // The set landed: heard and pinned whatever the clean-up below does.
                    committed = set;
                    if (committed != null) sPinned.add(committed.getAbsolutePath());
                    failed = outcome.error != null;
                    if (outcome.error != null) {
                        // The phone keeps its wallpaper; the screen goes back to it (below).
                        Logger.logError(LOG_TAG, "Setting the wallpaper failed: " + outcome.error);
                    }
                }
                // Back, a failed set, a video or shader chosen last, or nothing left to set: the
                // committed picture shows and the candidates (redo's too) go.
                if (set == null && !keep && !mEngine.discard()) Logger.logError(LOG_TAG, "Putting the wallpaper back failed");
                now = mEngine.candidate();
                if (mEngine.candidateFiles().isEmpty()) mEngine.setOwner(null);
                result = runWrites(writes, committed != null ? Outcome.set(committed)
                    : Outcome.of(motionWon ? Outcome.Kind.MOTION
                        : commit && !ours ? Outcome.Kind.NOT_OURS
                        : failed ? Outcome.Kind.FAILED : Outcome.Kind.KEPT));
                pruneCopies();
            } catch (Throwable t) {
                Logger.logStackTraceWithMessage(LOG_TAG, "The commit job failed", t);
                // A set that went through is still the phone's photo; the rest reads as failed.
                if (committed != null && result.kind != Outcome.Kind.SET) result = Outcome.set(committed);
            }
            finish(done, writes, wasPending, committed, now, result);
            if (lock != null) mEnv.onMain(() -> setLock(lock));
            // What was deleted goes once the wallpaper after it stands: it may have been the one before.
            if (commit) mEnv.onMain(shaders::keep);
        });
        if (motionWins) motion.commit(shaders::keep);
        else if (!done && !keep) shaders.letGo();
    }

    /** The Revert button's part for the saved shaders: each as the visit found it, one step for all of them. */
    @MainThread
    private void putShadersBack() {
        List<VisitShaders.Change> changes = VisitShaders.current().putOpeningBack();
        if (changes.isEmpty()) return;
        recordShaders(changes);
        tellShaders(changes);
    }

    private void tellShaders(@NonNull List<VisitShaders.Change> changes) {
        if (mPhotoTries == null) return;
        List<String> ids = new ArrayList<>();
        for (VisitShaders.Change each : changes) ids.add(each.id);
        mPhotoTries.shadersChanged(ids);
    }

    private void recordShaders(@NonNull List<VisitShaders.Change> changes) {
        final VisitShaders visit = VisitShaders.current();
        mSteps.record(WallpaperSteps.Kind.OTHER, () -> {
            for (int i = changes.size() - 1; i >= 0; i--) visit.undo(changes.get(i));
            tellShaders(changes);
            return true;
        });
    }

    /**
     * Done's Lock part: the newest Lock try goes to the lock screen, after Home's set (a Same as
     * Home then copies the picture Home now has). Its copy goes once the set answers.
     */
    @MainThread
    private void setLock(@NonNull final WallpaperSlots.Choice lock) {
        try {
            mEnv.setLock(lock, (ok, error) -> {
                if (!ok) Logger.logError(LOG_TAG, "Setting the lock screen failed: " + error);
                unpinLock(lock);
            });
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Setting the lock screen failed", e);
            unpinLock(lock);
        }
    }

    /**
     * The end of every commit job, posted to the main thread whatever the job did: the watcher
     * hears the outcome first (a card's own state), then Home is refreshed, and last every write
     * is told the job is over, so a preview a write left up always ends here, once, even if a
     * refresh throws.
     */
    @WorkerThread
    private void finish(final boolean done, @NonNull final List<DoneWrite> writes, final boolean wasPending,
                        @Nullable final File committed, @Nullable final File now, @NonNull final Outcome result) {
        final boolean changed = wasPending || committed != null;
        mEnv.onMain(() -> {
            try {
                // What the screen shows, then the outcome: both before the refresh calls below, which
                // cannot keep them from being heard.
                if (!done) {
                    watchShown(now);
                } else if (committed == null && wasPending) {
                    watchShown(now);
                }
                PhotoWatcher watcher = mWatcher;
                if (watcher == null) {
                    EditWallpaper newest = sNewest;
                    if (newest != null && newest != this) watcher = newest.mWatcher;
                }
                if (watcher != null) {
                    try {
                        watcher.committed(result);
                    } catch (Throwable t) {
                        Logger.logStackTraceWithMessage(LOG_TAG, "The watcher failed hearing the outcome", t);
                    }
                }
                if (changed) mRefresh.wallpaperChanged();
                // Only a photo that was set ends a running scene.
                if (committed != null) mEnv.photoChosen();
            } catch (Throwable t) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Refreshing after Done failed", t);
            } finally {
                for (DoneWrite write : writes) {
                    try {
                        write.finished(result);
                    } catch (Throwable t) {
                        Logger.logStackTraceWithMessage(LOG_TAG, "A Done write could not end", t);
                    }
                }
                if (committed != null) {
                    mEnv.onWorker(() -> {
                        sPinned.remove(committed.getAbsolutePath());
                        pruneCopies();
                    });
                }
            }
        });
    }

    /** Whether the newest choice of the visit is a photo: a pick still in flight, else the newest step. */
    private boolean photoIsLast() {
        for (int i = 0; i < mPicksInFlight.size(); i++) {
            if (mPicksInFlight.get(i) > mMotionSeq) return true;
        }
        return mSteps.newestChoice() == WallpaperSteps.Kind.PHOTO;
    }

    /** Where Done sets {@code shown}: for the launcher alone when it was picked so, else {@link #homeFlags}. */
    @WorkerThread
    private int doneFlags(@NonNull File shown) {
        return isAppOnly(shown) ? PendingWallpaper.APP_ONLY : homeFlags(shown);
    }

    /**
     * The flags a Home photo is set with now: Home, and Lock only while the stored Lock still
     * follows Home. A Lock photo chosen after the preview is kept.
     */
    @WorkerThread
    private int homeFlags(@NonNull File picture) {
        WallpaperSlotPlan.Inputs inputs;
        try {
            inputs = mEnv.inputs();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the Lock slot failed; setting Home alone", e);
            return WallpaperManager.FLAG_SYSTEM;
        }
        WallpaperSlotPlan plan = WallpaperSlotPlan.forApply(WallpaperSlots.Slot.HOME,
            WallpaperSlots.Choice.photo(picture), inputs);
        return wmFlags(plan) | WallpaperManager.FLAG_SYSTEM;
    }

    /**
     * Tries {@code picture} on the live screen; on Done it is set on the phone, or for the
     * launcher alone when {@code appOnly}. {@code cb} hears whether it showed, on the main thread.
     */
    @MainThread
    public void show(@NonNull File picture, boolean appOnly, @Nullable WallpaperSlots.Callback cb) {
        final int visit = mVisit;
        if (!mOpen) {
            report(cb, "closed");
            return;
        }
        final long pick = beginPick();
        final VisitToken token = mVisitToken;
        mEnv.onWorker(() -> showOnWorker(visit, pick, token, picture, appOnly, cb));
    }

    /**
     * Tries a picture made on the worker ({@code cut}, a crop's), in this visit: one Undo step when
     * it shows, set on Done; for the launcher alone when {@code appOnly}. A visit that ended
     * before it was made (other than by Done) never sees it.
     */
    @MainThread
    public void tryCut(@NonNull Cut cut, boolean appOnly) {
        final int visit = mVisit;
        if (!mOpen) return;
        final long pick = beginPick();
        final VisitToken token = mVisitToken;
        mEnv.onWorker(() -> {
            File out = accepts(visit) ? newCopy(appOnly) : null;
            boolean ok = false;
            if (out != null) {
                try {
                    ok = cut.render(out);
                } catch (RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Cutting the framed picture failed", e);
                }
            }
            if (!ok) {
                // Not this visit's any more, or not written: the copy goes with the prune.
                pruneCopies();
                mEnv.onMain(() -> endPick(visit, pick));
                return;
            }
            showCopyOnWorker(visit, pick, token, out, null);
        });
    }

    /** Whether a request of {@code visit} is still tried: its visit is open, or Done's commit waits behind it. */
    @WorkerThread
    private boolean accepts(int visit) {
        return visit == mVisit || visit == mCommitVisit;
    }

    /** Starts a pick: its sequence number says whether a motion step recorded since is newer. */
    private long beginPick() {
        final long pick = ++mRequestSeq;
        mPicksInFlight.add(pick);
        mSteps.onItsWay();
        return pick;
    }

    private void endPick(int visit, long pick) {
        if (visit == mVisit) mPicksInFlight.remove(Long.valueOf(pick));
    }

    @WorkerThread
    private void showOnWorker(int visit, long pick, @NonNull VisitToken token, @NonNull File picture, boolean appOnly,
                              @Nullable WallpaperSlots.Callback cb) {
        if (!accepts(visit)) {
            // The visit ended before this reached the worker: nothing is tried.
            mEnv.onMain(() -> {
                endPick(visit, pick);
                report(cb, "closed");
            });
            return;
        }
        // The tried picture is also the photo Depth effects is made from once it is set: the
        // engine keeps a copy of it as the current photo's original on Done (PhotoOriginals).
        File copy = ownCopy(picture, appOnly);
        if (copy == null) {
            mEnv.onMain(() -> {
                endPick(visit, pick);
                report(cb, "not_found");
            });
            return;
        }
        showCopyOnWorker(visit, pick, token, copy, cb);
    }

    /** Shows {@code copy}, this visit's own, and tells the main thread. */
    @WorkerThread
    private void showCopyOnWorker(int visit, long pick, @NonNull VisitToken token, @NonNull File copy,
                                  @Nullable WallpaperSlots.Callback cb) {
        String error = mEngine.show(copy, copy);
        if (error == null) mEngine.setOwner(token);
        pruneCopies();
        final String result = error;
        final List<File> chain = mEngine.shownChain();
        final File now = mEngine.candidate();
        mEnv.onMain(() -> {
            endPick(visit, pick);
            if (result == null) {
                if (visit == mVisit) syncSteps(chain);
                mRefresh.wallpaperChanged();
                watchShown(now);
            }
            report(cb, result);
        });
    }

    /**
     * Whether a preview's success is being reported to the picker right now: its host then
     * leaves a running scene alone (the scene ends when the photo is set, on Done).
     */
    @MainThread
    public boolean reportingPreview() {
        return mReportingPreview;
    }

    private void report(@Nullable WallpaperSlots.Callback cb, @Nullable String error) {
        if (cb == null) return;
        mReportingPreview = error == null;
        try {
            cb.onDone(error == null, error);
        } finally {
            mReportingPreview = false;
        }
    }

    /** The Wallpaper card's Depth effects row, made by Depth effects; null until it registers. */
    @Nullable private android.view.View mDepthRow;

    /** Depth effects hands the Wallpaper card its switch row (null takes it back). */
    @MainThread
    public void setDepthRow(@Nullable android.view.View row) {
        mDepthRow = row;
    }

    /** The Depth effects row the Wallpaper card shows under its photo controls; null when none. */
    @MainThread
    @Nullable
    public android.view.View depthRow() {
        return mDepthRow;
    }

    /**
     * The photo Depth effects is made from: the one tried on the live screen, else the current
     * managed photo's kept original; null when the wallpaper is no photo of ours. Blocking.
     */
    @WorkerThread
    @Nullable
    public File depthPhoto() {
        File tried = mEngine.candidate();
        return tried != null && tried.isFile() ? tried : mEnv.keptOriginal();
    }

    /** The committed picture's kept original (whatever is tried); null when the wallpaper is no photo of ours. Blocking. */
    @WorkerThread
    @Nullable
    public File keptOriginal() {
        return mEnv.keptOriginal();
    }

    /** The committed picture's kept original's identity ({@link PhotoOriginals#identity}); empty when none. Blocking. */
    @WorkerThread
    @NonNull
    public String keptIdentity() {
        return mEnv.keptIdentity();
    }

    /** Runs {@code work} on the wallpaper's worker, after anything already queued (Done's commit). */
    public void queue(@NonNull Runnable work) {
        mEnv.onWorker(work);
    }

    /** Records a step that is not a photo (Depth effects, the clock, a frame rate): its way back is the caller's. */
    @MainThread
    @NonNull
    public java.util.function.BooleanSupplier recordOther(@NonNull WallpaperSteps.Back back) {
        return mSteps.standing(mSteps.record(WallpaperSteps.Kind.OTHER, back));
    }

    /**
     * Records a previewed video, shader or Back to Photo: its way back is the caller's. It is now
     * the visit's last choice, the one Done sets.
     */
    @MainThread
    public void recordMotion(@NonNull WallpaperSteps.Back back) {
        mMotionSeq = ++mRequestSeq;
        mSteps.record(WallpaperSteps.Kind.MOTION, back);
    }

    /**
     * Makes the photo steps the engine's {@code chain}, as a worker step left it (main thread). One
     * from before a Revert that is still on its way is passed over: the Revert's step is recorded
     * already, and its own landing brings the whole chain.
     */
    private void syncSteps(@NonNull List<File> chain) {
        if (mPuttingBack > 0) return;
        mChain = chain;
        mSteps.syncPhotos(chain, photo -> () -> undoPhoto(photo));
        syncTold(chain);
    }

    /** Tells the card's scene which photo tries came and went, so it matches {@code chain}. */
    private void syncTold(@NonNull List<File> chain) {
        PhotoTries tries = mPhotoTries;
        if (tries == null) return;
        for (File told : new ArrayList<>(mTold)) {
            if (chain.contains(told)) continue;
            mTold.remove(told);
            tries.gone(told);
        }
        // A photo that landed under a Revert is not what shows: it is told when Undo reaches it.
        int from = 0;
        for (int i = 0; i < chain.size(); i++) if (PendingWallpaper.isBefore(chain.get(i))) from = i + 1;
        for (File photo : chain.subList(from, chain.size())) {
            if (mTold.contains(photo)) continue;
            mTold.add(photo);
            tries.tried(photo);
        }
    }

    /**
     * The journal's Undo of the photo step that showed {@code photo}: the engine walks back on the
     * worker only while {@code photo} is still the one on screen (a preview that landed since is
     * newer, and its step is undone first), and the steps follow what the worker did. Always false
     * here, as nothing was undone yet; the step goes once the worker confirms.
     */
    private boolean undoPhoto(@NonNull File photo) {
        if (mUndoing) return false;
        mUndoing = true;
        final int visit = mVisit;
        mEnv.onWorker(() -> {
            List<File> shown = mEngine.shownChain();
            boolean ok = !shown.isEmpty() && photo.equals(shown.get(shown.size() - 1)) && mEngine.undo();
            if (!ok) Logger.logError(LOG_TAG, "Undoing the tried photo failed");
            List<File> chain = mEngine.shownChain();
            File now = mEngine.candidate();
            mEnv.onMain(() -> {
                if (ok) {
                    mRefresh.wallpaperChanged();
                    watchShown(now);
                }
                if (visit != mVisit) return;
                mUndoing = false;
                syncSteps(chain);
                changed();
            });
        });
        return false;
    }

    /**
     * The Revert button: the picture, the lock screen, the scene and Depth effects the visit opened
     * with come back, a step for each that had changed. The tried copies stay, for Undo.
     */
    @MainThread
    private void putOpeningBack() {
        boolean tried = !mChain.isEmpty() && !PendingWallpaper.isBefore(mChain.get(mChain.size() - 1));
        if (tried || !mPicksInFlight.isEmpty()) {
            final File before = PendingWallpaper.before();
            // Recorded now, inside the Revert's one step; it goes again should the worker fail.
            mSteps.recordPhoto(before, () -> undoPhoto(before));
            mPuttingBack++;
            final int visit = mVisit;
            mEnv.onWorker(() -> {
                String error = accepts(visit) ? mEngine.show(before, null) : "closed";
                if (error != null) Logger.logError(LOG_TAG, "Putting the wallpaper back failed: " + error);
                List<File> chain = mEngine.shownChain();
                File now = mEngine.candidate();
                mEnv.onMain(() -> {
                    if (error == null) {
                        mRefresh.wallpaperChanged();
                        watchShown(now);
                    }
                    if (visit != mVisit) return;
                    mPuttingBack--;
                    syncSteps(chain);
                    changed();
                });
            });
        }
        if (newestLock() != null) recordLock(null);
        PhotoTries tries = mPhotoTries;
        putShadersBack();
        if (tries != null) tries.putOpeningBack();
        for (DoneParticipant participant : mParticipants) participant.putOpeningBack();
    }

    /**
     * Leaving without keeping, its photo part: the committed picture goes back whatever steps are left. Should it not
     * go back, the steps of the candidates still on screen come back, so Undo and Revert can try
     * again; a preview that landed while Revert waited goes too.
     */
    private void revertPhotos() {
        // Their steps are undone; this is for those the history no longer holds.
        VisitShaders.current().discard();
        final int visit = mVisit;
        mEnv.onWorker(() -> {
            boolean wasPending = mEngine.isPending();
            // Also when nothing shows: the candidates only redo could reach go.
            boolean ok = mEngine.discard();
            if (!ok) Logger.logError(LOG_TAG, "Putting the wallpaper back failed");
            if (mEngine.candidateFiles().isEmpty()) mEngine.setOwner(null);
            pruneCopies();
            List<File> chain = mEngine.shownChain();
            File now = mEngine.candidate();
            mEnv.onMain(() -> {
                if (wasPending) mRefresh.wallpaperChanged();
                watchShown(now);
                if (visit != mVisit) return;
                syncSteps(chain);
                changed();
            });
        });
    }

    private void watchShown(@Nullable File tried) {
        PhotoWatcher watcher = mWatcher;
        if (watcher != null) watcher.shown(tried);
        Motion motion = mMotion;
        if (motion != null) motion.shown(tried);
    }

    private void changed() {
        Runnable changed = mChanged;
        if (changed != null) changed.run();
    }

    // ---------------------------------------------------------------- the tried photos' copies

    /** A copy of {@code picture} (and its home view record) that this visit owns; null when it cannot be made. */
    @WorkerThread
    @Nullable
    private File ownCopy(@NonNull File picture, boolean appOnly) {
        return ownCopy(picture, appOnly ? APP_ONLY : PHONE);
    }

    /** The same, named with {@code prefix} ({@link #APP_ONLY}, {@link #PHONE} or {@link #LOCK}). */
    @WorkerThread
    @Nullable
    private File ownCopy(@NonNull File picture, @NonNull String prefix) {
        if (!picture.isFile()) return null;
        File copy = newCopy(prefix);
        if (copy == null) return null;
        try {
            FramedPicture.copy(picture, copy);
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Copying the tried photo failed", e);
            FramedPicture.delete(copy);
            return null;
        }
        return copy;
    }

    /** A fresh name for a copy this visit owns; null when its folder cannot be made. */
    @WorkerThread
    @Nullable
    private File newCopy(boolean appOnly) {
        return newCopy(appOnly ? APP_ONLY : PHONE);
    }

    @WorkerThread
    @Nullable
    private File newCopy(@NonNull String prefix) {
        File dir = mEnv.candidateDir();
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        return new File(dir, prefix + System.currentTimeMillis()
            + "-" + COPY_SEQ.incrementAndGet() + ".png");
    }

    private static boolean isAppOnly(@NonNull File copy) {
        return copy.getName().startsWith(APP_ONLY);
    }

    /** Deletes every copy the engine no longer holds as a candidate (with its home view record). */
    @WorkerThread
    private void pruneCopies() {
        pruneCopies(mEngine, mEnv);
    }

    /** The same for {@code engine} and {@code env}; copies Done set and not yet heard of stay. */
    @WorkerThread
    private static void pruneCopies(@NonNull PendingWallpaper engine, @NonNull Env env) {
        File[] files = env.candidateDir().listFiles();
        if (files == null) return;
        Set<String> keep = new HashSet<>();
        for (File f : engine.candidateFiles()) {
            for (File part : FramedPicture.files(f)) keep.add(part.getAbsolutePath());
        }
        synchronized (sPinned) {
            for (String pinned : sPinned) {
                for (File part : FramedPicture.files(new File(pinned))) keep.add(part.getAbsolutePath());
            }
        }
        for (File f : files) {
            if (keep.contains(f.getAbsolutePath())) continue;
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    // ---------------------------------------------------------------- the picker's slots

    /**
     * The picker's slots while edit mode is open: a photo for Home (also one for the launcher
     * alone) is tried on the live screen instead of set, and set on Done; a Lock choice is kept
     * and set on Done, after Home; everything else (records) goes through as before.
     */
    @NonNull
    public WallpaperPickerPage.Slots slots(@NonNull Activity activity, @NonNull WallpaperPickerPage.Slots inner) {
        return slots(inner);
    }

    @NonNull
    WallpaperPickerPage.Slots slots(@NonNull WallpaperPickerPage.Slots inner) {
        return new PendingSlots(inner);
    }

    private final class PendingSlots implements WallpaperPickerPage.Slots {
        @NonNull private final WallpaperPickerPage.Slots mInner;

        PendingSlots(@NonNull WallpaperPickerPage.Slots inner) {
            mInner = inner;
        }

        @NonNull @Override public WallpaperSlots.State read() {
            return mInner.read();
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    @Nullable WallpaperSlots.Callback cb) {
            final int visit = mVisit;
            if (!mOpen) {
                report(cb, "closed");
                return;
            }
            if (slot == WallpaperSlots.Slot.LOCK) {
                tryLock(visit, choice, cb);
                return;
            }
            // A photo is planned and tried in one worker step, so a Done pressed meanwhile waits
            // for it and sets it.
            final boolean photo = choice.photo;
            final long pick = photo ? beginPick() : 0L;
            final VisitToken token = mVisitToken;
            mEnv.onWorker(() -> {
                WallpaperSlotPlan plan;
                try {
                    plan = accepts(visit) ? WallpaperSlotPlan.forApply(slot, choice, mEnv.inputs()) : null;
                } catch (RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Planning the wallpaper failed", e);
                    plan = null;
                }
                int flags = plan == null ? 0 : wmFlags(plan);
                if (photo && plan != null && plan.kind == WallpaperSlotPlan.Kind.SET_PHOTO
                        && plan.photo != null && (flags & WallpaperManager.FLAG_SYSTEM) != 0) {
                    showOnWorker(visit, pick, token, plan.photo, false, cb);
                    return;
                }
                mEnv.onMain(() -> {
                    if (photo) endPick(visit, pick);
                    // Edit mode closed or was rebuilt while this was planned: nothing happens.
                    if (visit != mVisit || !mOpen) {
                        report(cb, "closed");
                        return;
                    }
                    mInner.apply(slot, choice, cb);
                });
            });
        }

        /**
         * A Lock choice is kept for Done, never set now: a photo as a copy of its own (pinned, so
         * no prune or fresh page takes it), Same as Home as it is. One Undo step.
         */
        private void tryLock(final int visit, @NonNull final WallpaperSlots.Choice choice,
                             @Nullable final WallpaperSlots.Callback cb) {
            final File picture = choice.photo ? choice.photoFile : null;
            if (choice.photo && picture == null) {
                report(cb, "not_found");
                return;
            }
            mEnv.onWorker(() -> {
                File copy = null;
                if (picture != null && accepts(visit)) {
                    copy = ownCopy(picture, LOCK);
                    if (copy != null) sPinned.add(copy.getAbsolutePath());
                }
                final File kept = copy;
                mEnv.onMain(() -> {
                    if (visit != mVisit || !mOpen) {
                        if (kept != null) unpinLock(WallpaperSlots.Choice.photo(kept));
                        report(cb, "closed");
                        return;
                    }
                    if (picture != null && kept == null) {
                        report(cb, "not_found");
                        return;
                    }
                    recordLock(kept != null ? WallpaperSlots.Choice.photo(kept) : choice);
                    report(cb, null);
                });
            });
        }

        @NonNull @Override public List<File> recents() {
            return mInner.recents();
        }

        @NonNull @Override public java.util.Map<String, File> trmx() {
            return mInner.trmx();
        }

        @Override public void discardPhoto(@NonNull File photo) {
            mInner.discardPhoto(photo);
        }

        @Override public boolean isHomeApp() {
            return mInner.isHomeApp();
        }

        @Override public boolean alsoSetPhone() {
            return mInner.alsoSetPhone();
        }

        @Override public void setAlsoSetPhone(boolean on) {
            mInner.setAlsoSetPhone(on);
        }

        /** A photo for the launcher alone is tried too, and set for the launcher alone on Done. */
        @Override public void applyAppOnly(@NonNull WallpaperSlots.Choice choice,
                                           @Nullable WallpaperSlots.Callback cb) {
            File photo = choice.photoFile;
            if (choice.photo && photo != null) {
                show(photo, true, cb);
            } else {
                mInner.applyAppOnly(choice, cb);
            }
        }
    }

    private static int wmFlags(@NonNull WallpaperSlotPlan plan) {
        int flags = (plan.flags & WallpaperSlotPlan.FLAG_SYSTEM) != 0 ? WallpaperManager.FLAG_SYSTEM : 0;
        if ((plan.flags & WallpaperSlotPlan.FLAG_LOCK) != 0) flags |= WallpaperManager.FLAG_LOCK;
        return flags;
    }

    /** The app's {@link Env}: the one worker, the main looper, the launcher's files and slots. */
    private static final class AndroidEnv implements Env {
        @NonNull private final Context mApp;
        @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());

        AndroidEnv(@NonNull Context app) {
            mApp = app;
        }

        @Override public void onWorker(@NonNull Runnable task) {
            WORKER.execute(task);
        }

        @Override public void onMain(@NonNull Runnable task) {
            mMain.post(task);
        }

        @Nullable @Override public File keptOriginal() {
            return HomeWallpaper.of(mApp).keptOriginal();
        }

        @NonNull @Override public String keptIdentity() {
            return HomeWallpaper.of(mApp).keptIdentity();
        }

        @NonNull @Override public File candidateDir() {
            return new File(WallpaperPictureReader.managedWallpaperExactFile(mApp).getParentFile(), "candidates");
        }

        @NonNull @Override public WallpaperSlotPlan.Inputs inputs() {
            return WallpaperSlots.inputsFor(WallpaperSlots.read(mApp));
        }

        @Override public void photoChosen() {
            LiveWallpaperApplier.photoChosen(mApp);
        }

        @Override public boolean recoverAfterProcessDeath() {
            return PendingWallpaper.recoverAfterProcessDeath(new PendingWallpaperPort(mApp));
        }

        @Override public void setLock(@NonNull WallpaperSlots.Choice choice, @NonNull WallpaperSlots.Callback cb) {
            WallpaperSlots.apply(mApp, WallpaperSlots.Slot.LOCK, choice, cb);
        }
    }
}
