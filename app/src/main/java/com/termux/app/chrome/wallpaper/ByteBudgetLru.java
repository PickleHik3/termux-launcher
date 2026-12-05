package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A least-recently-used map held to a byte budget, counted from what each value really holds
 * ({@link Sizer}), not from how many there are. A put that takes the total over the budget drops
 * the least recently used entries until it fits; a value larger than the whole budget is not kept.
 * Main thread only, like the views that read it. It never recycles or closes what it drops: a view
 * may still draw it, so {@link Evicted} tells the owner and the garbage collector does the rest.
 */
final class ByteBudgetLru<V> {

    /** The bytes {@code value} holds. */
    interface Sizer<V> {
        long bytesOf(@NonNull V value);
    }

    /** Told of every entry the budget pushed out (not of {@link #clear} or {@link #remove}). */
    interface Evicted<V> {
        void onEvicted(@NonNull String key, @NonNull V value);
    }

    private final long mBudget;
    @NonNull private final Sizer<V> mSizer;
    @Nullable private final Evicted<V> mEvicted;
    private final LinkedHashMap<String, V> mMap = new LinkedHashMap<>(16, 0.75f, true);
    private long mBytes;

    ByteBudgetLru(long budgetBytes, @NonNull Sizer<V> sizer, @Nullable Evicted<V> evicted) {
        mBudget = Math.max(0L, budgetBytes);
        mSizer = sizer;
        mEvicted = evicted;
    }

    long budgetBytes() {
        return mBudget;
    }

    /** The bytes held now; never above {@link #budgetBytes()}. */
    long bytes() {
        return mBytes;
    }

    int size() {
        return mMap.size();
    }

    /** The value, counted as used now, or null. */
    @Nullable
    V get(@NonNull String key) {
        return mMap.get(key);
    }

    /** Keeps {@code value} when it fits the budget at all, dropping the least recently used for it. */
    void put(@NonNull String key, @NonNull V value) {
        remove(key);
        long bytes = mSizer.bytesOf(value);
        if (bytes > mBudget) return;
        mMap.put(key, value);
        mBytes += bytes;
        Iterator<Map.Entry<String, V>> oldest = mMap.entrySet().iterator();
        while (mBytes > mBudget && oldest.hasNext()) {
            Map.Entry<String, V> entry = oldest.next();
            // By key, not value: the same value may sit under two keys, and each counts.
            if (entry.getKey().equals(key)) continue;
            String key2 = entry.getKey();
            V dropped = entry.getValue();
            mBytes -= mSizer.bytesOf(dropped);
            oldest.remove();
            if (mEvicted != null) mEvicted.onEvicted(key2, dropped);
        }
    }

    @Nullable
    V remove(@NonNull String key) {
        V old = mMap.remove(key);
        if (old != null) mBytes -= mSizer.bytesOf(old);
        return old;
    }

    /** Empties the store, handing each value to {@code each} first when given. */
    void clear(@Nullable Consumer<V> each) {
        if (each != null) for (V v : mMap.values()) each.accept(v);
        mMap.clear();
        mBytes = 0L;
    }
}
