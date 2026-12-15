package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDeckBlurTest {

    @Test
    public void tinySigmaIsLeftAlone() {
        assertEquals(0, AppDeckBlur.boxRadius(0.3f));
        int[] px = new int[9];
        px[4] = 0xFFFF0000;
        AppDeckBlur.blur(px, 3, 3, 0.3f);
        assertEquals(0xFFFF0000, px[4]);
    }

    @Test
    public void blurSpreadsAlphaAndKeepsTheColour() {
        int w = 15;
        int[] px = new int[w * w];
        px[7 * w + 7] = 0xFFFF0000;
        AppDeckBlur.blur(px, w, w, 2f);
        int centre = px[7 * w + 7];
        int beside = px[7 * w + 8];
        assertTrue((centre >>> 24) < 255);
        assertTrue((beside >>> 24) > 0);
        assertEquals(0xFF0000, beside & 0xFFFFFF);
    }

    @Test
    public void blurDoesNotCreateAlphaFromNothing() {
        int[] px = new int[25];
        AppDeckBlur.blur(px, 5, 5, 2f);
        for (int p : px) assertEquals(0, p);
    }

    @Test
    public void blurLosesOnlyEnergyAtTheEdgeNeverGains() {
        int w = 21;
        int[] px = new int[w * w];
        for (int i = 0; i < px.length; i++) px[i] = 0x80808080;
        AppDeckBlur.blur(px, w, w, 2f);
        for (int p : px) assertTrue((p >>> 24) <= 0x80);
    }
}
