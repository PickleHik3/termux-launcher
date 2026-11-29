package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Layered photo's pictures behind a budget charged from the bytes the bitmaps hold. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LayeredPhotoPictureStoreTest {

    private static LayeredPhotoPictures pictures(int frameW, int frameH, int maskW, int maskH) {
        return new LayeredPhotoPictures("l1",
            Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ALPHA_8),
            new Matrix(), new Rect(), frameW, frameH);
    }

    @Test
    public void theChargeIsWhatTheBitmapsHold() {
        LayeredPhotoPictures p = pictures(100, 200, 50, 100);
        LayeredPhotoPictureStore store = new LayeredPhotoPictureStore();
        assertTrue(store.offer(p));
        long expected = p.background.getAllocationByteCount() + p.mask.getAllocationByteCount();
        assertEquals(expected, store.heldBytes());
        assertTrue(store.heldBytes() >= 100L * 200 * 4);
        assertSame(p, store.held());
    }

    @Test
    public void overTheBudgetIsRefusedAndLetGo() {
        LayeredPhotoPictures p = pictures(100, 200, 50, 100);
        LayeredPhotoPictureStore store = new LayeredPhotoPictureStore(100L * 200 * 4 - 1);
        assertFalse(store.offer(p));
        assertNull(store.held());
        assertEquals(0L, store.heldBytes());
        assertTrue(p.background.isRecycled());
        assertTrue(p.mask.isRecycled());
    }

    @Test
    public void releaseLetsGoOfEverything() {
        LayeredPhotoPictures p = pictures(10, 20, 5, 10);
        LayeredPhotoPictureStore store = new LayeredPhotoPictureStore();
        store.offer(p);
        store.release();
        assertNull(store.held());
        assertEquals(0L, store.heldBytes());
        assertTrue(p.background.isRecycled());
    }

    @Test
    public void aNewSetReplacesTheOld() {
        LayeredPhotoPictures first = pictures(10, 20, 5, 10);
        LayeredPhotoPictures second = pictures(20, 10, 10, 5);
        LayeredPhotoPictureStore store = new LayeredPhotoPictureStore();
        store.offer(first);
        store.offer(second);
        assertTrue(first.background.isRecycled());
        assertSame(second, store.held());
    }

    @Test
    public void takeHandsOverWithoutRecycling() {
        LayeredPhotoPictures p = pictures(10, 20, 5, 10);
        LayeredPhotoPictureStore store = new LayeredPhotoPictureStore();
        store.offer(p);
        assertSame(p, store.take());
        assertNull(store.held());
        assertFalse(p.background.isRecycled());
    }

    @Test
    public void theBudgetHoldsAWideFrameOnAPhoneScreen() {
        // A 1080 x 2400 screen, the frame at the picker's widest (1.5 screens), the mask at its cap.
        long bytes = LayeredPhotoPictures.expectedBytes(1620, 2400, 1024, 1024);
        assertTrue(bytes <= LayeredPhotoPictureStore.BUDGET_BYTES);
    }
}
