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
 * <p><b>Process death.</b> While a candidate is pending, Android's wallpaper is still the last
 * committed one: only {@link Port#commitOnPhone} ever touches it. The launcher's own screen,
 * though, wears the candidate (the app-only picture, kept in its files), so a process that dies
 * pending would come back wearing it. {@link Port#markPending} leaves a marker on disk first, and
 * {@link #recoverAfterProcessDeath} (the activity calls it on start) puts the previous picture
 * back, unless a commit had already landed.</p>
 *
 * <p><b>Undo.</b> Each {@code show} is one step with an inverse: its undo shows the picture
 * before it (the committed one for the first), its redo shows it again. The Undo journal drives a
 * domain by calling {@link #undo}/{@link #redo} and {@link #discard} for Revert; {@link
 * #setListener} tells it of each step so it can record one. A step the journal has dropped is
 * simply never undone. At most {@link #MAX_CANDIDATES} candidates are kept; past that the oldest
 * stops being an undo target (undo then lands on the committed picture, skipping it).</p>
 *
 * <p>Disk: one copy of the previous picture ({@link Port#keepPrevious}), and the candidates' own
 * files, which the caller owns and keeps until {@link #commit} or {@link #discard} (the picker's
 * framed photos). Memory: no bitmaps at all; the screen decodes what it draws.</p>
 *
 * <p>Every method blocks (file copies, the system set) and is synchronised: call them off the main
 * thread, and tell the screen to re-read its picture when one returns true.</p>
 */
public final class PendingWallpaper {

    /** Most candidates kept for undo. */
    public static final int MAX_CANDIDATES = 12;

    /** What the engine needs from the files and the system; fakes in tests. */
    public interface Port {
        /** Copies the picture on screen now (and what describes it) aside, replacing any earlier copy. False when it could not. */
        @WorkerThread boolean keepPrevious();

        /** Puts {@code picture} on the launcher's own screen only; no system call. False when it could not. */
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

        /** Keeps {@code original} (the picture before framing) as the current photo's original. */
        @WorkerThread void keepOriginal(@NonNull File original);

        /** Writes or removes the marker that says a candidate is on the launcher's screen. */
        @WorkerThread void markPending(boolean pending);

        /** Whether the marker is on disk (a pending set a dead process left). */
        @WorkerThread boolean markerPresent();

        /** Whether a commit's system set landed (the launcher's own screen no longer wears a candidate). */
        @WorkerThread boolean commitLanded();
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
    }

    @NonNull private final Port mPort;
    private final List<Candidate> mCandidates = new ArrayList<>();
    /** 0 is the committed picture; i is the i-th candidate (1-based). */
    private int mAt;
    /** The previous picture is kept aside and the marker is on disk. */
    private boolean mHolding;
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
     * @return null on success, else {@code not_found} or {@code preview_failed}; nothing has changed
     */
    @Nullable
    public synchronized String show(@Nullable File picture, @Nullable File original) {
        if (picture == null || !picture.isFile()) return "not_found";
        boolean fresh = !mHolding;
        if (fresh) {
            // The marker first: whatever the previous copy's fate, a death after this recovers.
            mPort.markPending(true);
            if (!mPort.keepPrevious()) {
                mPort.markPending(false);
                return "preview_failed";
            }
            mHolding = true;
        }
        if (!mPort.showInApp(picture)) {
            if (fresh) releaseHold(false);
            return "preview_failed";
        }
        File before = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
        while (mCandidates.size() > mAt) mCandidates.remove(mCandidates.size() - 1);
        mCandidates.add(new Candidate(picture, original));
        mAt++;
        if (mCandidates.size() > MAX_CANDIDATES) {
            mCandidates.remove(0);
            mAt--;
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
        boolean fresh = !mHolding;
        if (fresh) {
            mPort.markPending(true);
            if (!mPort.keepPrevious()) {
                mPort.markPending(false);
                return false;
            }
            mHolding = true;
        }
        if (!mPort.showInApp(next)) {
            if (fresh) releaseHold(false);
            return false;
        }
        File from = mAt > 0 ? mCandidates.get(mAt - 1).picture : null;
        mAt++;
        notifyStep(from, next);
        return true;
    }

    /**
     * Sets the candidate on screen on the phone, once ({@code flags} are {@code WallpaperManager}
     * flags, {@code recordLock} the stored Lock choice or null), keeps its original, and ends the
     * pending state. On failure nothing is lost: the candidate stays pending.
     *
     * @return null on success (also when nothing was pending), else the port's error name
     */
    @Nullable
    public synchronized String commit(int flags, @Nullable String recordLock) {
        if (mAt == 0) return null;
        Candidate shown = mCandidates.get(mAt - 1);
        String error = mPort.commitOnPhone(shown.picture, flags, recordLock);
        if (error != null) return error;
        if (shown.original != null) mPort.keepOriginal(shown.original);
        releaseHold(false);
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
     * A process that died while a candidate was pending left the marker: its previous picture goes
     * back unless a commit landed first. Call it once, early, from the activity's start; true when
     * it had something to settle.
     */
    @WorkerThread
    public static boolean recoverAfterProcessDeath(@NonNull Port port) {
        if (!port.markerPresent()) return false;
        // A copy that cannot be put back stays, with its marker, for the next start to try again.
        if (!port.commitLanded() && !port.restorePrevious()) return true;
        port.dropPrevious();
        port.markPending(false);
        return true;
    }

    /** Puts the previous picture back (when {@code restore}) and lets go of the copy and the marker. */
    private boolean releaseHold(boolean restore) {
        if (restore && !mPort.restorePrevious()) return false;
        mPort.dropPrevious();
        mPort.markPending(false);
        mHolding = false;
        return true;
    }

    private void notifyStep(@Nullable File from, @Nullable File to) {
        Listener listener = mListener;
        if (listener != null) listener.onStep(new Step(from, to));
    }
}
