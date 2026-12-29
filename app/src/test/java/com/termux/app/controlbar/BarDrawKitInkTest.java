package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** What the bar draws with before it was told any colour, as on a side Dock's first slide in. */
@RunWith(RobolectricTestRunner.class)
public class BarDrawKitInkTest {
    @Test
    public void aFrameBeforeTheFirstInksKeepsTheOnesItStartsWith() {
        BarDrawKit kit = new BarDrawKit(1f);
        int ink = kit.ink, accent = kit.accent;
        kit.followCase();
        assertEquals(ink, kit.ink);
        assertEquals(accent, kit.accent);
    }

    @Test
    public void aFrameWearsTheInksTheBarWasToldLast() {
        BarDrawKit kit = new BarDrawKit(1f);
        kit.ownInk = 0xFF102030;
        kit.ownAccent = 0xFF405060;
        kit.followCase();
        assertEquals(0xFF102030, kit.ink);
        assertEquals(0xFF405060, kit.accent);
    }
}
