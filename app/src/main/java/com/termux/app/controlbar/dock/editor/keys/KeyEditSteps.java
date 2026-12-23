package com.termux.app.controlbar.dock.editor.keys;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;
import com.termux.app.terminal.inappkeyboard.KeyEdits;

/**
 * The key card's Undo: each change to the keys is one step of edit mode's history, holding the
 * edits as they were before it. Revert puts back the edits edit mode opened with. Steps live in
 * memory; a rebuild of the window under edit mode parks them for the rebuilt window's steps.
 */
public final class KeyEditSteps implements EditJournal.Domain {

    public static final String DOMAIN = "keys";

    /** Where the edits are kept: reading them, and storing them so the keyboard shows them. */
    public interface Store {
        @NonNull KeyEdits read();

        void write(@NonNull KeyEdits edits);
    }

    @NonNull private final Store mStore;
    private final StepStack<KeyEdits> mSteps = new StepStack<>();
    @Nullable private EditJournal mJournal;
    /** The edits when edit mode opened; what Revert puts back. */
    @NonNull private KeyEdits mOpened = KeyEdits.NONE;

    public KeyEditSteps(@NonNull Store store) {
        mStore = store;
    }

    /** Where the edits are kept. */
    @NonNull
    Store store() {
        return mStore;
    }

    /**
     * The visit's steps and opening edits, kept over a rebuild of the window for the steps the
     * rebuilt window makes ({@link #park}, taken back in {@link #attach}).
     */
    @Nullable private static Parked sParked;

    private static final class Parked {
        @NonNull final KeyEdits opened;
        @NonNull final StepStack<KeyEdits> steps;

        Parked(@NonNull KeyEdits opened, @NonNull StepStack<KeyEdits> steps) {
            this.opened = opened;
            this.steps = steps;
        }
    }

    /** Edit mode is carried over a rebuild of the window: keep this visit for the next window's steps. */
    public void park() {
        sParked = mJournal == null ? null : new Parked(mOpened, mSteps.copy());
    }

    /** Edit mode opened ({@code journal}) or closed (null). */
    public void attach(@Nullable EditJournal journal) {
        if (mJournal != null) mJournal.unregister(this);
        mJournal = journal;
        mSteps.clear();
        if (journal != null) {
            // Taken only by a window that opens edit mode: the old window's leaving keeps it.
            Parked parked = sParked;
            sParked = null;
            // A rebuilt window's visit: what was parked over the rebuild is this visit's.
            if (parked != null && journal.awaits(DOMAIN)) {
                mOpened = parked.opened;
                mSteps.copyFrom(parked.steps);
            } else {
                mOpened = mStore.read();
            }
            journal.register(this);
        }
    }

    /** The edits now. */
    @NonNull
    public KeyEdits edits() {
        return mStore.read();
    }

    /** Stores {@code after} as one step; nothing when it changes nothing. */
    public void change(@NonNull KeyEdits after) {
        KeyEdits before = mStore.read();
        if (before.equals(after)) return;
        mStore.write(after);
        long token = mSteps.push(before);
        if (mJournal != null) mJournal.recorded(this, token);
    }

    @NonNull @Override public String id() {
        return DOMAIN;
    }

    @Override public boolean hasStep(long token) {
        return mSteps.has(token);
    }

    @Override public boolean undoLast() {
        KeyEdits before = mSteps.removeLast();
        if (before == null) return false;
        mStore.write(before);
        return true;
    }

    @Override public boolean revertAsStep() {
        change(mOpened);
        return true;
    }

    @Override public boolean revertAll() {
        mSteps.clear();
        if (!mStore.read().equals(mOpened)) mStore.write(mOpened);
        return true;
    }

    @Override public void forget(long token) {
        mSteps.forget(token);
    }

    @Override public boolean survivesRebuild() {
        // Under edit mode the visit's steps are parked over the rebuild (park, then attach).
        return true;
    }
}
