package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.LayoutFixtures;

import org.junit.Test;

/** Where the Switcher stands, over pong's portrait and a landscape rail's free room. */
public class SwitcherAnchorTest {

    private static final LayoutFixtures.Fixture PONG = LayoutFixtures.PONG;
    private static final float D = PONG.density;
    private static final float W = PONG.widthPx;
    private static final float H = PONG.heightPx;
    private static final float GUTTER = 16f * D;
    private static final float TOP = 24f * D + GUTTER;
    private static final float BOTTOM = H - 56f * D - 12f * D;
    private static final float CHIP_H = 64f * D;
    private static final float GAP = 8f * D;
    private static final float STRIDE = CHIP_H + GAP;
    private static final float PAD = SwitcherAnchor.PAD_DP * D;

    private static SwitcherAnchor.Layout portrait(float x, float y, int count, int focused) {
        return SwitcherAnchor.place(GUTTER, TOP, W - GUTTER, BOTTOM, x, y, count, focused, CHIP_H, GAP, D);
    }

    private static void assertWhole(SwitcherAnchor.Layout l, float left, float top, float right, float bottom) {
        assertFalse(l.scrolls);
        assertTrue(l.card.left >= left - 0.01f && l.card.right() <= right + 0.01f);
        assertTrue(l.card.top >= top - 0.01f && l.card.bottom() <= bottom + 0.01f);
        for (SwitcherAnchor.Box c : l.chips) {
            assertTrue(c.left >= l.card.left + PAD - 0.01f && c.right() <= l.card.right() - PAD + 0.01f);
            assertTrue(c.top >= l.card.top + PAD - 0.01f && c.bottom() <= l.card.bottom() - PAD + 0.01f);
            assertTrue(c.left >= 0f && c.right() <= W && c.top >= 0f && c.bottom() <= H);
        }
        for (int i = 1; i < l.chips.length; i++) {
            assertEquals("places keep their order", l.chips[i - 1].bottom() + GAP, l.chips[i].top, 0.01f);
        }
    }

    private static float centreY(SwitcherAnchor.Box b) {
        return b.top + b.height / 2f;
    }

    @Test
    public void focusedChipIsCentredOnTheFingerAtTheTopOfTheOrder() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 900f, 3, 0);
        assertEquals(900f, centreY(l.chips[0]), 0.01f);
        assertEquals(W / 2f, l.chips[0].left + l.chips[0].width / 2f, 0.01f);
        assertTrue("the others extend below", l.chips[1].top > l.chips[0].top);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void focusedInTheMiddleExtendsBothWays() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 1200f, 5, 2);
        assertEquals(1200f, centreY(l.chips[2]), 0.01f);
        assertEquals(1200f - 2 * STRIDE, centreY(l.chips[0]), 0.01f);
        assertEquals(1200f + 2 * STRIDE, centreY(l.chips[4]), 0.01f);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void focusedAtTheBottomExtendsAbove() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 1200f, 4, 3);
        assertEquals(1200f, centreY(l.chips[3]), 0.01f);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void fingerNearTheBottomShiftsTheColumnUpKeepingTheOrder() {
        SwitcherAnchor.Layout l = portrait(W / 2f, BOTTOM + 100f, 4, 1);
        assertEquals(BOTTOM, l.card.bottom(), 0.01f);
        assertTrue(centreY(l.chips[1]) < BOTTOM + 100f);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void fingerNearTheTopShiftsTheColumnDown() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 10f, 4, 2);
        assertEquals(TOP, l.card.top, 0.01f);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void fingerNearEachSideClampsHorizontally() {
        SwitcherAnchor.Layout left = portrait(2f, 1200f, 3, 1);
        assertEquals(GUTTER, left.card.left, 0.01f);
        assertWhole(left, GUTTER, TOP, W - GUTTER, BOTTOM);
        SwitcherAnchor.Layout right = portrait(W - 2f, 1200f, 3, 1);
        assertEquals(W - GUTTER, right.card.right(), 0.01f);
        assertWhole(right, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void onePlaceStandsOnTheFinger() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 1500f, 1, 0);
        assertEquals(1, l.chips.length);
        assertEquals(1500f, centreY(l.chips[0]), 0.01f);
        assertEquals(CHIP_H + 2f * PAD, l.card.height, 0.01f);
        assertWhole(l, GUTTER, TOP, W - GUTTER, BOTTOM);
    }

    @Test
    public void aNarrowRoomShrinksTheChipsNotClipsThem() {
        float room = 200f * D;
        SwitcherAnchor.Layout l = SwitcherAnchor.place(GUTTER, TOP, GUTTER + room, BOTTOM, W, 1200f,
            3, 1, CHIP_H, GAP, D);
        assertEquals(room - 2f * PAD, l.chipWidth, 0.01f);
        assertWhole(l, GUTTER, TOP, GUTTER + room, BOTTOM);
    }

    @Test
    public void tallerThanTheRoomFillsItAndScrolls() {
        SwitcherAnchor.Layout l = portrait(W / 2f, 1200f, 40, 20);
        assertTrue(l.scrolls);
        assertEquals(TOP, l.card.top, 0.01f);
        assertEquals(BOTTOM, l.card.bottom(), 0.01f);
    }

    @Test
    public void besideALandscapeRailItKeepsTheRoomOffTheRail() {
        float lw = H;
        float lh = W;
        float railRight = 64f * D + 12f * D;
        SwitcherAnchor.Layout l = SwitcherAnchor.place(railRight, TOP, lw - GUTTER, lh - GUTTER, 20f,
            lh / 2f, 3, 1, CHIP_H, GAP, D);
        assertEquals(railRight, l.card.left, 0.01f);
        assertEquals(lh / 2f, centreY(l.chips[1]), 0.01f);
    }

    @Test
    public void scrollKeepsThePickedChipWhole() {
        assertEquals(0f, SwitcherAnchor.scrollToShow(10f, 50f, 0f, 100f, 300f), 0f);
        assertEquals(60f, SwitcherAnchor.scrollToShow(120f, 160f, 0f, 100f, 300f), 0f);
        assertEquals(20f, SwitcherAnchor.scrollToShow(20f, 60f, 60f, 100f, 300f), 0f);
        assertEquals("never past the end", 200f, SwitcherAnchor.scrollToShow(280f, 400f, 0f, 100f, 300f), 0f);
    }
}
