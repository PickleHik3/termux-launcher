package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The popover's line puts each sample in its box (#494). */
public class SparklineTest {

    @Test public void spacesSamplesEvenlyLowAtTheBottom() {
        float[] out = new float[6];
        int n = Sparkline.points(new float[] {0f, 50f, 100f}, 3, 0f, 100f, 200f, 72f, out);
        assertEquals(3, n);
        assertEquals(0f, out[0], 0f);
        assertEquals(72f, out[1], 1e-4);
        assertEquals(100f, out[2], 1e-4);
        assertEquals(36f, out[3], 1e-4);
        assertEquals(200f, out[4], 1e-4);
        assertEquals(0f, out[5], 1e-4);
    }

    @Test public void oneSampleIsAFlatLineAcross() {
        float[] out = new float[4];
        assertEquals(2, Sparkline.points(new float[] {25f}, 1, 0f, 100f, 200f, 100f, out));
        assertEquals(75f, out[1], 1e-4);
        assertEquals(200f, out[2], 1e-4);
        assertEquals(75f, out[3], 1e-4);
    }

    @Test public void valuesOutsideTheRangeStayInTheBox() {
        float[] out = new float[4];
        Sparkline.points(new float[] {-10f, 140f}, 2, 0f, 100f, 10f, 10f, out);
        assertEquals(10f, out[1], 1e-4);
        assertEquals(0f, out[3], 1e-4);
    }

    @Test public void aFlatRangeIsWidenedAboutItsMiddle() {
        float[] range = new float[2];
        Sparkline.range(new float[] {20f, 21f}, 2, 4f, range);
        assertEquals(18.5f, range[0], 1e-4);
        assertEquals(22.5f, range[1], 1e-4);
        Sparkline.range(new float[] {10f, 30f}, 2, 4f, range);
        assertEquals(10f, range[0], 0f);
        assertEquals(30f, range[1], 0f);
    }
}
