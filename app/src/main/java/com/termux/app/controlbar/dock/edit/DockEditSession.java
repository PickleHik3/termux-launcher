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
    }

    @NonNull private final DockLayouts mStart;
    @NonNull private final DockLayouts mShipped;
    @NonNull private final Sink mSink;
    @NonNull private final ArrayDeque<DockLayouts> mUndo = new ArrayDeque<>();
    @NonNull private DockLayouts mCurrent;

    /**
     * @param layouts the layouts when the editor opened
     * @param shipped the shipped layouts, which each layout's Reset goes back to
     */
    public DockEditSession(@NonNull DockLayouts layouts, @NonNull DockLayouts shipped, @NonNull Sink sink) {
        mStart = layouts;
        mCurrent = layouts;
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

    /** Takes back the last step: null when done, else why not (nothing to undo, or the store refused). */
    @Nullable
    public String undo() {
        DockLayouts previous = mUndo.peekLast();
        if (previous == null) return "There is nothing to undo.";
        if (!mSink.save(previous)) return REFUSED_BY_SINK;
        mUndo.removeLast();
        mCurrent = previous;
        return null;
    }

    /** Whether the layouts differ from what was there when the editor opened. */
    public boolean dirty() {
        return !mCurrent.equals(mStart);
    }

    /** Puts back what was there at the start, as one step Undo can take back; null when done. */
    @Nullable
    public String revert() {
        if (!dirty()) return null;
        return commit(mStart);
    }

    @Nullable
    private String commit(@NonNull DockLayouts next) {
        if (!mSink.save(next)) return REFUSED_BY_SINK;
        mUndo.addLast(mCurrent);
        while (mUndo.size() > MAX_UNDO_STEPS) mUndo.removeFirst();
        mCurrent = next;
        return null;
    }

    private static final String REFUSED_BY_SINK = "The Dock could not be saved. Nothing was changed.";
}
