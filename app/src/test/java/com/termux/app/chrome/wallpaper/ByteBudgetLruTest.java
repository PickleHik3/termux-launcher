package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The thumbnail store's eviction: by bytes held, least recently used first, never above the budget. */
public class ByteBudgetLruTest {

    private static ByteBudgetLru<byte[]> lru(long budget, List<String> evicted) {
        return new ByteBudgetLru<>(budget, v -> v.length, (k, v) -> evicted.add(k));
    }

    @Test public void theThumbsBudgetIsEightMiB() {
        assertEquals(8L * 1024L * 1024L, WallpaperThumbs.BUDGET_BYTES);
    }

    @Test public void evictsLeastRecentlyUsedUntilItFits() {
        List<String> gone = new ArrayList<>();
        ByteBudgetLru<byte[]> c = lru(100, gone);
        c.put("a", new byte[40]);
        c.put("b", new byte[40]);
        c.get("a");
        c.put("c", new byte[40]);
        assertEquals(Collections.singletonList("b"), gone);
        assertNotNull(c.get("a"));
        assertNotNull(c.get("c"));
        assertEquals(80, c.bytes());
    }

    @Test public void oneBigPutEvictsSeveral() {
        List<String> gone = new ArrayList<>();
        ByteBudgetLru<byte[]> c = lru(100, gone);
        c.put("a", new byte[30]);
        c.put("b", new byte[30]);
        c.put("c", new byte[30]);
        c.put("d", new byte[90]);
        assertEquals(3, gone.size());
        assertEquals(90, c.bytes());
        assertEquals(1, c.size());
    }

    @Test public void aValueOverTheWholeBudgetIsNotKept() {
        List<String> gone = new ArrayList<>();
        ByteBudgetLru<byte[]> c = lru(100, gone);
        c.put("a", new byte[40]);
        c.put("big", new byte[101]);
        assertNull(c.get("big"));
        assertNotNull(c.get("a"));
        assertTrue(gone.isEmpty());
        assertEquals(40, c.bytes());
    }

    @Test public void replacingAKeyCountsItOnce() {
        ByteBudgetLru<byte[]> c = lru(100, new ArrayList<>());
        c.put("a", new byte[60]);
        c.put("a", new byte[70]);
        assertEquals(70, c.bytes());
        assertEquals(1, c.size());
    }

    @Test public void removeAndClearGiveTheBytesBack() {
        List<String> gone = new ArrayList<>();
        List<Integer> seen = new ArrayList<>();
        ByteBudgetLru<byte[]> c = lru(100, gone);
        c.put("a", new byte[10]);
        c.put("b", new byte[20]);
        c.remove("a");
        assertEquals(20, c.bytes());
        c.clear(v -> seen.add(v.length));
        assertEquals(0, c.bytes());
        assertEquals(Collections.singletonList(20), seen);
        assertTrue(gone.isEmpty());
    }

    @Test public void sharedValueUnderTwoKeysStillFitsBudget() {
        List<String> gone = new ArrayList<>();
        ByteBudgetLru<byte[]> c = lru(60, gone);
        byte[] shared = new byte[40];
        c.put("a", shared);
        c.put("b", shared);
        // Each key counts its bytes, so the older key goes even though it holds the same value.
        assertEquals(Collections.singletonList("a"), gone);
        assertNull(c.get("a"));
        assertNotNull(c.get("b"));
        assertTrue(c.bytes() <= 60);
    }
}
