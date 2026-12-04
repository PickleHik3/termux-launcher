package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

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
 * domain by calling {@link #undo}/{@link #redo} and {@link #discard} for Revert; {@link
 * #setListener} tells it of each step so it can record one. At most {@link #MAX_CANDIDATES}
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
     * Most candidates kept for undo. Candidates are caller-owned files, so this holds no pixels;
     * it matches the edit journal's bound (wave 2 points both at one constant).
     */
    public static final int MAX_CANDIDATES = 50;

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

        /** Puts the kept previous picture back on the launcher's own screen. False when it could not. */
        @WorkerThread boolean restorePrevious();

        /** Deletes the kept previous picture. */
        @WorkerThread void dropPrevious();

        /**
         * The one system set of {@code picture} with the lock copy and the recents entry, as the
         * picker's Apply did; null on success, else an error name.
         */
        @WorkerThread @Nullable String commitOnPhone(@NonNull File picture, int flags, @Nullable String recordLock);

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
    }

    @NonNull private final Port mPort;
    private final List<Candidate> mCandidates = new ArrayList<>();
    /** 0 is the committed picture; i is the i-th candidate (1-based). */
    private int mAt;
    /** The previous picture is kept aside and the record is on disk. */
    private boolean mHolding;
    /** The candidate whose lock-only set landed but whose Home restore did not. */
    @Nullable private Candidate mLockLanded;
    @Nullable private Listener mListener;

    public PendingWallpaper(@NonNull Port port) {
        mPort = port;
    }

    public synchronized void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    /** Whether a candidate is on the live screen and not committed. */
    public synchronized boolean isPending() {
        return mAt > 0;
    }

    /** The candidate on screen, or null when it is the committed picture. */
    @Nullable
    public synchronized File candidate() {
        return mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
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
        if (picture == null || !picture.isFile()) return "not_found";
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
    }

    /** One step back: the candidate before, or the committed picture. False when there is none or it could not be shown. */
    public synchronized boolean undo() {
        if (mAt == 0) return false;
        File from = mCandidates.get(mAt - 1).picture;
        if (mAt == 1) {
            if (!releaseHold(true)) return false;
        } else if (!mPort.showInApp(mCandidates.get(mAt - 2).picture)) {
            return false;
        }
        mAt--;
        notifyStep(from, mAt > 0 ? mCandidates.get(mAt - 1).picture : null);
        return true;
    }

    /** One step forward again. False when there is none or it could not be shown. */
    public synchronized boolean redo() {
        if (mAt >= mCandidates.size()) return false;
        File next = mCandidates.get(mAt).picture;
        if (!display(next)) return false;
        File from = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
        mAt++;
        notifyStep(from, next);
        return true;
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
        if (mAt == 0) return null;
        Candidate shown = mCandidates.get(mAt - 1);
        boolean home = (flags & FLAG_SYSTEM) != 0;
        if (home && !mPort.writeTxn(Txn.COMMITTING)) return "wallpaper_failed";
        if (home || mLockLanded != shown) {
            String error = mPort.commitOnPhone(shown.picture, flags, recordLock);
            if (error != null) {
                // Failing to write this back is harmless: COMMITTING recovers as PREVIEWING does.
                if (home) mPort.writeTxn(Txn.PREVIEWING);
                return error;
            }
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
            // set has landed, so a retry only does this.
            if (mLockLanded != shown) {
                mLockLanded = shown;
                mPort.writeTxn(Txn.LOCK_SET);
            }
            if (!releaseHold(true)) return "restore_failed";
        }
        mLockLanded = null;
        mCandidates.clear();
        mAt = 0;
        return null;
    }

    /**
     * Puts the committed picture back on the live screen and forgets every candidate (Revert, or
     * Back out of the card). True when nothing is left pending; false when the previous picture
     * could not be put back (the candidates are kept so it can be tried again).
     */
    public synchronized boolean discard() {
        if (!mHolding) {
            mCandidates.clear();
            mAt = 0;
            return true;
        }
        if (!releaseHold(true)) return false;
        File from = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
        mCandidates.clear();
        mAt = 0;
        if (from != null) notifyStep(from, null);
        return true;
    }

    /**
     * A process that died mid-transaction left its record: see the table above for what each
     * state does. Call it once, early, from the process's start; true when it had something to
     * settle. A previous picture that cannot be put back stays, with its record, for the next
     * start to try again.
     */
    @WorkerThread
    public static boolean recoverAfterProcessDeath(@NonNull Port port) {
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
        }
        if (mPort.showInApp(picture)) return true;
        // Nothing is on screen from us: undo the hold, unless that fails too (it is then kept).
        if (fresh) releaseHold(true);
        return false;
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
        return true;
    }

    /** Puts the previous picture back (when {@code restore}) and lets go of the record and the copy. */
    private boolean releaseHold(boolean restore) {
        if (restore && !mPort.restorePrevious()) return false;
        // The record goes first, and a record that survives keeps its snapshot with it.
        if (!mPort.clearTxn()) return false;
        mPort.dropPrevious();
        mHolding = false;
        return true;
    }

    private void notifyStep(@Nullable File from, @Nullable File to) {
        Listener listener = mListener;
        if (listener != null) listener.onStep(new Step(from, to));
    }
}
