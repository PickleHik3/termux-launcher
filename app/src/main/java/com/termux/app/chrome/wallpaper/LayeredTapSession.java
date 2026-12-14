package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredTaps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The tap tool as plain state: the subject found at preview size (none where the make found none),
 * the base the taps stand on now (that subject, or the depth map cut at a level), each tap's object
 * by tap id, the draft, and the front last shown. The screen runs the model and the combine off
 * the main thread and hands the answers back here; this decides what they change. Main thread.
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
        @Nullable private final byte[] auto;
        final int width;
        final int height;
        @NonNull private final List<LayeredTaps.Tap> taps;
        @NonNull private final List<byte[]> objects;

        Plan(@Nullable byte[] auto, int width, int height, @NonNull List<LayeredTaps.Tap> taps,
             @NonNull List<byte[]> objects) {
            this.auto = auto;
            this.width = width;
            this.height = height;
            this.taps = taps;
            this.objects = objects;
        }

        /** The front over the subject found: a new plane; the subject is never written. */
        @NonNull
        byte[] make() {
            if (auto == null) throw new IllegalStateException("no subject was found for this photo");
            return LayeredTaps.combine(auto, width, height, taps, objects);
        }

        /** The front over {@code base} (this plan's size): a new plane; {@code base} is never written. */
        @NonNull
        byte[] makeOver(@NonNull byte[] base) {
            return LayeredTaps.combine(base, width, height, taps, objects);
        }
    }

    @Nullable private final byte[] mAuto;
    /** The base the front last shown stands on; the subject found until {@link #shown(byte[], byte[])} says another. */
    @Nullable private byte[] mBase;
    private final int mWidth;
    private final int mHeight;
    @NonNull private final Map<Integer, byte[]> mObjects;
    @NonNull private final LayeredTapDraft mDraft;
    /** The front last shown, or null while it is the automatic subject. */
    @Nullable private byte[] mShown;

    LayeredTapSession(@Nullable byte[] auto, int width, int height, @NonNull Map<Integer, byte[]> objects,
                      @NonNull LayeredTapDraft draft) {
        mAuto = auto;
        mBase = auto;
        mWidth = width;
        mHeight = height;
        mObjects = new HashMap<>(objects);
        mDraft = draft;
    }

    @NonNull
    LayeredTapDraft draft() {
        return mDraft;
    }

    /** The subject the make found, or null where it found none. */
    @Nullable
    byte[] found() {
        return mAuto;
    }

    int width() {
        return mWidth;
    }

    int height() {
        return mHeight;
    }

    /**
     * A tap at {@code (x, y)} (0..1): the run to start now, or null when one runs (this one waits).
     * Whether it adds or removes is read from the front as the taps stand.
     */
    @Nullable
    Run offer(float x, float y) {
        return mDraft.offer(x, y) ? start(x, y) : null;
    }

    /** Starts the waiting point {@link #finish} handed back. */
    @NonNull
    Run start(float x, float y) {
        return new Run(new LayeredTaps.Tap(mDraft.takeId(), x, y, !inFront(x, y)));
    }

    /**
     * Whether {@code (x, y)} is in front as the taps stand now, read from the base and the taps
     * themselves: a tap that waited behind another is judged with that one's object in, before the
     * screen has shown it. The front last shown answers while no base is known.
     */
    private boolean inFront(float x, float y) {
        byte[] base = mBase;
        if (base == null) return mShown != null && LayeredTaps.inFront(mShown, mWidth, mHeight, x, y);
        List<LayeredTaps.Tap> taps = mDraft.taps();
        List<byte[]> objects = new ArrayList<>(taps.size());
        for (LayeredTaps.Tap tap : taps) objects.add(mObjects.get(tap.id));
        return LayeredTaps.frontAt(base, mWidth, mHeight, taps, objects, x, y);
    }

    /**
     * The waiting point {@link #finish} handed back: the run to start for it, or null when it
     * landed on what a tap changed (the tap just finished included) and took that tap back instead.
     */
    @Nullable
    Run next(@NonNull LayeredTapDraft.Point point) {
        // Nothing runs for a tap that takes one back, nor for one the list has no room for (its
        // object would be dropped when found): the draft is told its turn is over.
        if (takeBack(point.x, point.y) || mDraft.full()) {
            mDraft.finished(null);
            return null;
        }
        return start(point.x, point.y);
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

    /**
     * A tap at {@code (x, y)} (0..1) on a place an earlier tap changed takes that tap back whole
     * ({@link LayeredTaps#undoneBy}), with no model run: true when it did, and the draft's list is
     * one tap shorter. False when the tap is one of its own, for {@link #offer}.
     */
    boolean takeBack(float x, float y) {
        byte[] base = mBase;
        if (base == null) return false;
        List<LayeredTaps.Tap> taps = mDraft.taps();
        List<byte[]> objects = new ArrayList<>(taps.size());
        for (LayeredTaps.Tap tap : taps) objects.add(mObjects.get(tap.id));
        return mDraft.remove(LayeredTaps.undoneBy(base, mWidth, mHeight, taps, objects, x, y));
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

    /** The bytes the session's planes hold: the subject found, a base that is not it, the objects and the front last shown. */
    long heldBytes() {
        long bytes = mAuto == null ? 0L : mAuto.length;
        if (mBase != null && mBase != mAuto) bytes += mBase.length;
        for (byte[] object : mObjects.values()) bytes += object == null ? 0 : object.length;
        if (mShown != null) bytes += mShown.length;
        return bytes;
    }

    /** The newest plan's front is on screen. */
    void shown(@NonNull byte[] front) {
        mShown = front;
    }

    /** The newest plan's front, made over {@code base}, is on screen. */
    void shown(@NonNull byte[] front, @NonNull byte[] base) {
        mShown = front;
        mBase = base;
    }
}
