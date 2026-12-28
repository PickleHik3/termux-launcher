package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The phosphor's colour on a pane's glass. */
public class RetroVeilTest {

    private static final int GREEN = 1;
    private static final int RED = 2;

    private static float channel(int colour, int which) {
        return (colour >> 8 * which & 0xFF) / 255f;
    }

    @Test
    public void theGlassUnderAPhosphorTakesItsColour() {
        PaneRetroStyle style = PaneRetroStyle.CRT_GREEN;
        float whole = 1f + (style.tint()[0] - 1f) * RetroVeil.tintAmount(style);
        assertEquals(whole, channel(RetroVeil.glassTint(style), RED), 0.01f);
        assertEquals("the phosphor's own channel is left", 1f, channel(RetroVeil.glassTint(style), GREEN), 0.01f);
    }

    @Test
    public void aLookWithoutAPhosphorTintsNothing() {
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.NONE));
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.CRT));
        assertEquals(0xFFFFFFFF, RetroVeil.glassTint(PaneRetroStyle.TFT));
    }
}
