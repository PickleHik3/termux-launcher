package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.journal.EditJournal;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingProvider;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Edit mode's wallpaper: a picked photo is tried on the live screen ({@link PendingWallpaper}),
 * goes into the one Undo journal as a step ({@link WallpaperSteps}), and reaches the phone once, on
 * Done ({@link #leaving}). Revert, Back and any other way out put the committed picture back.
 *
 * <p>The engine is the process's one (a recreated activity keeps a live preview); its calls block,
 * so they run in order on one worker thread, and the screen is told to re-read its picture
 * ({@link Refresh}) on the main thread after each. {@link #recoverOnce} settles a preview a dead
 * process left, once per process start.</p>
 */
public final class EditWallpaper implements ThingProvider {

    private static final String LOG_TAG = "EditWallpaper";

    /** Re-reads the picture after the exact copy changed, as a landed managed file does. */
    public interface Refresh {
        @MainThread void wallpaperChanged();
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "edit-wallpaper");
        t.setDaemon(true);
        return t;
    });
    @Nullable private static PendingWallpaper sEngine;
    private static boolean sRecovered;

    @NonNull private final Context mApp;
    @NonNull private final PendingWallpaper mEngine;
    @NonNull private final Refresh mRefresh;
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final WallpaperSteps mSteps = new WallpaperSteps();
    /** The flags and Lock choice the last tried photo would be set with; read on the worker. */
    private volatile int mFlags = WallpaperManager.FLAG_SYSTEM;
    @Nullable private volatile String mRecordLock;

    public EditWallpaper(@NonNull Context context, @NonNull Refresh refresh) {
        mApp = context.getApplicationContext();
        mRefresh = refresh;
        synchronized (EditWallpaper.class) {
            if (sEngine == null) sEngine = new PendingWallpaper(new PendingWallpaperPort(mApp));
            mEngine = sEngine;
        }
        mEngine.setListener(new PendingWallpaper.Listener() {
            @Override public void onStep(@NonNull PendingWallpaper.Step step) {
                // The steps are recorded where the pick is made; undo and redo are the journal's.
            }

            @Override public void onDropped(@NonNull PendingWallpaper.Step step) {
                mMain.post(mSteps::dropped);
            }

            @Override public void onAbandoned() {
                mMain.post(mSteps::abandoned);
            }
        });
    }

    /** Settles what a dead process left (see {@link PendingWallpaper#recoverAfterProcessDeath}); once per process. */
    @MainThread
    public void recoverOnce() {
        synchronized (EditWallpaper.class) {
            if (sRecovered) return;
            sRecovered = true;
        }
        WORKER.execute(() -> {
            boolean settled;
            try {
                settled = PendingWallpaper.recoverAfterProcessDeath(new PendingWallpaperPort(mApp));
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Settling the pending wallpaper failed", e);
                return;
            }
            if (settled) mMain.post(mRefresh::wallpaperChanged);
        });
    }

    /** The wallpaper thing itself is edit mode's own; this provider only carries its picture's steps. */
    @Nullable @Override public Thing hitTest(float x, float y) {
        return null;
    }

    @Override public void things(@NonNull List<Thing> out) {
    }

    /** Joins edit mode's journal when it opens; null when it closes. */
    @MainThread
    @Override public void attach(@Nullable EditJournal journal) {
        mSteps.attach(journal);
        if (journal == null) mSteps.clear();
    }

    /** Edit mode is closing: Done sets the tried photo on the phone; any other way out puts the committed one back. */
    @MainThread
    @Override public void leaving(boolean done) {
        mSteps.clear();
        WORKER.execute(() -> {
            if (!mEngine.isPending()) return;
            if (done) {
                String error = mEngine.commit(mFlags, mRecordLock);
                if (error != null) {
                    Logger.logError(LOG_TAG, "Setting the wallpaper failed: " + error);
                    // The phone keeps its wallpaper; the screen goes back to it.
                    mEngine.discard();
                }
            } else {
                mEngine.discard();
            }
            mMain.post(mRefresh::wallpaperChanged);
        });
    }

    /**
     * Tries {@code picture} on the live screen; one Undo step when it shows. {@code cb} hears
     * whether it did, on the main thread.
     */
    @MainThread
    public void show(@NonNull File picture, int flags, @Nullable String recordLock,
                     @Nullable WallpaperSlots.Callback cb) {
        WORKER.execute(() -> {
            // The picked picture is the photo Depth effects is made from once it is set: the
            // engine keeps it as the current photo's original on Done (PhotoOriginals).
            String error = mEngine.show(picture, picture);
            if (error == null) {
                mFlags = flags;
                mRecordLock = recordLock;
            }
            mMain.post(() -> {
                if (error == null) {
                    mSteps.record(WallpaperSteps.Kind.PHOTO, this::undoPhoto);
                    mRefresh.wallpaperChanged();
                }
                if (cb != null) cb.onDone(error == null, error);
            });
        });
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
        return tried != null && tried.isFile() ? tried : PhotoOriginals.of(mApp).current();
    }

    /** Runs {@code work} on the wallpaper's worker, after anything already queued (Done's commit). */
    public void queue(@NonNull Runnable work) {
        WORKER.execute(work);
    }

    /** Records a step that is not a photo (a video, a shader): its way back is the caller's. */
    @MainThread
    public void recordOther(@NonNull WallpaperSteps.Back back) {
        mSteps.record(WallpaperSteps.Kind.OTHER, back);
    }

    /** The journal's Undo of a photo step: the engine walks back in order on the worker. */
    private boolean undoPhoto() {
        WORKER.execute(() -> {
            if (mEngine.undo()) mMain.post(mRefresh::wallpaperChanged);
        });
        return true;
    }

    /**
     * The picker's slots while edit mode is open: a photo for Home is tried on the live screen
     * instead of set, and set on Done; everything else (Lock alone, records) goes through as before.
     */
    @NonNull
    public WallpaperPickerPage.Slots slots(@NonNull Activity activity, @NonNull WallpaperPickerPage.Slots inner) {
        return new PendingSlots(activity.getApplicationContext(), inner);
    }

    private final class PendingSlots implements WallpaperPickerPage.Slots {
        @NonNull private final Context mApp;
        @NonNull private final WallpaperPickerPage.Slots mInner;

        PendingSlots(@NonNull Context app, @NonNull WallpaperPickerPage.Slots inner) {
            mApp = app;
            mInner = inner;
        }

        @NonNull @Override public WallpaperSlots.State read() {
            return mInner.read();
        }

        @Override public void apply(@NonNull WallpaperSlots.Slot slot, @NonNull WallpaperSlots.Choice choice,
                                    @Nullable WallpaperSlots.Callback cb) {
            WORKER.execute(() -> {
                WallpaperSlotPlan plan;
                try {
                    plan = WallpaperSlotPlan.forApply(slot, choice,
                        WallpaperSlots.inputsFor(WallpaperSlots.read(mApp)));
                } catch (RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Planning the wallpaper failed", e);
                    plan = null;
                }
                final WallpaperSlotPlan p = plan;
                mMain.post(() -> {
                    int flags = p == null ? 0 : wmFlags(p);
                    if (p != null && p.kind == WallpaperSlotPlan.Kind.SET_PHOTO && p.photo != null
                            && (flags & WallpaperManager.FLAG_SYSTEM) != 0) {
                        show(p.photo, flags, p.recordLock, cb);
                    } else {
                        mInner.apply(slot, choice, cb);
                    }
                });
            });
        }

        @NonNull @Override public List<File> recents() {
            return mInner.recents();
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

        @Override public void applyAppOnly(@NonNull WallpaperSlots.Choice choice,
                                           @Nullable WallpaperSlots.Callback cb) {
            mInner.applyAppOnly(choice, cb);
        }
    }

    private static int wmFlags(@NonNull WallpaperSlotPlan plan) {
        int flags = (plan.flags & WallpaperSlotPlan.FLAG_SYSTEM) != 0 ? WallpaperManager.FLAG_SYSTEM : 0;
        if ((plan.flags & WallpaperSlotPlan.FLAG_LOCK) != 0) flags |= WallpaperManager.FLAG_LOCK;
        return flags;
    }
}
