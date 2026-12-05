package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredTaps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The making screen's tap tool as plain state: the automatic subject at preview size, each tap's
 * object by tap id, the draft, and the front last shown. The screen runs the model and the combine
 * off the main thread and hands the answers back here; this decides what they change. Main thread.
 */
final class LayeredTapSession {

    /** A tap the screen runs now: its object is saved under {@link #tap}'s id. */
    static final class Run {
        @NonNull final LayeredTaps.Tap tap;

        Run(@NonNull LayeredTaps.Tap tap) {
            this.tap = tap;
        }
    }

    /** The front to make from the taps as they stand, on any thread. */
    static final class Plan {
        @NonNull private final byte[] auto;
        final int width;
        final int height;
        @NonNull private final List<LayeredTaps.Tap> taps;
        @NonNull private final List<byte[]> objects;

        Plan(@NonNull byte[] auto, int width, int height, @NonNull List<LayeredTaps.Tap> taps,
             @NonNull List<byte[]> objects) {
            this.auto = auto;
            this.width = width;
            this.height = height;
            this.taps = taps;
            this.objects = objects;
        }

        /** The front: a new plane; the automatic subject is never written. */
        @NonNull
        byte[] make() {
            return LayeredTaps.combine(auto, width, height, taps, objects);
        }
    }

    @NonNull private final byte[] mAuto;
    private final int mWidth;
    private final int mHeight;
    @NonNull private final Map<Integer, byte[]> mObjects;
    @NonNull private final LayeredTapDraft mDraft;
    /** The front last shown, or null while it is the automatic subject. */
    @Nullable private byte[] mShown;

    LayeredTapSession(@NonNull byte[] auto, int width, int height, @NonNull Map<Integer, byte[]> objects,
                      @NonNull LayeredTapDraft draft) {
        mAuto = auto;
        mWidth = width;
        mHeight = height;
        mObjects = new HashMap<>(objects);
        mDraft = draft;
    }

    @NonNull
    LayeredTapDraft draft() {
        return mDraft;
    }

    int width() {
        return mWidth;
    }

    int height() {
        return mHeight;
    }

    /**
     * A tap at {@code (x, y)} (0..1): the run to start now, or null when one runs (this one waits).
     * Whether it adds or removes is read from the front as last shown.
     */
    @Nullable
    Run offer(float x, float y) {
        return mDraft.offer(x, y) ? start(x, y) : null;
    }

    /** Starts the waiting point {@link #finish} handed back. */
    @NonNull
    Run start(float x, float y) {
        byte[] front = mShown != null ? mShown : mAuto;
        boolean add = !LayeredTaps.inFront(front, mWidth, mHeight, x, y);
        return new Run(new LayeredTaps.Tap(mDraft.takeId(), x, y, add));
    }

    /**
     * The run ended with {@code object} at the automatic plane's size (null: it found nothing).
     * Returns the waiting point to start next, or null.
     */
    @Nullable
    LayeredTapDraft.Point finish(@NonNull Run run, @Nullable byte[] object) {
        if (object != null) mObjects.put(run.tap.id, object);
        return mDraft.finished(object != null ? run.tap : null);
    }

    boolean undo() {
        return mDraft.undo();
    }

    boolean reset() {
        return mDraft.reset();
    }

    /** What the front is made from now. */
    @NonNull
    Plan plan() {
        List<LayeredTaps.Tap> taps = mDraft.taps();
        List<byte[]> objects = new ArrayList<>(taps.size());
        for (LayeredTaps.Tap tap : taps) objects.add(mObjects.get(tap.id));
        return new Plan(mAuto, mWidth, mHeight, taps, objects);
    }

    /** The bytes the session's planes hold: the automatic subject, the objects and the front last shown. */
    long heldBytes() {
        long bytes = mAuto.length;
        for (byte[] object : mObjects.values()) bytes += object == null ? 0 : object.length;
        if (mShown != null) bytes += mShown.length;
        return bytes;
    }

    /** The newest plan's front is on screen. */
    void shown(@NonNull byte[] front) {
        mShown = front;
    }
}
