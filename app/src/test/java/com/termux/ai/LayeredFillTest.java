package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The inward fill on small synthetic pictures. */
public class LayeredFillTest {
    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int[] solid(int w, int h, int color) {
        int[] out = new int[w * h];
        Arrays.fill(out, color);
        return out;
    }

    private static byte[] square(int w, int h, int x0, int y0, int x1, int y1) {
        byte[] mask = new byte[w * h];
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) mask[y * w + x] = (byte) 255;
        }
        return mask;
    }

    private static int channel(int pixel, int shift) {
        return (pixel >> shift) & 0xFF;
    }

    @Test
    public void aHoleInASolidPictureTakesTheSurroundingColour() {
        int w = 32;
        int h = 32;
        int[] pic = solid(w, h, rgb(40, 120, 200));
        // The subject is bright red inside its mask.
        for (int y = 10; y < 22; y++) {
            for (int x = 10; x < 22; x++) pic[y * w + x] = rgb(255, 0, 0);
        }
        int[] out = LayeredFill.fill(pic, square(w, h, 10, 10, 22, 22), w, h);
        assertEquals(w * h, out.length);
        for (int i = 0; i < out.length; i++) {
            assertEquals("pixel " + i, rgb(40, 120, 200), out[i]);
        }
    }

    @Test
    public void pixelsOutsideTheWidenedMaskComeOutUnchanged() {
        int w = 40;
        int h = 24;
        int[] pic = new int[w * h];
        for (int i = 0; i < pic.length; i++) pic[i] = rgb(i % 251, (i * 7) % 253, (i * 13) % 255);
        int[] before = pic.clone();
        byte[] mask = square(w, h, 15, 8, 25, 16);
        int[] out = LayeredFill.fill(pic, mask, w, h);
        assertNotSame(pic, out);
        assertEquals(Arrays.toString(before), Arrays.toString(pic));
        int grow = LayeredFill.GROW_PX;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean inside = x >= 15 - grow && x < 25 + grow && y >= 8 - grow && y < 16 + grow;
                if (!inside) assertEquals("(" + x + "," + y + ")", pic[y * w + x], out[y * w + x]);
            }
        }
    }

    @Test
    public void theMaskIsWidenedSoNoFringeOfTheSubjectIsLeft() {
        int w = 32;
        int h = 32;
        int[] pic = solid(w, h, rgb(10, 10, 10));
        // A red body and a one-pixel red fringe just outside the mask.
        for (int y = 8; y < 24; y++) {
            for (int x = 8; x < 24; x++) pic[y * w + x] = rgb(255, 0, 0);
        }
        byte[] mask = square(w, h, 9, 9, 23, 23);
        int[] out = LayeredFill.fill(pic, mask, w, h);
        for (int i = 0; i < out.length; i++) assertEquals(rgb(10, 10, 10), out[i]);
    }

    @Test
    public void theFillSpreadsAGradientInward() {
        int w = 32;
        int h = 8;
        int[] pic = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) pic[y * w + x] = rgb(x * 8, 100, 100);
        }
        int[] out = LayeredFill.fill(pic, square(w, h, 12, 0, 20, 8), w, h);
        int left = channel(out[3 * w + 7], 16);
        int middle = channel(out[3 * w + 16], 16);
        int right = channel(out[3 * w + 24], 16);
        assertTrue("left " + left + " middle " + middle + " right " + right, left <= middle && middle <= right);
        assertTrue(middle > 40 && middle < 220);
        assertEquals(100, channel(out[3 * w + 16], 8));
    }

    @Test
    public void nothingMaskedOrEverythingMaskedLeavesACopy() {
        int w = 6;
        int h = 6;
        int[] pic = solid(w, h, rgb(1, 2, 3));
        int[] none = LayeredFill.fill(pic, new byte[w * h], w, h);
        assertNotSame(pic, none);
        assertEquals(Arrays.toString(pic), Arrays.toString(none));
        byte[] all = new byte[w * h];
        Arrays.fill(all, (byte) 255);
        assertEquals(Arrays.toString(pic), Arrays.toString(LayeredFill.fill(pic, all, w, h)));
    }

    @Test
    public void aSoftRimBelowTheThresholdIsNotTheSubject() {
        int w = 12;
        int h = 12;
        int[] pic = solid(w, h, rgb(9, 9, 9));
        byte[] faint = new byte[w * h];
        Arrays.fill(faint, (byte) LayeredFill.MASK_THRESHOLD);
        assertEquals(Arrays.toString(pic), Arrays.toString(LayeredFill.fill(pic, faint, w, h)));
    }

    @Test
    public void oddSizesAndAHoleAtTheEdgeWork() {
        int w = 13;
        int h = 7;
        int[] pic = solid(w, h, rgb(200, 100, 50));
        int[] out = LayeredFill.fill(pic, square(w, h, 0, 0, 5, 3), w, h);
        for (int i = 0; i < out.length; i++) assertEquals(rgb(200, 100, 50), out[i]);
        int[] thin = solid(1, 9, rgb(5, 5, 5));
        byte[] mask = new byte[9];
        mask[4] = (byte) 255;
        int[] filled = LayeredFill.fill(thin, mask, 1, 9);
        for (int p : filled) assertEquals(rgb(5, 5, 5), p);
    }

    @Test
    public void aPartlyGreyMaskLeavesNoHalfFilledRegion() {
        int w = 64;
        int h = 64;
        int blue = rgb(0, 0, 255);
        int[] pic = solid(w, h, blue);
        byte[] soft = new byte[w * h];
        for (int y = 16; y < 48; y++) {
            for (int x = 16; x < 48; x++) {
                pic[y * w + x] = rgb(255, 0, 0);
                soft[y * w + x] = (byte) (x < 32 ? 255 : 150);
            }
        }
        byte[] hard = LayeredMath.harden(soft, w, h);
        int[] out = LayeredFill.fill(pic, hard, w, h);
        for (int i = 0; i < out.length; i++) assertEquals("pixel " + i, blue, out[i]);
    }

    @Test
    public void theGrowScalesWithThePictureAndHasAFloor() {
        assertEquals(LayeredFill.GROW_PX, LayeredFill.growPx(40, 24));
        assertEquals(LayeredFill.GROW_PX, LayeredFill.growPx(1000, 800));
        assertEquals(10, LayeredFill.growPx(1800, 2600));
        assertEquals(40, LayeredFill.growPx(10000, 10));
        int w = 2000;
        int h = 50;
        int grow = LayeredFill.growPx(w, h);
        assertEquals(8, grow);
        int blue = rgb(0, 0, 255);
        int green = rgb(0, 255, 0);
        int[] pic = solid(w, h, blue);
        pic[25 * w + 1010 + grow - 1] = green;
        pic[25 * w + 1010 + grow] = green;
        int[] out = LayeredFill.fill(pic, square(w, h, 1000, 20, 1010, 30), w, h);
        assertNotEquals(green, out[25 * w + 1010 + grow - 1]);
        assertEquals(green, out[25 * w + 1010 + grow]);
    }
}
