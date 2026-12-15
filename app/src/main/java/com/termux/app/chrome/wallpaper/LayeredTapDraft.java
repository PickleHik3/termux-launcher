package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredTaps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The making screen's taps before Apply: the list as it stands, the tap running (at most one) and
 * the one waiting (at most one; a newer tap replaces it, so taps never pile up). Undo drops the
 * last tap and reset drops them all; both change only the list. Ids only grow, past every id the
 * saved taps used, so a new tap never writes over an object the saved front still names. Pure; the
 * screen runs what it answers.
 */
public final class LayeredTapDraft {

    /** A point waiting for its turn (0..1 across the photo). */
    public static final class Point {
        public final float x;
        public final float y;

        public Point(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    @NonNull private final List<LayeredTaps.Tap> mSaved;
    @NonNull private final List<LayeredTaps.Tap> mTaps;
    private int mNextId;
    private boolean mRunning;
    /** A reset came while a tap ran: that tap is not added when it ends. */
    private boolean mDropRunning;
    @Nullable private Point mWaiting;

    /** A draft opening on {@code saved}, with {@code current} as the list (the saved one unless restored). */
    public LayeredTapDraft(@NonNull List<LayeredTaps.Tap> saved, @NonNull List<LayeredTaps.Tap> current,
                           int nextId) {
        mSaved = new ArrayList<>(saved);
        mTaps = new ArrayList<>(current);
        mNextId = Math.max(nextId, Math.max(LayeredTaps.nextId(saved), LayeredTaps.nextId(current)));
    }

    @NonNull
    public List<LayeredTaps.Tap> taps() {
        return Collections.unmodifiableList(new ArrayList<>(mTaps));
    }

    public int nextId() {
        return mNextId;
    }

    /** True when the list differs from what is saved: Apply has the front to make again. */
    public boolean changed() {
        return !mTaps.equals(mSaved);
    }

    public boolean running() {
        return mRunning;
    }

    public boolean canUndo() {
        return !mTaps.isEmpty();
    }

    public boolean full() {
        return mTaps.size() >= LayeredTaps.MAX_TAPS;
    }

    /**
     * A tap on the preview: true when it starts now (the caller runs it and calls {@link #finished}
     * when it ends); false when one is running, and this one waits in place of any that waited.
     */
    public boolean offer(float x, float y) {
        if (mRunning) {
            mWaiting = new Point(x, y);
            return false;
        }
        mRunning = true;
        return true;
    }

    /** The id the running tap's object is saved under; taken once per run. */
    public int takeId() {
        return mNextId++;
    }

    /**
     * The running tap ended; {@code done} is the tap to add when it changed the front (null when it
     * failed). Returns the waiting point to start next (the caller then runs it), or null.
     */
    @Nullable
    public Point finished(@Nullable LayeredTaps.Tap done) {
        if (done != null && !full() && !mDropRunning) mTaps.add(done);
        mDropRunning = false;
        Point next = mWaiting;
        mWaiting = null;
        mRunning = next != null;
        return next;
    }

    /**
     * The list becomes {@code taps} (an Undo step of edit mode put it back); a tap running is
     * dropped when it ends and the waiting one never runs.
     */
    public void restore(@NonNull List<LayeredTaps.Tap> taps) {
        mTaps.clear();
        mTaps.addAll(taps);
        mWaiting = null;
        if (mRunning) mDropRunning = true;
    }

    /** Drops tap {@code index}, which a later tap took back; false when there is none. */
    public boolean remove(int index) {
        if (index < 0 || index >= mTaps.size()) return false;
        mTaps.remove(index);
        return true;
    }

    /** Drops the last tap; false when there is none. */
    public boolean undo() {
        if (mTaps.isEmpty()) return false;
        mTaps.remove(mTaps.size() - 1);
        return true;
    }

    /**
     * Back to the automatic subject; false when it already was. The tap running is dropped when it
     * ends and the waiting one never runs, so nothing tapped before the reset comes back after it.
     */
    public boolean reset() {
        boolean changed = !mTaps.isEmpty() || mRunning || mWaiting != null;
        mTaps.clear();
        mWaiting = null;
        if (mRunning) mDropRunning = true;
        return changed;
    }
}
