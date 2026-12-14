package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BotBandTest {

    private static void check(float w, float h, boolean up, float band, float cell) {
        BotBand.Result r = BotBand.compute(w, h, up);
        assertEquals("band " + w + "x" + h + " up=" + up, band, r.bandDp, 0f);
        assertEquals("cell " + w + "x" + h + " up=" + up, cell, r.cellDp, 0f);
    }

    @Test
    public void canvasFrame() {
        check(358, 760, false, 248f, 7.75f);
        check(358, 760, true, 120f, 3.75f);
    }

    @Test
    public void shortScreen() {
        check(358, 600, false, 184f, 5.75f);
        check(358, 600, true, 88f, 2.75f);
    }

    @Test
    public void landscapeHidesTheBot() {
        check(760, 330, false, 0f, 0f);
        assertFalse(BotBand.compute(760, 330, false).visible());
        check(760, 330, true, 0f, 0f);
    }

    @Test
    public void keyboardUpIsHalfOfDownRoundedDownToAQuarter() {
        for (float h = 500; h <= 900; h += 13) {
            BotBand.Result down = BotBand.compute(358, h, false);
            BotBand.Result up = BotBand.compute(358, h, true);
            if (!down.visible()) continue;
            double half = Math.floor(down.cellDp / 2.0 * 4.0) / 4.0;
            if (half < BotBand.CELL_MIN_DP) {
                assertFalse(up.visible());
            } else {
                assertEquals(half, up.cellDp, 0f);
                assertEquals(Math.ceil(30 * half / 0.94), up.bandDp, 0f);
            }
        }
    }

    @Test
    public void cellIsCappedAtEightAndOnAQuarterStep() {
        BotBand.Result r = BotBand.compute(1000, 2000, false);
        assertEquals(8f, r.cellDp, 0f);
        BotBand.Result odd = BotBand.compute(333.3f, 701.7f, false);
        assertEquals(0.0, (odd.cellDp * 4) % 1, 0.0);
        assertTrue(odd.visible());
    }

    @Test
    public void sameAsComparesBothNumbers() {
        BotBand.Result a = BotBand.compute(358, 760, false);
        BotBand.Result b = BotBand.compute(358, 760, false);
        assertTrue(a.sameAs(b));
        assertFalse(a.sameAs(BotBand.compute(358, 760, true)));
    }
}
