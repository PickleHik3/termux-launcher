package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.ComponentCallbacks2;

import org.junit.Test;

public class WindowPictureStoreTest {

    private static final long GIB = 1024L * 1024L * 1024L;

    /** A picture that is only its size. */
    private static final class Pic {
        final int bytes;

        Pic(int bytes) {
            this.bytes = bytes;
        }
    }

    private static WindowPictureStore<Pic> store(int budget) {
        return new WindowPictureStore<>(budget, p -> p.bytes);
    }

    @Test
    public void theBudgetConstants() {
        assertEquals(8 * 1024 * 1024, WindowPictureStore.BUDGET_BYTES);
        assertEquals(3 * 1024 * 1024, WindowPictureStore.SMALL_BUDGET_BYTES);
        assertEquals(48, WindowPictureStore.MAX_PICTURES);
        assertEquals(WindowPictureStore.BUDGET_BYTES, WindowPictureStore.budgetFor(8 * GIB, false));
        assertEquals("4 GiB or less", WindowPictureStore.SMALL_BUDGET_BYTES, WindowPictureStore.budgetFor(4 * GIB, false));
        assertEquals("low-RAM device", WindowPictureStore.SMALL_BUDGET_BYTES, WindowPictureStore.budgetFor(8 * GIB, true));
        assertEquals(4, WindowPictureStore.scaleDivisorFor(8 * GIB, false));
        assertEquals(8, WindowPictureStore.scaleDivisorFor(4 * GIB, false));
    }

    @Test
    public void pongsFullColumnFitsAboutSeventeen() {
        // 1038x1900 at a quarter: 260x475x4 bytes.
        int full = 260 * 475 * 4;
        WindowPictureStore<Pic> s = store(WindowPictureStore.BUDGET_BYTES);
        for (long id = 1; id <= 30; id++) s.put(id, 1, new Pic(full), 1);
        assertEquals(WindowPictureStore.BUDGET_BYTES / full, s.count());
    }

    @Test
    public void evictsFarthestPlacesFirstThenLeastRecentlyLeft() {
        WindowPictureStore<Pic> s = store(300);
        s.put(1, 1, new Pic(100), 1);
        s.put(2, 3, new Pic(100), 1);
        s.put(3, 1, new Pic(100), 1);
        s.put(4, 1, new Pic(100), 1);
        assertNull("the farthest place goes first", s.get(2));
        s.put(5, 1, new Pic(100), 1);
        assertNull("then the least recently left", s.get(1));
        assertNotNull(s.get(3));
        assertNotNull(s.get(5));
        assertEquals(300, s.bytes());
    }

    @Test
    public void neverMoreThanTheCount() {
        WindowPictureStore<Pic> s = store(Integer.MAX_VALUE);
        for (long id = 0; id < 60; id++) s.put(id, 1, new Pic(1), 1);
        assertEquals(WindowPictureStore.MAX_PICTURES, s.count());
        assertNull(s.get(0));
        assertNotNull(s.get(59));
    }

    @Test
    public void aClosedWindowsPictureGoesAtOnce() {
        WindowPictureStore<Pic> s = store(1000);
        s.put(7, 1, new Pic(100), 1);
        s.drop(7);
        assertNull(s.get(7));
        assertEquals(0, s.bytes());
    }

    @Test
    public void takingAgainReplacesTheOldPicture() {
        WindowPictureStore<Pic> s = store(1000);
        s.put(7, 1, new Pic(100), 1);
        s.put(7, 1, new Pic(40), 1);
        assertEquals(40, s.bytes());
        assertEquals(1, s.count());
    }

    @Test
    public void aPictureOverTheWholeBudgetIsNotKept() {
        WindowPictureStore<Pic> s = store(100);
        s.put(1, 1, new Pic(101), 1);
        assertNull(s.get(1));
        assertEquals(0, s.bytes());
    }

    @Test
    public void trimLevels() {
        WindowPictureStore<Pic> s = store(1000);
        s.put(1, 0, new Pic(10), 2);
        s.put(2, 1, new Pic(10), 2);
        s.put(3, 2, new Pic(10), 2);
        s.put(4, 3, new Pic(10), 2);
        s.put(5, 5, new Pic(10), 2);
        s.trim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, 2);
        assertEquals("UI hidden keeps them", 5, s.count());
        s.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, 2);
        assertEquals("running low keeps the front and its neighbours", 3, s.count());
        assertNull(s.get(1));
        assertNull(s.get(5));
        s.trim(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND, 2);
        assertEquals(0, s.count());
        assertEquals(0, s.bytes());
    }
}
