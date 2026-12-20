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

/**
 * Takes the pane pictures (Trmx spec B) into a {@link PanePictureStore}: a pane is queued
 * when focus leaves it, or when the Switcher or Overview opens over it, and taken at the next rest
 * ({@link #REST_DELAY_MS} after the move, never while the desktop is moving), one pane per frame.
 * A terminal is drawn from its frame into a bitmap at the store's scale; a Linux window is read
 * back from its {@link TextureView} at that scale. A retaken pane reuses its own bitmap when the
 * size still fits, and the one {@link Canvas} is reused for every draw.
 */
public final class PanePictures {

    /** How long after a move a queued picture waits for the desktop to come to rest, in ms. */
    public static final long REST_DELAY_MS = 400L;
    /** The wait between two pictures: about a frame, so at most one is taken per frame. */
    static final long NEXT_MS = 16L;

    /** The pane's frame, as laid out on the desktop; null when it has none now. */
    public interface Frames {
        @Nullable View frameOf(long paneId);
    }

    @NonNull private final PanePictureStore<Bitmap> mStore;
    private final int mDivisor;
    @NonNull private final View mHost;
    @NonNull private final Frames mFrames;
    @NonNull private final BooleanSupplier mBusy;
    @NonNull private final IntSupplier mFront;
    @NonNull private final ArrayDeque<long[]> mQueue = new ArrayDeque<>();
    @NonNull private final Canvas mCanvas = new Canvas();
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
            if (next != null && take(next[0], (int) next[1]) == LATER) {
                // A Linux window on its own layer comes back to its view first.
                mQueue.addLast(next);
                post(com.termux.app.wayland.LinuxWindowTexture.retryMs());
                return;
            }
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
    public PanePictures(@NonNull Context context, @NonNull View host, @NonNull Frames frames,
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
        mStore = new PanePictureStore<>(PanePictureStore.budgetFor(total, low),
            Bitmap::getAllocationByteCount);
        mDivisor = PanePictureStore.scaleDivisorFor(total, low);
        mHost = host;
        mFrames = frames;
        mBusy = busy;
        mFront = front;
    }

    /** Pane {@code paneId}'s picture, or null. */
    @Nullable
    public Bitmap get(long paneId) {
        return mStore.get(paneId);
    }

    /** Focus left pane {@code paneId} of place {@code place}: it is taken at the next rest. */
    public void left(long paneId, int place) {
        if (!queue(paneId, place)) return;
        post(REST_DELAY_MS);
    }

    /** Pane {@code paneId} of place {@code place} is taken now; if it cannot be, it is queued as {@link #left} does. */
    public void takeNow(long paneId, int place) {
        if (paneId < 0L) return;
        mQueue.removeIf(q -> q[0] == paneId);
        if (take(paneId, place) != TAKEN) left(paneId, place);
    }

    /**
     * The desktop is about to park the views of every pane {@code parked} names: a queued one is
     * taken now, while its frame is still laid out and its content still drawn (waiting for a rest
     * would find it parked, a blank card). The rest wait for the rest, off the frame that moved them.
     */
    public void beforeParking(@NonNull java.util.function.LongPredicate parked) {
        for (java.util.Iterator<long[]> it = mQueue.iterator(); it.hasNext(); ) {
            long[] queued = it.next();
            if (!parked.test(queued[0])) continue;
            it.remove();
            take(queued[0], (int) queued[1]);
        }
    }

    /** Pane {@code paneId} of place {@code place} is on screen as the Switcher or Overview opens: taken next frame. */
    public void visible(long paneId, int place) {
        if (!queue(paneId, place)) return;
        post(0L);
    }

    private boolean queue(long paneId, int place) {
        if (paneId < 0L) return false;
        for (long[] queued : mQueue) {
            if (queued[0] == paneId) return true;
        }
        mQueue.addLast(new long[] {paneId, place});
        return true;
    }

    private void post(long delayMs) {
        if (mPosted) return;
        mPosted = true;
        mHost.postDelayed(mDrain, Math.max(NEXT_MS, delayMs));
    }

    /** Pane {@code paneId} closed: its picture goes at once. */
    public void drop(long paneId) {
        mStore.drop(paneId);
        mQueue.removeIf(q -> q[0] == paneId);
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

    /** What {@link #take} did: took the picture, could not, or must wait for a Linux window's view. */
    private static final int TAKEN = 0;
    private static final int NOT_TAKEN = 1;
    private static final int LATER = 2;

    private int take(long paneId, int place) {
        View frame = mFrames.frameOf(paneId);
        if (frame == null || !frame.isAttachedToWindow() || frame.getWidth() <= 0 || frame.getHeight() <= 0) return NOT_TAKEN;
        TextureView texture = textureIn(frame);
        if (texture instanceof com.termux.app.wayland.LinuxWindowTexture
            && !((com.termux.app.wayland.LinuxWindowTexture) texture).pictureIsCurrent()) {
            return LATER;
        }
        int w = Math.max(1, frame.getWidth() / mDivisor);
        int h = Math.max(1, frame.getHeight() / mDivisor);
        Bitmap old = mStore.get(paneId);
        Bitmap bitmap = old != null && !old.isRecycled() && old.getWidth() == w && old.getHeight() == h
            ? old : null;
        try {
            if (bitmap == null) bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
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
            return NOT_TAKEN;
        }
        mStore.put(paneId, place, bitmap, mFront.getAsInt());
        return TAKEN;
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
