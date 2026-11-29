package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.LayoutFixtures;

import org.junit.Test;

/** Where the Switcher stands, over pong's portrait, keyboard-up and landscape rail fixtures. */
public class SwitcherAnchorTest {

    private static final LayoutFixtures.Fixture PONG = LayoutFixtures.PONG;
    private static final float D = PONG.density;
    private static final float W = PONG.widthPx;
    private static final float H = PONG.heightPx;
    private static final float STATUS = 24f * D;
    private static final float BAR_TOP = H - 56f * D;
    private static final float GUTTER = SwitcherAnchor.GUTTER_DP * D;
    private static final float CHIP_W = SwitcherAnchor.WIDTH_DP * D;

    private static SwitcherAnchor.Box portrait(float fingerX, float fingerY, float contentH, float keysTop) {
        return SwitcherAnchor.place(W, H, STATUS, 0f, BAR_TOP, W, H, keysTop, fingerX, fingerY,
            contentH, false, D);
    }

    @Test
    public void standsAboveTheFingersX() {
        SwitcherAnchor.Box box = portrait(W * 0.6f, BAR_TOP - 20f, 400f, H);
        assertEquals(CHIP_W, box.width, 0.01f);
        assertEquals(W * 0.6f, box.left + box.width / 2f, 0.01f);
        assertEquals(BAR_TOP - 20f - SwitcherAnchor.LIFT_DP * D, box.bottom(), 0.01f);
        assertEquals(400f, box.height, 0.01f);
    }

    @Test
    public void fromTheBarsRightEndItKeepsTheGutter() {
        SwitcherAnchor.Box right = portrait(W - 4f, BAR_TOP, 400f, H);
        assertEquals(W - GUTTER, right.right(), 0.01f);
        SwitcherAnchor.Box left = portrait(4f, BAR_TOP, 400f, H);
        assertEquals(GUTTER, left.left, 0.01f);
    }

    @Test
    public void neverBelowTheBarsTop() {
        SwitcherAnchor.Box box = portrait(W / 2f, BAR_TOP + 40f, 400f, H);
        assertEquals(BAR_TOP - SwitcherAnchor.LIFT_DP * D, box.bottom(), 0.01f);
    }

    @Test
    public void tallChipsAreCappedByTheRoomAndScroll() {
        SwitcherAnchor.Box box = portrait(W / 2f, BAR_TOP, 99999f, H);
        assertEquals(STATUS + GUTTER, box.top, 0.01f);
        assertTrue(box.height < 99999f);
    }

    @Test
    public void keyboardUpLeavesLessHeight() {
        float keysTop = H - PONG.keyboardPx - PONG.extraKeysRowPx;
        float barTop = keysTop - 56f * D;
        SwitcherAnchor.Box down = portrait(W / 2f, BAR_TOP, 99999f, H);
        SwitcherAnchor.Box up = SwitcherAnchor.place(W, H, STATUS, 0f, barTop, W, keysTop, keysTop,
            W / 2f, barTop, 99999f, false, D);
        assertTrue(up.height < down.height);
        assertTrue(up.bottom() <= keysTop);
    }

    @Test
    public void besideALandscapeRailAtTheFingersY() {
        float lw = H;
        float lh = W;
        float railW = 64f * D;
        SwitcherAnchor.Box box = SwitcherAnchor.place(lw, lh, 0f, 0f, 0f, railW, lh, lh,
            railW / 2f, lh / 2f, 300f, true, D);
        assertEquals(railW + SwitcherAnchor.LIFT_DP * D, box.left, 0.01f);
        assertEquals(lh / 2f, box.top + box.height / 2f, 0.01f);
        SwitcherAnchor.Box onRight = SwitcherAnchor.place(lw, lh, 0f, lw - railW, 0f, lw, lh, lh,
            lw - railW / 2f, 10f, 300f, true, D);
        assertEquals(lw - railW - SwitcherAnchor.LIFT_DP * D, onRight.right(), 0.01f);
        assertEquals("clamped to the room's top", GUTTER, onRight.top, 0.01f);
    }

    @Test
    public void scrollKeepsThePickedChipWhole() {
        assertEquals(0f, SwitcherAnchor.scrollToShow(10f, 50f, 0f, 100f, 300f), 0f);
        assertEquals(60f, SwitcherAnchor.scrollToShow(120f, 160f, 0f, 100f, 300f), 0f);
        assertEquals(20f, SwitcherAnchor.scrollToShow(20f, 60f, 60f, 100f, 300f), 0f);
        assertEquals("never past the end", 200f, SwitcherAnchor.scrollToShow(280f, 400f, 0f, 100f, 300f), 0f);
    }
}
