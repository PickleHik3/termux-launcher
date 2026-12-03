package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayouts;

import java.util.ArrayDeque;

/**
 * One opening of the Dock editor: what was there ({@link #start}), what is there now
 * ({@link #current}) and the steps Undo holds. Changes apply at once through a {@link Sink}; a
 * step the sink refuses is rolled back and reported as a refusal. Revert puts back what was there
 * at the start, and is itself a step Undo can take back. Not thread-safe: the screen's thread owns it.
 */
public final class DockEditSession {

    /** How many steps Undo holds; the oldest is let go past it. */
    public static final int MAX_UNDO_STEPS = 50;

    /** Where a step goes: the store. */
    public interface Sink {
        /** Saves {@code layouts}; false when the store refuses them, with nothing changed. */
        boolean save(@NonNull DockLayouts layouts);

        /** What the store holds now, which can change while the editor is open. */
        @NonNull
        DockLayouts live();
    }

    @NonNull private DockLayouts mStart;
    @NonNull private final DockLayouts mShipped;
    @NonNull private final Sink mSink;
    @NonNull private final ArrayDeque<DockLayouts> mUndo = new ArrayDeque<>();
    private int mPosition;
    @NonNull private DockLayouts mCurrent;
    /** What this session last loaded or saved: the store holding anything else means it changed elsewhere. */
    @NonNull private DockLayouts mKnown;

    /**
     * @param layouts the layouts when the editor opened
     * @param shipped the shipped layouts, which each layout's Reset goes back to
     */
    public DockEditSession(@NonNull DockLayouts layouts, @NonNull DockLayouts shipped, @NonNull Sink sink) {
        mStart = layouts;
        mCurrent = layouts;
        mKnown = layouts;
        mShipped = shipped;
        mSink = sink;
    }

    @NonNull
    public DockLayouts start() {
        return mStart;
    }

    @NonNull
    public DockLayouts current() {
        return mCurrent;
    }

    /** The shipped layouts, for {@link DockEdit#reset}. */
    @NonNull
    public DockLayouts shipped() {
        return mShipped;
    }

    /**
     * Applies a step: null when it worked, else the plain refusal (the operation's own, or the
     * store's), with nothing changed. A step that changes nothing is not kept for Undo.
     */
    @Nullable
    public String apply(@Nullable DockEdit.Result result) {
        String moved = syncWithStore();
        if (moved != null) return moved;
        if (result == null) return "There is nothing to change.";
        DockLayouts next = result.layouts();
        if (next == null) return result.message() == null ? "That change is not allowed." : result.message();
        if (next.equals(mCurrent)) return null;
        return commit(next);
    }

    /** Whether Undo has a step to take back. */
    public boolean canUndo() {
        return !mUndo.isEmpty();
    }

    /** How many steps Undo holds. */
    public int changes() {
        return mUndo.size();
    }

    /**
     * Where the session stands in its steps: one more for each edit, one less for each Undo, and 0
     * again when the session restarts. Unlike {@link #changes} it does not stop at the history's
     * bound, so a place noted earlier still compares after old steps were dropped.
     */
    public int position() {
        return mPosition;
    }

    /** Takes back the last step: null when done, else why not (nothing to undo, or the store refused). */
    @Nullable
    public String undo() {
        String moved = syncWithStore();
        if (moved != null) return moved;
        DockLayouts previous = mUndo.peekLast();
        if (previous == null) return "There is nothing to undo.";
        if (!mSink.save(previous)) return REFUSED_BY_SINK;
        mUndo.removeLast();
        mPosition--;
        mCurrent = previous;
        mKnown = previous;
        return null;
    }

    /** Whether the layouts differ from what was there when the editor opened. */
    public boolean dirty() {
        return !mCurrent.equals(mStart);
    }

    /** Puts back what was there at the start, as one step Undo can take back; null when done. */
    @Nullable
    public String revert() {
        String moved = syncWithStore();
        if (moved != null) return moved;
        if (!dirty()) return null;
        return commit(mStart);
    }

    @Nullable
    private String commit(@NonNull DockLayouts next) {
        if (!mSink.save(next)) return REFUSED_BY_SINK;
        mUndo.addLast(mCurrent);
        while (mUndo.size() > MAX_UNDO_STEPS) mUndo.removeFirst();
        mPosition++;
        mCurrent = next;
        mKnown = next;
        return null;
    }

    /**
     * When the store no longer holds what this session saved or loaded (a layout followed a
     * setting that changed, or a file was applied), takes what it holds now as the current state:
     * Undo history is cleared, the count restarts at 0 and {@link #start} becomes those layouts, so
     * Revert has nothing to go back to. Nothing is saved. Returns the message, or null when in step.
     */
    @Nullable
    private String syncWithStore() {
        DockLayouts live = mSink.live();
        if (live.equals(mKnown)) return null;
        mUndo.clear();
        mPosition = 0;
        mStart = live;
        mCurrent = live;
        mKnown = live;
        return CHANGED_ELSEWHERE;
    }

    private static final String CHANGED_ELSEWHERE = "The Dock was changed elsewhere. The editor now shows it.";

    private static final String REFUSED_BY_SINK = "The Dock could not be saved. Nothing was changed.";
}
