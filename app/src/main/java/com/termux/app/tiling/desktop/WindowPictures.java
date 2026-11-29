package com.termux.app.tiling.desktop;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongConsumer;

/**
 * Takes the window pictures (Terl spec B) into a {@link WindowPictureStore}: a window is queued
 * when focus leaves it, or when the Switcher or Overview opens over it, and taken at the next rest
 * ({@link #REST_DELAY_MS} after the move, never while the desktop is moving), one window per frame.
 * A terminal is drawn from its frame into a bitmap at the store's scale; a Linux window is read
 * back from its {@link TextureView} at that scale. A retaken window reuses its own bitmap when the
 * size still fits, and the one {@link Canvas} is reused for every draw.
 */
public final class WindowPictures {

    /** How long after a move a queued picture waits for the desktop to come to rest, in ms. */
    public static final long REST_DELAY_MS = 400L;
    /** The wait between two pictures: about a frame, so at most one is taken per frame. */
    static final long NEXT_MS = 16L;

    /** The window's frame, as laid out on the desktop; null when it has none now. */
    public interface Frames {
        @Nullable View frameOf(long windowId);
    }

    @NonNull private final WindowPictureStore<Bitmap> mStore;
    private final int mDivisor;
    @NonNull private final View mHost;
    @NonNull private final Frames mFrames;
    @NonNull private final BooleanSupplier mBusy;
    @NonNull private final IntSupplier mFront;
    @NonNull private final ArrayDeque<long[]> mQueue = new ArrayDeque<>();
    @NonNull private final Canvas mCanvas = new Canvas();
    @Nullable private LongConsumer mArrival;
    private boolean mPosted;

    @NonNull private final Runnable mDrain = new Runnable() {
        @Override public void run() {
            mPosted = false;
            if (mQueue.isEmpty()) return;
            if (mBusy.getAsBoolean()) {
                post(REST_DELAY_MS);
                return;
            }
            long[] next = mQueue.pollFirst();
            if (next != null) take(next[0], (int) next[1]);
            if (!mQueue.isEmpty()) {
                mPosted = true;
                mHost.postDelayed(this, NEXT_MS);
            }
        }
    };

    /**
     * Pictures for the desktop {@code host} (posted on), reading frames from {@code frames}; the
     * desktop is moving while {@code busy} says so, and {@code front} is the front place (Home 0, a
     * Workspace its number). The budget and scale follow the device's RAM.
     */
    public WindowPictures(@NonNull Context context, @NonNull View host, @NonNull Frames frames,
                          @NonNull BooleanSupplier busy, @NonNull IntSupplier front) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        long total = 0L;
        boolean low = false;
        if (am != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            total = info.totalMem;
            low = am.isLowRamDevice();
        }
        mStore = new WindowPictureStore<>(WindowPictureStore.budgetFor(total, low),
            Bitmap::getAllocationByteCount);
        mDivisor = WindowPictureStore.scaleDivisorFor(total, low);
        mHost = host;
        mFrames = frames;
        mBusy = busy;
        mFront = front;
    }

    /** Hears each picture as it arrives (the Switcher shows it). */
    public void setArrival(@Nullable LongConsumer arrival) {
        mArrival = arrival;
    }

    /** Window {@code windowId}'s picture, or null. */
    @Nullable
    public Bitmap get(long windowId) {
        return mStore.get(windowId);
    }

    /** Focus left window {@code windowId} of place {@code place}: it is taken at the next rest. */
    public void left(long windowId, int place) {
        if (!queue(windowId, place)) return;
        post(REST_DELAY_MS);
    }

    /**
     * Window {@code windowId} of place {@code place} goes off screen with the place change itself:
     * taken now, while its frame is still laid out and its content still drawn. Waiting for a rest
     * finds the page parked and its frame empty, a blank card; if it cannot be taken now it is
     * queued as {@link #left} does.
     */
    public void leaving(long windowId, int place) {
        if (windowId < 0L) return;
        mQueue.removeIf(q -> q[0] == windowId);
        if (!take(windowId, place)) left(windowId, place);
    }

    /** Window {@code windowId} of place {@code place} is on screen as the Switcher or Overview opens: taken next frame. */
    public void visible(long windowId, int place) {
        if (!queue(windowId, place)) return;
        post(0L);
    }

    private boolean queue(long windowId, int place) {
        if (windowId < 0L) return false;
        for (long[] queued : mQueue) {
            if (queued[0] == windowId) return true;
        }
        mQueue.addLast(new long[] {windowId, place});
        return true;
    }

    private void post(long delayMs) {
        if (mPosted) return;
        mPosted = true;
        mHost.postDelayed(mDrain, Math.max(NEXT_MS, delayMs));
    }

    /** Window {@code windowId} closed: its picture goes at once. */
    public void drop(long windowId) {
        mStore.drop(windowId);
        mQueue.removeIf(q -> q[0] == windowId);
    }

    /** The system asked for memory at {@code level}. */
    public void trim(int level) {
        mStore.trim(level, mFront.getAsInt());
    }

    /** The desktop went: nothing more is taken. */
    public void release() {
        mHost.removeCallbacks(mDrain);
        mPosted = false;
        mQueue.clear();
        mStore.clear();
    }

    private boolean take(long windowId, int place) {
        View frame = mFrames.frameOf(windowId);
        if (frame == null || !frame.isAttachedToWindow() || frame.getWidth() <= 0 || frame.getHeight() <= 0) return false;
        int w = Math.max(1, frame.getWidth() / mDivisor);
        int h = Math.max(1, frame.getHeight() / mDivisor);
        Bitmap old = mStore.get(windowId);
        Bitmap bitmap = old != null && !old.isRecycled() && old.getWidth() == w && old.getHeight() == h
            ? old : null;
        try {
            if (bitmap == null) bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            TextureView texture = textureIn(frame);
            if (texture != null && texture.isAvailable()) {
                texture.getBitmap(bitmap);
            } else {
                bitmap.eraseColor(0);
                mCanvas.setBitmap(bitmap);
                int save = mCanvas.save();
                mCanvas.scale((float) w / frame.getWidth(), (float) h / frame.getHeight());
                frame.draw(mCanvas);
                mCanvas.restoreToCount(save);
                mCanvas.setBitmap(null);
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            mCanvas.setBitmap(null);
            return false;
        }
        mStore.put(windowId, place, bitmap, mFront.getAsInt());
        LongConsumer arrival = mArrival;
        if (arrival != null && mStore.get(windowId) == bitmap) arrival.accept(windowId);
        return true;
    }

    /** The first texture in {@code view}'s tree: a Linux window's surface. */
    @Nullable
    private static TextureView textureIn(@NonNull View view) {
        if (view instanceof TextureView) return (TextureView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextureView found = textureIn(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
