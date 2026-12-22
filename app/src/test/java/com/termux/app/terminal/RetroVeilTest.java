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
}
