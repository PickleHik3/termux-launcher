package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;

/** Sizes, budget and eviction of the App deck art; pixels are covered by the pure tests. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDeckArtCacheTest {

    private Resources resources;
    private AppDeckArtCache cache;

    @Before
    public void setUp() {
        resources = RuntimeEnvironment.getApplication().getResources();
        resources.getDisplayMetrics().density = 3f;
        DockIconCache dock = new DockIconCache(resources, 256, () -> new ColorDrawable(0xFF334455));
        cache = new AppDeckArtCache(resources, 0, dock);
    }

    private static LauncherAppEntry entry(String id) {
        return new LauncherAppEntry(new AppRef("com.example." + id, "Main"), id,
            new ColorDrawable(0xFF00FF00));
    }

    @Test
    public void budgetIsOneToThreeMegabytes() {
        assertEquals(1024 * 1024, AppDeckArtCache.resolveBudgetBytes(0));
        assertEquals(3 * 1024 * 1024, AppDeckArtCache.resolveBudgetBytes(1024));
    }

    @Test
    public void artIsTheCircleAndAHalfHeightMirror() {
        AppDeckArt art = cache.art(entry("a"), 3f);
        assertNotNull(art);
        assertEquals(102, art.icon.getWidth());
        assertEquals(102, art.icon.getHeight());
        assertEquals(102, art.reflection.getWidth());
        assertEquals(51, art.reflection.getHeight());
        assertEquals(AppDeckArtCache.bytesPerApp(3f, 3f), art.bytes());
        assertEquals(art.bytes(), cache.sizeBytes());
    }

    /** A bigger icon shows no more of its reflection than today's: the room under it does not grow. */
    @Test
    public void aBiggerIconsReflectionIsNoTallerThanTodays() {
        AppDeckArt big = cache.art(entry("a"), 5f);
        assertNotNull(big);
        assertEquals(170, big.icon.getHeight());
        assertEquals(51, big.reflection.getHeight());
        assertEquals(AppDeckArtCache.bytesPerApp(5f, 3f), big.bytes());
    }

    @Test
    public void secondAskIsTheSameInstanceAndPeekSeesIt() {
        LauncherAppEntry e = entry("a");
        assertNull(cache.peek(e, 3f));
        AppDeckArt first = cache.art(e, 3f);
        assertSame(first, cache.art(e, 3f));
        assertSame(first, cache.peek(e, 3f));
    }

    @Test
    public void evictsOldestOnceTheBudgetIsFull() {
        int per = AppDeckArtCache.bytesPerApp(3f, 3f);
        int fit = cache.budgetBytes() / per;
        for (int i = 0; i < fit + 5; i++) cache.art(entry("app" + i), 3f);
        assertTrue(cache.sizeBytes() <= cache.budgetBytes());
        assertTrue(cache.evictionCount() >= 5);
        assertNull(cache.peek(entry("app0"), 3f));
    }

    @Test
    public void invalidateAllEmptiesTheCache() {
        cache.art(entry("a"), 3f);
        cache.invalidateAll();
        assertEquals(0, cache.sizeBytes());
    }

    @Test
    public void artOfAnOlderSizeAfterInvalidateIsNotHeld() {
        cache.invalidateAll(2f);
        cache.art(entry("a"), 3f);
        assertEquals(0, cache.sizeBytes());
        assertNull(cache.peek(entry("a"), 3f));
        cache.art(entry("a"), 2f);
        assertTrue(cache.sizeBytes() > 0);
    }

    @Test
    public void shadowAndBeadAreHeldOnce() {
        assertSame(cache.shadow(3f), cache.shadow(3f));
        AppDeckBead bead = cache.bead(0xFF44AAFF, 3f);
        assertNotNull(bead);
        assertSame(bead, cache.bead(0xFF44AAFF, 3f));
        assertTrue(bead.bytes() < 16 * 1024);
    }
}
