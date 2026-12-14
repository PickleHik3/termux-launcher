package com.termux.ai;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The slider's re-cut: a lower level puts more of the picture in front, a level of 1 nothing. */
public class LayeredRecutTest {

    /** Nearness rising left to right across a 64 x 64 plane. */
    private static byte[] ramp() {
        byte[] depth = new byte[64 * 64];
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) depth[y * 64 + x] = (byte) (x * 4);
        }
        return depth;
    }

    private static int covered(byte[] mask) {
        int n = 0;
        for (byte b : mask) {
            if ((b & 0xFF) > 127) n++;
        }
        return n;
    }

    @Test
    public void lessLevelIsMoreInFront() {
        byte[] depth = ramp();
        int more = covered(LayeredRecut.cut(depth, 64, 64, 0.3f));
        int less = covered(LayeredRecut.cut(depth, 64, 64, 0.7f));
        assertTrue(more + " > " + less, more > less);
        assertTrue(less > 0);
        assertTrue(covered(LayeredRecut.cut(depth, 64, 64, 1f)) == 0);
    }

    @Test
    public void theDefaultLevelIsAPlaceOnTheSlider() {
        float level = LayeredRecut.defaultLevel(ramp());
        assertTrue(level >= 0f && level <= 1f);
    }
}
