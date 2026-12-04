package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewConfiguration;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Depth effects and the wallpaper clock in edit mode: the Wallpaper card's switch row
 * ({@link DepthEffectsRow}, handed over through {@link EditWallpaper#setDepthRow}), the make it
 * starts (download gate, six steps, failure and Try again, all in the row), and two things:
 * {@link ThingIds#DEPTH} (its card; while it is selected a tap on the picture puts something in
 * front or takes it out) and {@link ThingIds#CLOCK} (the clock drawn on the wallpaper: a ring,
 * height by drag, its card).
 *
 * <p>Nothing is written while edit mode is open: each change is a {@link DepthDraft} step in the
 * wallpaper's Undo domain, previewed where the live screen can show it (the clock, tilt), and
 * Done writes the choices and sets the Layered photo, after the wallpaper's own commit on the
 * same worker. Back and Revert put the live screen back.</p>
 */
public final class DepthEffects implements ThingProvider {

    private static final String LOG_TAG = "DepthEffects";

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
    }

    /** The tap model runs here, one at a time, never on the main thread. */
    private static final ExecutorService TAPS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "depth-taps");
        t.setDaemon(true);
        return t;
    });

    @NonNull private final Context mApp;
    @NonNull private final Host mHost;
    @NonNull private final EditWallpaper mWallpaper;
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final DepthDraft mDraft;
    @NonNull private final DepthDraft.Steps mSteps;
    @NonNull private final DepthEffectsRow mRow;
    @NonNull private final DepthCards.Depth mDepthCard;
    @NonNull private final DepthCards.Clock mClockCard;
    @NonNull private final LayeredMaker.Listener mMakerListener = this::onMake;
    private final int mTouchSlop;

    @Nullable private EditJournal mJournal;
    @Nullable private Runnable mChanged;
    /** Bumped on every attach, so a worker's answer for an older visit is dropped. */
    private int mVisit;

    /** The Layered photo on the phone when edit mode opened; empty for none. */
    @NonNull private String mActiveId = "";
    /** Its front is a depth cut (the In front slider) or the subject model's (taps). */
    private boolean mDepthCut;
    private boolean mTappable;
    /** There is a photo to make Depth effects from. */
    private boolean mHasPhoto;

    // The make started in this visit.
    @Nullable private String mMakeId;
    @Nullable private LayeredMaking.Make mMake;
    @Nullable private String mStartFailure;
    /** Bytes the first download fetches; negative while not known. */
    private long mMissing = -1L;
    private boolean mAgreed;
    /** The switch asked for a make: the row follows it until it ends. */
    private boolean mMaking;
    /** The Layered photo made in this visit, set on Done when the switch is on. */
    @Nullable private String mMadeId;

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

    /** The tap tool's state for the active photo; loaded when Depth effects is selected. */
    @Nullable private LayeredTapSession mTapSession;
    private boolean mTapsLoading;
    /** A plain reason for the last tap that found nothing, or 0. */
    private int mTapFailure;
    private boolean mTapRunning;

    public DepthEffects(@NonNull Context context, @NonNull Host host, @NonNull EditWallpaper wallpaper) {
        mApp = context.getApplicationContext();
        mHost = host;
        mWallpaper = wallpaper;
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
        change(now.withTaps(Collections.<LayeredTaps.Tap>emptyList()).withLevel(Float.NaN));
    }

    // ---- ThingProvider ------------------------------------------------------------------------

    @Nullable
    @Override
    public Thing hitTest(float x, float y) {
        DepthDraft.Values now = mDraft.now();
        if (now == null || !now.on) return null;
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (backdrop == null) return null;
        if (backdrop.clockBoxOnScreen(mBox) && mBox.contains(Math.round(x), Math.round(y))) return clockThing();
        // While Depth effects is selected the picture is its: a tap there chooses the subject.
        if (mDepthSelected && backdrop.frameAt(x, y, mPoint)) return depthThing();
        return null;
    }

    @Override
    public void things(@NonNull List<Thing> out) {
        DepthDraft.Values now = mDraft.now();
        if (now == null || !now.on) return;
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
        mDepthSelected = selection.contains(ThingIds.DEPTH);
        boolean clock = selection.contains(ThingIds.CLOCK);
        if (clock != mClockSelected) {
            mClockSelected = clock;
            WallpaperBackdropView backdrop = mHost.backdrop();
            if (backdrop != null) {
                backdrop.setClockRing(clock ? EditSurfaceLook.ring(backdrop.getContext(), true,
                    backdrop.getResources().getDisplayMetrics().density * 12f) : null);
            }
        }
        if (mDepthSelected) loadTaps();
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
        if (now == null || backdrop == null || backdrop.getHeight() <= 0) return;
        float height = Math.max(0f, Math.min(1f, mStartHeight + (y - mDownY) / backdrop.getHeight()));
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
            LayeredMaker.get(mApp).removeListener(mMakerListener);
            endVisit();
            return;
        }
        mActiveId = LayeredPhotoWallpaper.activeId(mHost.prefs());
        mDraft.open(DepthDraft.Values.off());
        LayeredMaker.get(mApp).addListener(mMakerListener);
        final int visit = mVisit;
        final String active = mActiveId;
        mWallpaper.queue(() -> {
            boolean hasPhoto = mWallpaper.depthPhoto() != null;
            LayeredStore.Choices choices = active.isEmpty() ? null : choicesOf(active);
            mMain.post(() -> {
                if (visit != mVisit) return;
                mHasPhoto = hasPhoto;
                if (choices != null && choices.made) {
                    readKind(choices);
                    mDraft.open(DepthDraft.Values.of(true, choices));
                } else {
                    mActiveId = "";
                }
                renderRow();
                notifyChanged();
            });
        });
        renderRow();
    }

    /**
     * Edit mode closes: Done writes the draft and sets the Layered photo (after the wallpaper's own
     * commit, on its worker); any other way out puts the live screen back as it was.
     */
    @MainThread
    @Override
    public void leaving(boolean done) {
        DepthDraft.Values now = mDraft.now();
        DepthDraft.Values saved = mDraft.saved();
        if (now == null || saved == null) return;
        String made = mMadeId;
        boolean write = done && (mDraft.changed() || (made != null && now.on));
        if (!write) {
            if (mDraft.changed()) restoreScreen(saved);
            return;
        }
        String id = now.on ? (made != null ? made : mActiveId) : "";
        boolean wasOn = saved.on;
        List<LayeredTaps.Tap> folderTaps = saved.on && made == null ? saved.taps
            : Collections.<LayeredTaps.Tap>emptyList();
        Context app = mApp;
        mWallpaper.queue(() -> {
            boolean ok = true;
            if (!id.isEmpty()) {
                ok = writeChoices(app, id, now, folderTaps);
                String error = ok ? LayeredPhotoWallpaper.applyNow(app, id) : "write_failed";
                if (error != null) Logger.logError(LOG_TAG, "Setting Depth effects failed: " + error);
                ok = error == null;
            } else if (wasOn) {
                LayeredPhotoWallpaper.clearNow(app);
            }
            if (ok || wasOn) mMain.post(mHost::landed);
        });
    }

    @androidx.annotation.WorkerThread
    private static boolean writeChoices(@NonNull Context app, @NonNull String id, @NonNull DepthDraft.Values now,
                                        @NonNull List<LayeredTaps.Tap> folderTaps) {
        File dir;
        try {
            dir = LayeredStore.dir(app, id);
        } catch (IllegalArgumentException e) {
            return false;
        }
        boolean ok = Float.isNaN(now.level) || LayeredRecut.commit(app, id, now.level);
        if (ok && !now.taps.equals(folderTaps)) ok = LayeredTapping.commit(app, id, now.taps);
        if (ok) ok = LayeredStore.writeClock(dir, now.clock);
        if (ok) ok = LayeredStore.writeTilt(dir, now.tilt);
        if (ok) ok = LayeredStore.writeLock(dir, now.lock);
        return ok;
    }

    private void endVisit() {
        mDraft.close();
        mTapSession = null;
        mTapsLoading = false;
        mTapFailure = 0;
        mTapRunning = false;
        mMaking = false;
        mMake = null;
        mMakeId = null;
        mMadeId = null;
        mStartFailure = null;
        mAgreed = false;
        mMissing = -1L;
        mDepthSelected = false;
        mMoving = null;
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
            if (mMaking && mMakeId != null && LayeredMaker.get(mApp).isMaking(mMakeId)) {
                LayeredMaker.get(mApp).cancel();
            }
            mMaking = false;
            mMake = null;
            mStartFailure = null;
            change(now.withOn(false));
            renderRow();
            return;
        }
        if (mMadeId != null || !mActiveId.isEmpty()) {
            change(now.withOn(true));
            renderRow();
            mHost.select(ThingIds.DEPTH);
            return;
        }
        mMaking = true;
        mStartFailure = null;
        mMake = null;
        renderRow();
        final int visit = mVisit;
        mWallpaper.queue(() -> {
            long missing = Math.max(0L, TaiLayeredPhoto.status(mApp).optLong("missingBytes", 0L));
            mMain.post(() -> {
                if (visit != mVisit || !mMaking) return;
                mMissing = missing;
                if (missing <= 0L || mAgreed) startMake();
                else renderRow();
            });
        });
    }

    @MainThread
    private void startMake() {
        if (!mMaking) return;
        final int visit = mVisit;
        mWallpaper.queue(() -> {
            File photo = mWallpaper.depthPhoto();
            mMain.post(() -> {
                if (visit != mVisit || !mMaking) return;
                LayeredMaker.Started started = LayeredMaker.get(mApp).start(photo, null, Float.NaN, true);
                if (!started.accepted) {
                    mStartFailure = started.code;
                } else {
                    mMakeId = started.id;
                    mStartFailure = null;
                    // Done or Back leaves it running; the notice says when it is ready.
                    LayeredPhotoNotice.watch(mApp);
                }
                renderRow();
            });
        });
    }

    @MainThread
    private void retry() {
        mStartFailure = null;
        String id = mMakeId;
        LayeredMaking.Make make = mMake;
        if (id != null && make != null && make.phase == LayeredMaker.Phase.FAILED) {
            LayeredMaker.Started started = LayeredMaker.get(mApp).start(null, id, Float.NaN, true);
            if (!started.accepted) mStartFailure = started.code;
            renderRow();
            return;
        }
        mMaking = true;
        mMake = null;
        mMakeId = null;
        startMake();
    }

    @MainThread
    private void onMake(@NonNull LayeredMaker.State state) {
        if (!mMaking || mMakeId == null || !state.id.equals(mMakeId)) return;
        LayeredMaking.Make before = mMake;
        mMake = LayeredMaking.Make.of(state);
        if (state.phase == LayeredMaker.Phase.CANCELLED) {
            mMaking = false;
            mMake = null;
        } else if (state.phase == LayeredMaker.Phase.DONE
            && (before == null || before.phase != LayeredMaker.Phase.DONE)) {
            String id = state.id;
            final int visit = mVisit;
            mWallpaper.queue(() -> {
                LayeredStore.Choices choices = choicesOf(id);
                mMain.post(() -> {
                    if (visit != mVisit) return;
                    mMaking = false;
                    mMake = null;
                    mMadeId = id;
                    mActiveId = "";
                    if (choices != null) readKind(choices);
                    DepthDraft.Values now = mDraft.now();
                    if (now != null) {
                        DepthDraft.Values made = DepthDraft.Values.of(true, choices);
                        change(made);
                    }
                    renderRow();
                    notifyChanged();
                    mHost.select(ThingIds.DEPTH);
                });
            });
        }
        renderRow();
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
        boolean on = now != null && now.on;
        LayeredMaking.Shown making = null;
        if (mMaking) {
            LayeredMaking.Make make = mMake;
            if (mStartFailure != null) {
                make = new LayeredMaking.Make(LayeredMaker.Phase.FAILED, "", 0, 0, mStartFailure, "", false);
            }
            making = LayeredMaking.of(make, null, true, mMissing < 0L ? 0L : mMissing, mAgreed);
        }
        mRow.show(DepthRow.of(on, mHasPhoto && now != null, making));
    }

    // ---- The live screen ----------------------------------------------------------------------

    /** A change or its undo: the live screen shows what it can of it, and the cards follow. */
    @MainThread
    private void onDraftChanged(@NonNull DepthDraft.Values now, @NonNull DepthDraft.Values was) {
        previewOnScreen(now, was);
        if (!now.taps.equals(was.taps)) {
            LayeredTapSession session = mTapSession;
            if (session != null && !session.draft().taps().equals(now.taps)) session.draft().restore(now.taps);
            combine();
        }
        renderRow();
        mDepthCard.refresh();
        mClockCard.refresh();
        notifyChanged();
    }

    private void previewOnScreen(@NonNull DepthDraft.Values now, @NonNull DepthDraft.Values was) {
        LayeredPhotoWallpaper layered = mHost.layered();
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (layered == null || backdrop == null) return;
        // Only the Layered photo on the phone has pictures on the live screen to preview with.
        if (mActiveId.isEmpty() || !mActiveId.equals(layered.wantedId())) return;
        if (now.tilt != was.tilt) layered.setTilt(now.on && now.tilt);
        if (!now.clock.equals(was.clock) || now.on != was.on) {
            WallpaperClockScene base = layered.clock();
            if (!now.on || !now.clock.on) backdrop.setWallpaperClock(null);
            else if (base != null) backdrop.setWallpaperClock(base.withClock(now.clock));
        }
    }

    /** Back or Revert: the screen as the phone has it. */
    private void restoreScreen(@NonNull DepthDraft.Values saved) {
        LayeredPhotoWallpaper layered = mHost.layered();
        WallpaperBackdropView backdrop = mHost.backdrop();
        if (layered == null) return;
        layered.setTilt(saved.on && saved.tilt);
        if (backdrop != null) layered.dress(backdrop);
    }

    private void notifyChanged() {
        Runnable changed = mChanged;
        if (changed != null) changed.run();
    }

    // ---- Taps on the picture ------------------------------------------------------------------

    /** Loads the tap tool for the active photo once per visit, off the main thread. */
    @MainThread
    private void loadTaps() {
        String id = mMadeId != null ? mMadeId : mActiveId;
        if (mTapSession != null || mTapsLoading || id.isEmpty() || !mTappable) return;
        mTapsLoading = true;
        final int visit = mVisit;
        TAPS.execute(() -> {
            LayeredPhotoActivity.Loaded loaded = new LayeredPhotoActivity.Loaded();
            LayeredStore.Choices choices = choicesOf(id);
            try {
                if (choices != null) LayeredPhotoActivity.readTaps(LayeredStore.dir(mApp, id), choices, loaded);
            } catch (RuntimeException | OutOfMemoryError e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the taps failed", e);
            }
            mMain.post(() -> {
                if (visit != mVisit) return;
                mTapsLoading = false;
                if (loaded.autoPlane == null || loaded.objects == null) return;
                DepthDraft.Values now = mDraft.now();
                List<LayeredTaps.Tap> saved = loaded.savedTaps == null
                    ? Collections.<LayeredTaps.Tap>emptyList() : loaded.savedTaps;
                LayeredTapDraft draft = new LayeredTapDraft(saved, now != null ? now.taps : saved, 0);
                mTapSession = new LayeredTapSession(loaded.autoPlane, loaded.autoWidth, loaded.autoHeight,
                    loaded.objects, draft);
                combine();
                mDepthCard.refresh();
            });
        });
    }

    /** A tap on the picture while Depth effects is selected: runs the model for that place. */
    @MainThread
    private void subjectTap(float rawX, float rawY) {
        LayeredTapSession session = mTapSession;
        WallpaperBackdropView backdrop = mHost.backdrop();
        LayeredPhotoWallpaper layered = mHost.layered();
        LayeredPhotoPictures.Placement placement = layered == null ? null : layered.placement();
        String id = mMadeId != null ? mMadeId : mActiveId;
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
        TAPS.execute(() -> {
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

    /** The front from the automatic subject and the taps, so the next tap knows add from remove. */
    @MainThread
    private void combine() {
        LayeredTapSession session = mTapSession;
        if (session == null) return;
        LayeredTapSession.Plan plan = session.plan();
        TAPS.execute(() -> {
            byte[] plane = plan.make();
            mMain.post(() -> {
                if (session == mTapSession) session.shown(plane);
            });
        });
    }
}
