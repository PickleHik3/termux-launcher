package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The phosphor's colour on a pane's glass: laid by the veil, by the pane, or in part by each. */
public class RetroVeilTest {

    private static final int GREEN = 1;
    private static final int RED = 2;

    private static float channel(int colour, int which) {
        return (colour >> 8 * which & 0xFF) / 255f;
    }

    @Test
    public void thePaneTintsItsGlassByWhatTheVeilLeaves() {
        PaneRetroStyle style = PaneRetroStyle.CRT_GREEN;
        float whole = 1f + (style.tint()[0] - 1f) * RetroVeil.tintAmount(style);
        assertEquals("all of it on Home", whole, channel(RetroVeil.glassTint(style, 0f), RED), 0.01f);
        assertEquals("the phosphor's own channel is left", 1f,
            channel(RetroVeil.glassTint(style, 0f), GREEN), 0.01f);
        assertEquals("none under a whole veil", 0xFFFFFFFF, RetroVeil.glassTint(style, 1f));
        // Half-way between the two the pair is the whole tint, near enough not to flash.
        float veil = 1f + (whole - 1f) * 0.5f;
        assertEquals(whole, veil * channel(RetroVeil.glassTint(style, 0.5f), RED), 0.05f);
    }

    @Test
    public void aLookWithoutAPhosphorTintsNothing() {
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.NONE, 0f));
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.CRT, 0f));
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.TFT, 0f));
    }

    /** The carried picture, scaled, under its share of the veil is the picture under a whole one. */
    @Test
    public void aCarriedPictureKeepsItsBrightnessAsTheVeilComesAndGoes() {
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (!style.wearsVeil()) continue;
            float[] whole = new float[3];
            float[] scale = new float[3];
            // On Home nothing is over it: the scale is the whole veil itself.
            RetroVeil.carryScale(style, 1f, 0f, whole);
            for (float share : new float[] {0f, 0.3f, 0.7f, 1f}) {
                RetroVeil.carryScale(style, 1f, share, scale);
                for (int i = 0; i < 3; i++) {
                    float over = 1f + (whole[i] - 1f) * share;
                    assertEquals(style + " at " + share, whole[i], scale[i] * over, 0.001f);
                }
            }
        }
    }

    /** The tile's average is what a moving pane counts on in the lines' place. */
    @Test
    public void theTileIsAsDarkAsTheLinesAverage() {
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (!style.wearsVeil()) continue;
            int period = 8;
            int[] tile = RetroVeil.tile(style, period, 1f, false);
            float[] average = new float[3];
            for (int argb : tile) {
                assertEquals("opaque", 0xFF, argb >>> 24);
                for (int i = 0; i < 3; i++) {
                    average[i] += (argb >> 8 * (2 - i) & 0xFF) / 255f / tile.length;
                }
            }
            float[] flat = new float[3];
            RetroVeil.carryScale(style, 1f, 0f, flat);
            for (int i = 0; i < 3; i++) assertEquals(style.name(), flat[i], average[i], 0.01f);
        }
    }
}
