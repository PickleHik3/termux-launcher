package com.termux.app.tiling.desktop;

import android.content.ComponentCallbacks2;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pane pictures' bounded store (Trmx spec B, "Memory and performance"): one still per pane,
 * taken when focus leaves it, read by the Switcher's and Overview's cards. Its cost is counted from
 * each picture's own bytes ({@link Bytes}, a bitmap's {@code getAllocationByteCount}), never the
 * pane's size, against {@link #budgetFor}; at most {@link #MAX_PICTURES} either way.
 *
 * <p>Eviction takes pictures of places farther from the front first, then the least recently left.
 * A closed pane's picture goes at once ({@link #drop}). Trim levels: running low keeps only the
 * front place and its neighbours, background and above drop everything, UI hidden keeps them all
 * (returning from an Android app to Overview is the common case). Pictures are never recycled
 * here: a card may still be drawing one, and the collector frees it once nothing holds it.
 *
 * @param <P> the picture (a bitmap in the app, anything sized in tests)
 */
public final class PanePictureStore<P> {

    /** A picture's own bytes. */
    public interface Bytes<P> {
        int of(@NonNull P picture);
    }

    /** The budget above {@link #BIG_RAM_BYTES} of RAM. */
    public static final int BUDGET_BYTES = 8 * 1024 * 1024;
    /** The budget at {@link #BIG_RAM_BYTES} or less, or on a low-RAM device. */
    public static final int SMALL_BUDGET_BYTES = 3 * 1024 * 1024;
    public static final long BIG_RAM_BYTES = 4L * 1024L * 1024L * 1024L;
    /** At most this many pictures, whatever their size. */
    public static final int MAX_PICTURES = 48;
    /** A picture is the pane's size divided by this: a quarter, or an eighth on the small budget. */
    public static final int SCALE_DIVISOR = 4;
    public static final int SMALL_SCALE_DIVISOR = 8;

    /** The budget for a device with {@code totalRamBytes} of RAM. */
    public static int budgetFor(long totalRamBytes, boolean lowRamDevice) {
        return big(totalRamBytes, lowRamDevice) ? BUDGET_BYTES : SMALL_BUDGET_BYTES;
    }

    /** What a pane's size is divided by for its picture on that device. */
    public static int scaleDivisorFor(long totalRamBytes, boolean lowRamDevice) {
        return big(totalRamBytes, lowRamDevice) ? SCALE_DIVISOR : SMALL_SCALE_DIVISOR;
    }

    private static boolean big(long totalRamBytes, boolean lowRamDevice) {
        return !lowRamDevice && totalRamBytes > BIG_RAM_BYTES;
    }

    private static final class Entry<P> {
        @NonNull P picture;
        int bytes;
        int place;
        long leftAt;

        Entry(@NonNull P picture, int bytes, int place, long leftAt) {
            this.picture = picture;
            this.bytes = bytes;
            this.place = place;
            this.leftAt = leftAt;
        }
    }

    private final int mBudget;
    @NonNull private final Bytes<P> mBytes;
    @NonNull private final Map<Long, Entry<P>> mEntries = new HashMap<>();
    private int mTotal;
    private long mClock;

    public PanePictureStore(int budgetBytes, @NonNull Bytes<P> bytes) {
        mBudget = Math.max(0, budgetBytes);
        mBytes = bytes;
    }

    /** Pane {@code paneId}'s picture, or null when it has none. */
    @Nullable
    public P get(long paneId) {
        Entry<P> entry = mEntries.get(paneId);
        return entry == null ? null : entry.picture;
    }

    /**
     * Keeps {@code picture} for pane {@code paneId}, just left, of place {@code place} (Home 0,
     * a Workspace its number); then evicts down to the budget with {@code frontPlace} in front. A
     * picture larger than the whole budget is not kept.
     */
    public void put(long paneId, int place, @NonNull P picture, int frontPlace) {
        int bytes = Math.max(0, mBytes.of(picture));
        Entry<P> old = mEntries.remove(paneId);
        if (old != null) mTotal -= old.bytes;
        if (bytes > mBudget) return;
        mEntries.put(paneId, new Entry<>(picture, bytes, place, ++mClock));
        mTotal += bytes;
        evict(frontPlace, paneId);
    }

    /** Pane {@code paneId} closed: its picture goes at once. */
    public void drop(long paneId) {
        Entry<P> old = mEntries.remove(paneId);
        if (old != null) mTotal -= old.bytes;
    }

    /**
     * The system asked for memory at {@code level} ({@link ComponentCallbacks2}, or a memory step
     * handed over as one, ADR 0065), {@code frontPlace} in front: running low keeps the front
     * place's pictures and its neighbours', running critical the front place's alone.
     */
    public void trim(int level, int frontPlace) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            clear();
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
            && level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            int kept = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ? 0 : 1;
            List<Long> far = new ArrayList<>();
            for (Map.Entry<Long, Entry<P>> e : mEntries.entrySet()) {
                if (Math.abs(e.getValue().place - frontPlace) > kept) far.add(e.getKey());
            }
            for (int i = 0; i < far.size(); i++) drop(far.get(i));
        }
    }

    public void clear() {
        mEntries.clear();
        mTotal = 0;
    }

    /** The bytes held now. */
    public int bytes() {
        return mTotal;
    }

    public int count() {
        return mEntries.size();
    }

    public int budget() {
        return mBudget;
    }

    /** Evicts the farthest, then the least recently left, until within budget and count; never {@code keep}. */
    private void evict(int frontPlace, long keep) {
        while ((mTotal > mBudget || mEntries.size() > MAX_PICTURES) && mEntries.size() > 1) {
            long victim = Long.MIN_VALUE;
            int farthest = -1;
            long oldest = Long.MAX_VALUE;
            for (Map.Entry<Long, Entry<P>> e : mEntries.entrySet()) {
                if (e.getKey() == keep) continue;
                Entry<P> entry = e.getValue();
                int distance = Math.abs(entry.place - frontPlace);
                if (distance > farthest || (distance == farthest && entry.leftAt < oldest)) {
                    farthest = distance;
                    oldest = entry.leftAt;
                    victim = e.getKey();
                }
            }
            if (victim == Long.MIN_VALUE) return;
            drop(victim);
        }
    }
}
