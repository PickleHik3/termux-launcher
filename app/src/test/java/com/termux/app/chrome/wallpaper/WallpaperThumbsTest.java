package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The thumbnail cache holds its 8 MiB by the pixels allocated and never recycles what it delivered. */
@RunWith(RobolectricTestRunner.class)
public class WallpaperThumbsTest {

    @Test public void evictsByAllocationBytesWithoutRecyclingDisplayedBitmap() {
        // 1024 x 1024 ARGB_8888 = 4 MiB each: two fill the budget, the third pushes the first out.
        WallpaperThumbs thumbs = new WallpaperThumbs(Runnable::run,
            (file, w, h) -> Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888));
        List<Bitmap> delivered = new ArrayList<>();
        File[] files = {new File("a.png"), new File("b.png"), new File("c.png")};
        for (File f : files) {
            thumbs.requestPhoto(f, 100, 100, delivered::add);
            ShadowLooper.idleMainLooper();
        }
        assertEquals(3, delivered.size());
        assertEquals(4L * 1024 * 1024, delivered.get(0).getAllocationByteCount());
        assertNull(thumbs.cachedPhoto(files[0], 100, 100));
        assertNotNull(thumbs.cachedPhoto(files[1], 100, 100));
        assertNotNull(thumbs.cachedPhoto(files[2], 100, 100));
        // The evicted bitmap was delivered, so a view may still draw it: not recycled.
        assertFalse(delivered.get(0).isRecycled());

        // A picture larger than the whole budget is handed over, not kept, not recycled.
        List<Bitmap> big = new ArrayList<>();
        WallpaperThumbs huge = new WallpaperThumbs(Runnable::run,
            (file, w, h) -> Bitmap.createBitmap(2049, 1024, Bitmap.Config.ARGB_8888));
        huge.requestPhoto(files[0], 100, 100, big::add);
        ShadowLooper.idleMainLooper();
        assertEquals(1, big.size());
        assertNull(huge.cachedPhoto(files[0], 100, 100));
        assertFalse(big.get(0).isRecycled());

        // Only release() recycles what the cache still holds.
        thumbs.release();
        assertTrue(delivered.get(1).isRecycled());
        assertFalse(delivered.get(0).isRecycled());
    }
}
