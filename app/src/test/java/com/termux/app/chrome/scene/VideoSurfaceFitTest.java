package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VideoSurfaceFitTest {

    @Test
    public void aSmallVideoGetsBuffersOfItsOwnSizeInTheViewsShape() {
        int[] out = new int[2];
        // 720 x 1280 covering 1080 x 2412: the part on screen is 573 x 1280.
        assertTrue(VideoSurfaceFit.size(1080, 2412, 573.1f, 1280f, out));
        assertEquals(574, out[0]);
        assertEquals(1280, out[1]);
        assertEquals(1080f / 2412f, out[0] / (float) out[1], 0.002f);
    }

    @Test
    public void aVideoWithThePixelsKeepsTheViewsSize() {
        int[] out = {-1, -1};
        assertFalse(VideoSurfaceFit.size(1080, 2412, 1080f, 2412f, out));
        assertFalse("larger than the screen", VideoSurfaceFit.size(1080, 2412, 1720f, 3840f, out));
        assertFalse("nearly the screen's size", VideoSurfaceFit.size(1080, 2412, 967f, 2160f, out));
        assertEquals(-1, out[0]);
    }

    @Test
    public void unknownSizesKeepTheViewsSize() {
        int[] out = new int[2];
        assertFalse(VideoSurfaceFit.size(0, 0, 573f, 1280f, out));
        assertFalse(VideoSurfaceFit.size(1080, 2412, 0f, 0f, out));
        assertFalse(VideoSurfaceFit.size(1080, 2412, Float.NaN, 1280f, out));
    }

    @Test
    public void sidesAreEvenAndNeverTiny() {
        int[] out = new int[2];
        assertTrue(VideoSurfaceFit.size(1080, 2412, 143f, 320f, out));
        assertEquals(0, out[0] % 2);
        assertEquals(0, out[1] % 2);
        assertTrue(VideoSurfaceFit.size(1080, 2412, 20f, 45f, out));
        assertTrue(out[0] >= VideoSurfaceFit.MIN_SIDE_PX);
        assertTrue(out[1] >= VideoSurfaceFit.MIN_SIDE_PX);
        assertEquals(1080f / 2412f, out[0] / (float) out[1], 0.03f);
    }
}
