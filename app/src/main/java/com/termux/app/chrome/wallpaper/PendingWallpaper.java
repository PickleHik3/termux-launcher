package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.journal.EditJournal;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * A picture the person is trying on the live screen before it is set on the phone (edit mode's
 * Wallpaper card). Each {@link #show} puts a candidate on the launcher's own screen only, through
 * the {@link Port}: no system set, no lock copy, no recents entry, no blur re-bake of the
 * system's. {@link #commit} does the one system set, once; {@link #discard} puts the picture that
 * was there back. {@link #undo} and {@link #redo} walk between candidates, in-app only.
 *
 * <p><b>Transaction record.</b> While a candidate is pending, Android's wallpaper is still the
 * last committed one, but the launcher's own screen wears the candidate. The record on disk
 * ({@link Txn}, written durably before each step through {@link Port#writeTxn}) says what a dead
 * process was doing, independent of any preference:</p>
 * <pre>
 * record      died at                                  recovery
 * (none)      before/while the snapshot was taken      nothing to restore; a partial snapshot is dropped
 * PREVIEWING  candidate on screen, or a lock-only set  previous picture put back
 * COMMITTING  around the Home system set               previous picture put back (see below)
 * COMMITTED   after the set returned                   candidate kept; snapshot dropped; original cleared
 * ORIGINAL_KEPT  the set's original is kept or cleared  candidate and original kept; snapshot dropped
 * LOCK_SET    a lock-only set landed                   as PREVIEWING; a retried commit sets nothing again
 * </pre>
 * <p>Order of a first preview: snapshot, then PREVIEWING, then the candidate on screen; any step
 * failing aborts with the current picture untouched. A Home commit: COMMITTING, the set, COMMITTED,
 * the original, then the record and snapshot are dropped. A death inside COMMITTING cannot tell
 * whether Android took the set, so it rolls the launcher back to the picture it knew; the
 * person's wallpaper is never lost, and at worst Android wears the new one until it is set
 * again. A lock-only commit leaves Home alone: it keeps PREVIEWING and restores Home's
 * previous picture afterwards.</p>
 *
 * <p><b>Undo.</b> Each {@code show} is one step with an inverse: its undo shows the picture
 * before it (the committed one for the first), its redo shows it again. The Undo journal drives a
 * domain by calling {@link #undo}/{@link #redo}. Revert is one more {@code show}, of the committed
 * picture itself ({@link #before}), so its undo shows the tried picture again; {@link #discard}
 * ends the visit without keeping. {@link #setListener} tells it of each step so it can record one. At most {@link #MAX_CANDIDATES}
 * candidates are kept; past that the oldest is dropped and the listener told, so the journal
 * forgets that step too.</p>
 *
 * <p>Disk: one copy of the previous picture ({@link Port#keepPrevious}), and the candidates' own
 * files, which the caller owns and keeps until {@link #commit} or {@link #discard} (the picker's
 * framed photos). Memory: no bitmaps at all; the screen decodes what it draws.</p>
 *
 * <p>Every method blocks (file copies, the system set) and is synchronised: call them off the main
 * thread, and tell the screen to re-read its picture when one returns true. Call {@link
 * #recoverAfterProcessDeath} once per process start, never on an activity recreate, which would
 * undo a live preview.</p>
 */
public final class PendingWallpaper {

    /**
     * Most candidates kept for undo: the edit journal's bound, so the oldest candidate leaves the
     * engine when its step leaves the journal. Candidates are caller-owned files; no pixels.
     */
    public static final int MAX_CANDIDATES = EditJournal.MAX_ENTRIES;

    /**
     * The candidate that is no picture of the launcher's: the phone's wallpaper shows. Shown and
     * committed ({@link #commitAppOnly}) like any other; it names no file.
     */
    public static final File PHONE = new File("phone-wallpaper");

    private static final String BEFORE = "picture-before-";
    private static final java.util.concurrent.atomic.AtomicLong BEFORE_SEQ =
        new java.util.concurrent.atomic.AtomicLong();

    /**
     * A candidate that is the committed picture itself, put back over the tried ones (Revert): its
     * undo shows the one before it again, and there is nothing in it to commit. Names no file.
     */
    @NonNull
    static File before() {
        return new File(BEFORE + BEFORE_SEQ.incrementAndGet());
    }

    /** Whether {@code candidate} is the committed picture put back ({@link #before}). */
    static boolean isBefore(@Nullable File candidate) {
        return candidate != null && candidate.getPath().startsWith(BEFORE);
    }

    /** {@code WallpaperManager.FLAG_SYSTEM}: Home. A commit without it leaves Home's picture alone. */
    private static final int FLAG_SYSTEM = 1;

    /** The transaction record's states. */
    public enum Txn {
        PREVIEWING, COMMITTING, COMMITTED,
        /** A lock-only set landed; only Home's restore is left (recovers as PREVIEWING). */
        LOCK_SET,
        /** The set landed and its original is kept or cleared (recovery leaves the original). */
        ORIGINAL_KEPT
    }

    /** What the engine needs from the files and the system; fakes in tests. */
    public interface Port {
        /**
         * Copies the picture on screen now (and what describes it) aside, replacing any earlier
         * copy, all or nothing: a failure leaves no usable snapshot. False when it could not.
         */
        @WorkerThread boolean keepPrevious();

        /** Puts {@code picture} on the launcher's own screen only; no system call. A failure leaves the screen as it was. */
        @WorkerThread boolean showInApp(@NonNull File picture);

        /** Takes the launcher's own picture off its screen, so the phone's wallpaper shows. As {@link #showInApp} otherwise. */
        @WorkerThread default boolean showPhone() {
            return false;
        }

        /** Puts the kept previous picture back on the launcher's own screen. False when it could not. */
        @WorkerThread boolean restorePrevious();

        /** Deletes the kept previous picture. */
        @WorkerThread void dropPrevious();

        /**
         * The one system set of {@code picture} with the lock copy and the recents entry, as the
         * picker's Apply did; null on success, else an error name.
         */
        @WorkerThread @Nullable String commitOnPhone(@NonNull File picture, int flags, @Nullable String recordLock);

        /**
         * The launcher-only set of {@code picture} (the launcher is not the phone's home app and the
         * phone keeps its wallpapers), as the picker's launcher-only Apply did; null on success.
         */
        @WorkerThread @Nullable default String commitAppOnly(@NonNull File picture) {
            return "unsupported";
        }

        /** Leaves the launcher with no picture of its own, the phone's wallpapers untouched; null on success. */
        @WorkerThread @Nullable default String commitPhone() {
            return "unsupported";
        }

        /** Keeps {@code original} as the current photo's original, replacing the old one. False when it could not. */
        @WorkerThread boolean keepOriginal(@NonNull File original);

        /** Forgets the current photo's original. */
        @WorkerThread void clearOriginal();

        /** Writes the transaction record durably; false when it could not be written. */
        @WorkerThread boolean writeTxn(@NonNull Txn state);

        /** The transaction record on disk, null when there is none. */
        @WorkerThread @Nullable Txn txn();

        /** Removes the transaction record; false when it is still there. */
        @WorkerThread boolean clearTxn();

        /**
         * Holds every other wallpaper write off until {@link #end}: a snapshot and the preview after
         * it, or a commit, are one transaction. Reentrant.
         */
        @WorkerThread default void begin() {
        }

        @WorkerThread default void end() {
        }

        /** The hold was taken now (or adopted, or the engine's own set landed): remember Home's set count. */
        @WorkerThread default void holdTaken() {
        }

        /** False when another set replaced Home's picture since {@link #holdTaken}: the snapshot is stale. */
        @WorkerThread default boolean holdCurrent() {
            return true;
        }
    }

    /** One candidate: the picture to show and, when known, the one it was framed from. */
    private static final class Candidate {
        @NonNull final File picture;
        @Nullable final File original;

        Candidate(@NonNull File picture, @Nullable File original) {
            this.picture = picture;
            this.original = original;
        }
    }

    /** One step the journal records: {@code to} replaced {@code from}; null is the committed picture. */
    public static final class Step {
        @Nullable public final File from;
        @Nullable public final File to;

        Step(@Nullable File from, @Nullable File to) {
            this.from = from;
            this.to = to;
        }
    }

    /** Told of every change of the candidate, after it is on screen; the step to record. */
    public interface Listener {
        void onStep(@NonNull Step step);

        /**
         * The oldest candidate was dropped for the limit: {@code step} is the one that showed it
         * ({@code from} null, {@code to} its picture); the journal forgets it.
         */
        default void onDropped(@NonNull Step step) {
        }

        /**
         * Called right after {@link #onDropped}: the oldest candidate left is now the first one
         * after the committed picture, so its step is {@code from} null, {@code to} its picture.
         * The journal replaces that candidate's recorded step with it, so an undo past the
         * dropped picture lands on the committed one, as the screen does.
         */
        default void onRebased(@NonNull Step step) {
        }

        /**
         * Another set replaced Home's picture while candidates were pending: they are all gone and
         * the new picture is the committed one; the journal forgets every wallpaper step.
         */
        default void onAbandoned() {
        }
    }

    /** A lock-only set that landed while Home's restore did not: what was asked, so a retry can tell. */
    private static final class LockLanded {
        @NonNull final Candidate candidate;
        final int flags;
        @Nullable final String recordLock;

        LockLanded(@NonNull Candidate candidate, int flags, @Nullable String recordLock) {
            this.candidate = candidate;
            this.flags = flags;
            this.recordLock = recordLock;
        }

        boolean sameRequest(@NonNull Candidate c, int f, @Nullable String lock) {
            return candidate == c && flags == f
                && (recordLock == null ? lock == null : recordLock.equals(lock));
        }
    }

    /** How {@link #releaseHold} ended. */
    private enum Release {
        /** Nothing changed: the previous picture could not be put back. */
        FAILED,
        /** The previous picture is back on screen, but the record could not be removed (hold kept). */
        RESTORED_HELD,
        /** Restored (when asked) and the record and snapshot are gone. */
        DONE
    }

    @NonNull private final Port mPort;
    private final List<Candidate> mCandidates = new ArrayList<>();
    /** 0 is the committed picture; i is the i-th candidate (1-based). */
    private int mAt;
    /** The previous picture is kept aside and the record is on disk. */
    private boolean mHolding;
    /**
     * Cleanup state: a lock-only set landed but Home's restore did not. Until it is finished no
     * other step runs; a commit asking the same again only restores Home, a changed one sets again.
     */
    @Nullable private LockLanded mLockLanded;
    /** Read without the monitor, so installing or removing it never waits for a running step. */
    @Nullable private volatile Listener mListener;
    private final Object mListenerSwap = new Object();

    public PendingWallpaper(@NonNull Port port) {
        mPort = port;
    }

    /** Not on the engine's monitor: the main thread may install it while a step holds the engine. */
    public void setListener(@Nullable Listener listener) {
        synchronized (mListenerSwap) {
            mListener = listener;
        }
    }

    /** Removes {@code listener} when it is still the one installed (another may have replaced it). */
    public void clearListener(@NonNull Listener listener) {
        synchronized (mListenerSwap) {
            if (mListener == listener) mListener = null;
        }
    }

    @Nullable
    Listener listener() {
        return mListener;
    }

    /** Every candidate the engine still holds (for undo, redo and the one on screen), oldest first. */
    @NonNull
    public synchronized List<File> candidateFiles() {
        List<File> out = new ArrayList<>(mCandidates.size());
        for (Candidate c : mCandidates) out.add(c.picture);
        return out;
    }

    /**
     * The candidates Undo walks back through, oldest first: the one on screen is last; none when the
     * committed picture shows. Each is one step in the journal.
     */
    @NonNull
    public synchronized List<File> shownChain() {
        List<File> out = new ArrayList<>(mAt);
        for (int i = 0; i < mAt; i++) out.add(mCandidates.get(i).picture);
        return out;
    }

    /** Who made the candidates (an edit visit's owner), so a teardown settles only its own; null when none. */
    @Nullable private volatile Object mOwner;

    public void setOwner(@Nullable Object owner) {
        mOwner = owner;
    }

    @Nullable
    public Object owner() {
        return mOwner;
    }

    /** Whether a candidate is on the live screen and not committed. */
    public synchronized boolean isPending() {
        return candidate() != null;
    }

    /** The candidate on screen, or null when it is the committed picture. */
    @Nullable
    public synchronized File candidate() {
        File shown = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
        return isBefore(shown) ? null : shown;
    }

    public synchronized boolean canUndo() {
        return mAt > 0;
    }

    public synchronized boolean canRedo() {
        return mAt < mCandidates.size();
    }

    /**
     * Tries {@code picture} on the live screen; the candidates after the one on screen are
     * forgotten. {@code original} is the picture before framing, kept with the photo on commit.
     *
     * @return null on success, else {@code not_found} or {@code preview_failed}; the current
     *         picture is untouched
     */
    @Nullable
    public synchronized String show(@Nullable File picture, @Nullable File original) {
        boolean back = isBefore(picture);
        if (picture == null || (!back && picture != PHONE && !picture.isFile())) return "not_found";
        mPort.begin();
        try {
            if (!settle()) return "preview_failed";
            // The committed picture is on screen already: putting it back is no step.
            if (back && candidate() == null) return "not_pending";
            if (!display(picture)) return "preview_failed";
            File before = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
            while (mCandidates.size() > mAt) mCandidates.remove(mCandidates.size() - 1);
            mCandidates.add(new Candidate(picture, original));
            mAt++;
            if (mCandidates.size() > MAX_CANDIDATES) {
                Candidate dropped = mCandidates.remove(0);
                mAt--;
                Listener listener = mListener;
                if (listener != null) {
                    listener.onDropped(new Step(null, dropped.picture));
                    // The step that showed the next picture named the dropped one as its inverse.
                    listener.onRebased(new Step(null, mCandidates.get(0).picture));
                }
            }
            notifyStep(before, picture);
            return null;
        } finally {
            mPort.end();
        }
    }

    /** One step back: the candidate before, or the committed picture. False when there is none or it could not be shown. */
    public synchronized boolean undo() {
        mPort.begin();
        try {
            if (!settle() || mAt == 0) return false;
            File from = mCandidates.get(mAt - 1).picture;
            if (mAt == 1) {
                if (releaseHold(true) == Release.FAILED) return false;
            } else if (!put(mCandidates.get(mAt - 2).picture)) {
                return false;
            }
            mAt--;
            notifyStep(from, mAt > 0 ? mCandidates.get(mAt - 1).picture : null);
            return true;
        } finally {
            mPort.end();
        }
    }

    /** One step forward again. False when there is none or it could not be shown. */
    public synchronized boolean redo() {
        mPort.begin();
        try {
            if (!settle() || mAt >= mCandidates.size()) return false;
            File next = mCandidates.get(mAt).picture;
            if (!display(next)) return false;
            File from = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
            mAt++;
            notifyStep(from, next);
            return true;
        } finally {
            mPort.end();
        }
    }

    /**
     * Sets the candidate on screen on the phone, once ({@code flags} are {@code WallpaperManager}
     * flags, {@code recordLock} the stored Lock choice or null), and ends the pending state. A
     * Home commit keeps the candidate's original, or clears the old one when it has none or it
     * cannot be kept (Depth effects never cut a photo that is no longer on screen). A commit of
     * the Lock slot alone leaves Home's picture and original as they were: Home's previous
     * picture is put back. On failure nothing is lost: the candidate stays pending.
     *
     * @return null on success (also when nothing was pending), else the port's error name
     */
    @Nullable
    public synchronized String commit(int flags, @Nullable String recordLock) {
        mPort.begin();
        try {
            return commitLocked(flags, recordLock, false);
        } finally {
            mPort.end();
        }
    }

    /**
     * Sets the candidate on screen as the launcher's own picture only ({@link Port#commitAppOnly}):
     * a Home commit for the launcher, the phone's wallpapers untouched. As {@link #commit} otherwise.
     */
    @Nullable
    public synchronized String commitAppOnly() {
        mPort.begin();
        try {
            return commitLocked(FLAG_SYSTEM, null, true);
        } finally {
            mPort.end();
        }
    }

    /** {@link CommitPlan#flagsFor}'s answer for a set for the launcher alone ({@link #commitAppOnly}). */
    public static final int APP_ONLY = -1;

    /** Where the candidate on screen goes, decided inside the commit's transaction. */
    public interface CommitPlan {
        /**
         * The {@code WallpaperManager} flags to set {@code shown} with, or {@link #APP_ONLY}. Runs
         * under the commit's transaction ({@link Port#begin}), so a slot choice another wallpaper
         * write stored before it is read as it landed.
         */
        @WorkerThread int flagsFor(@NonNull File shown);
    }

    /** What {@link #commitShown} did. */
    public static final class Committed {
        /** The picture now set; null when nothing was set. */
        @Nullable public final File photo;
        /** Why the set failed; null when it landed or there was nothing to set. */
        @Nullable public final String error;

        Committed(@Nullable File photo, @Nullable String error) {
            this.photo = photo;
            this.error = error;
        }
    }

    /**
     * Done's commit: sets the candidate on screen where {@code plan} says, all in one transaction.
     * {@link Committed#photo} is null when nothing was set: no candidate was on screen, or a newer
     * Home set had replaced it (that set stays, untouched); the error then says whether a set failed.
     */
    @NonNull
    public synchronized Committed commitShown(@NonNull CommitPlan plan) {
        mPort.begin();
        try {
            dropStaleHold();
            File shown = candidate();
            if (shown == null) return new Committed(null, null);
            int flags = plan.flagsFor(shown);
            String error = flags == APP_ONLY ? commitLocked(FLAG_SYSTEM, null, true)
                : commitLocked(flags, null, false);
            return error == null ? new Committed(shown, null) : new Committed(null, error);
        } finally {
            mPort.end();
        }
    }

    @Nullable
    private String commitLocked(int flags, @Nullable String recordLock, boolean appOnly) {
        dropStaleHold();
        if (mAt == 0) return null;
        Candidate shown = mCandidates.get(mAt - 1);
        boolean home = (flags & FLAG_SYSTEM) != 0;
        if (home && !mPort.writeTxn(Txn.COMMITTING)) return "wallpaper_failed";
        boolean landedAlready = mLockLanded != null && mLockLanded.sameRequest(shown, flags, recordLock);
        if (!landedAlready) {
            String error = shown.picture == PHONE ? mPort.commitPhone()
                : appOnly ? mPort.commitAppOnly(shown.picture)
                : mPort.commitOnPhone(shown.picture, flags, recordLock);
            if (error != null) {
                // Failing to write this back is harmless: COMMITTING recovers as PREVIEWING does.
                if (home) mPort.writeTxn(Txn.PREVIEWING);
                return error;
            }
            // The engine's own set: the hold stays the committed picture's.
            mPort.holdTaken();
        }
        if (home) {
            // The set landed. If this write fails, a death before the next lines rolls the
            // launcher back to the picture it knew, as documented for COMMITTING.
            mPort.writeTxn(Txn.COMMITTED);
            if (shown.original == null || !mPort.keepOriginal(shown.original)) mPort.clearOriginal();
            // Recovery must not clear the original just settled; if this write fails it may, which
            // only costs the Depth effects of the photo, never the picture.
            mPort.writeTxn(Txn.ORIGINAL_KEPT);
            releaseHold(false);
            // The set is done: a record that survived is for the next start, not for this process.
            mHolding = false;
        } else {
            // Home's exact copy still wears the preview: put Home's own picture back. The lock
            // set has landed, so until Home is back the engine is in cleanup.
            if (!landedAlready) {
                mLockLanded = new LockLanded(shown, flags, recordLock);
                mPort.writeTxn(Txn.LOCK_SET);
            }
            if (releaseHold(true) == Release.FAILED) return "restore_failed";
        }
        mLockLanded = null;
        mCandidates.clear();
        mAt = 0;
        return null;
    }

    /**
     * Puts the committed picture back on the live screen and forgets every candidate (Revert, or
     * Back out of the card). True when nothing is left pending; false when the previous picture
     * could not be put back (the candidates are kept so it can be tried again). A record that
     * could not be removed stays held, with its snapshot, and the next step tries again.
     */
    public synchronized boolean discard() {
        mPort.begin();
        try {
            dropStaleHold();
            if (!mHolding) {
                mCandidates.clear();
                mAt = 0;
                mLockLanded = null;
                return true;
            }
            if (releaseHold(true) == Release.FAILED) return false;
            File from = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
            mCandidates.clear();
            mAt = 0;
            mLockLanded = null;
            if (from != null) notifyStep(from, null);
            return true;
        } finally {
            mPort.end();
        }
    }

    /**
     * A process that died mid-transaction left its record: see the table above for what each
     * state does. Call it once, early, from the process's start; true when it had something to
     * settle. A previous picture that cannot be put back stays, with its record, for the next
     * start to try again.
     */
    @WorkerThread
    public static boolean recoverAfterProcessDeath(@NonNull Port port) {
        port.begin();
        try {
            Txn txn = port.txn();
            if (txn == null) {
                // No record: a snapshot that was never completed into a preview.
                port.dropPrevious();
                return false;
            }
            if (txn == Txn.COMMITTED) {
                // The set landed; which original belongs to it is not known any more.
                port.clearOriginal();
            } else if (txn == Txn.ORIGINAL_KEPT) {
                // The set landed and its original was settled: both stay.
            } else if (!port.restorePrevious()) {
                return true;
            }
            // The record goes first: a snapshot without a record is harmless, a record without one is not.
            // A record that cannot be removed keeps its snapshot, for the next start.
            if (port.clearTxn()) port.dropPrevious();
            return true;
        } finally {
            port.end();
        }
    }

    /**
     * Before a step: drops a hold another set made stale, and finishes a lock-only commit's
     * cleanup (Home's restore). False when that cleanup still cannot finish: nothing else runs.
     */
    private boolean settle() {
        dropStaleHold();
        if (mLockLanded == null) return true;
        if (releaseHold(true) == Release.FAILED) return false;
        // The lock set is done and Home is back: the commit it belonged to is complete.
        mLockLanded = null;
        mCandidates.clear();
        mAt = 0;
        return true;
    }

    /**
     * Another set replaced Home's picture while a candidate was pending (launcherctl, a live
     * scene): the kept snapshot is no longer the committed picture, so putting it back would undo
     * that set. The hold, its record and every candidate go; the new picture stays.
     */
    private void dropStaleHold() {
        if (!mHolding || mPort.holdCurrent()) return;
        if (mPort.clearTxn()) mPort.dropPrevious();
        mHolding = false;
        boolean had = !mCandidates.isEmpty();
        mCandidates.clear();
        mAt = 0;
        mLockLanded = null;
        Listener listener = mListener;
        if (had && listener != null) listener.onAbandoned();
    }

    /**
     * Puts {@code picture} on screen, taking the snapshot first when none is held: snapshot,
     * record, then the picture; a failure at any step leaves the current picture as it was.
     */
    private boolean display(@NonNull File picture) {
        boolean fresh = !mHolding;
        if (fresh && adoptSurvivingSnapshot()) {
            // A record and its snapshot survived a failed recovery: they are this preview's hold.
            fresh = false;
        } else if (fresh) {
            if (!mPort.keepPrevious()) {
                mPort.dropPrevious();
                return false;
            }
            if (!mPort.writeTxn(Txn.PREVIEWING)) {
                mPort.dropPrevious();
                return false;
            }
            mHolding = true;
            mPort.holdTaken();
        }
        if (put(picture)) return true;
        // Nothing is on screen from us: undo the hold, unless that fails too (it is then kept).
        if (fresh) releaseHold(true);
        return false;
    }

    private boolean put(@NonNull File picture) {
        if (isBefore(picture)) return mPort.restorePrevious();
        return picture == PHONE ? mPort.showPhone() : mPort.showInApp(picture);
    }

    /**
     * An unresolved record whose recovery restores the previous picture (the screen may still wear
     * a candidate) means the snapshot on disk is the only copy of the committed picture: a new
     * preview keeps it as its hold instead of replacing it with a snapshot of the candidate.
     * COMMITTED and ORIGINAL_KEPT records name a set that landed, so their snapshot is stale and a
     * new one is taken. False when nothing was adopted.
     */
    private boolean adoptSurvivingSnapshot() {
        Txn txn = mPort.txn();
        if (txn == null || txn == Txn.COMMITTED || txn == Txn.ORIGINAL_KEPT) return false;
        // COMMITTING and LOCK_SET recover as PREVIEWING does, so the record stays as it is.
        mHolding = true;
        mPort.holdTaken();
        return true;
    }

    /**
     * Puts the previous picture back (when {@code restore}) and lets go of the record and the
     * copy. A record that cannot be removed keeps its snapshot and the hold, but the screen is
     * already back: {@link Release#RESTORED_HELD}, so the caller moves to the committed picture.
     */
    @NonNull
    private Release releaseHold(boolean restore) {
        if (restore && !mPort.restorePrevious()) return Release.FAILED;
        // The record goes first, and a record that survives keeps its snapshot with it.
        if (!mPort.clearTxn()) return restore ? Release.RESTORED_HELD : Release.FAILED;
        mPort.dropPrevious();
        mHolding = false;
        return Release.DONE;
    }

    private void notifyStep(@Nullable File from, @Nullable File to) {
        Listener listener = mListener;
        if (listener != null) listener.onStep(new Step(from, to));
    }
}
