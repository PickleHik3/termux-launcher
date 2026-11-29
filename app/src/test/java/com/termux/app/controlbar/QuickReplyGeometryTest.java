package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The quick reply's card: above the floor with the keyboard up and down, never clipped at its corners. */
public class QuickReplyGeometryTest {

    private static final float D = 2.75f; // pong: 1080 x 2400
    private static final int W = 1080;
    private static final int STATUS = 120;

    @Test
    public void keyboardDownStandsAboveTheBarWithEveryLine() {
        int barTop = 2200;
        QuickReplyGeometry.Box box = QuickReplyGeometry.place(W, STATUS, barTop, 4, 26 * D, D, 1f);
        assertEquals(barTop - Math.round(QuickReplyGeometry.GAP_DP * D), box.bottom);
        assertEquals(4, box.lines);
        assertTrue(box.top > STATUS);
        assertEquals(W - box.right, box.left);
        assertTrue(box.width() <= W - 2 * Math.round(QuickReplyGeometry.GUTTER_DP * D));
    }

    @Test
    public void keyboardUpStandsAboveTheKeyboard() {
        int keyboardTop = 1500;
        QuickReplyGeometry.Box box = QuickReplyGeometry.place(W, STATUS, keyboardTop, 4, 26 * D, D, 1f);
        assertTrue(box.bottom <= keyboardTop);
        assertTrue(box.top >= STATUS);
        assertEquals(4, box.lines);
    }

    @Test
    public void aShortRoomShowsFewerLinesThenShrinks() {
        float r = 26 * D;
        int pad = QuickReplyGeometry.pad(r, D);
        int fixed = 2 * pad + Math.round(QuickReplyGeometry.HEADER_DP * D)
            + Math.round(QuickReplyGeometry.FIELD_DP * D) + 2 * Math.round(QuickReplyGeometry.SPACING_DP * D);
        int line = Math.round(QuickReplyGeometry.LINE_DP * D);
        int gap = Math.round(QuickReplyGeometry.GAP_DP * D);
        int floor = STATUS + 2 * gap + fixed + 2 * line;
        QuickReplyGeometry.Box two = QuickReplyGeometry.place(W, STATUS, floor, 4, r, D, 1f);
        assertEquals(2, two.lines);
        assertTrue(two.top >= STATUS + gap);
        QuickReplyGeometry.Box tiny = QuickReplyGeometry.place(W, STATUS, STATUS + 2 * gap + fixed, 4, r, D, 1f);
        assertEquals(1, tiny.lines);
        assertTrue(tiny.top >= STATUS + gap);
    }

    @Test
    public void insidesRunConcentricWithTheCorner() {
        for (float rDp : new float[] {0f, 12f, 26f, 40f, 80f}) {
            float r = rDp * D;
            int pad = QuickReplyGeometry.pad(r, D);
            // The padding clears the corner's cut at 45 degrees, so nothing inside is clipped.
            assertTrue(pad >= r * QuickReplyGeometry.CORNER_CUT - 0.5f);
            assertTrue(pad >= Math.round(QuickReplyGeometry.PAD_DP * D));
            assertEquals(Math.max(0f, r - pad), QuickReplyGeometry.innerRadius(r, pad), 0.001f);
        }
    }

    @Test
    public void largeTextWidensUpToTheRoom() {
        QuickReplyGeometry.Box big = QuickReplyGeometry.place(W, STATUS, 2200, 4, 26 * D, D, 1.3f);
        QuickReplyGeometry.Box normal = QuickReplyGeometry.place(W, STATUS, 2200, 4, 26 * D, D, 1f);
        assertTrue(big.width() >= normal.width());
        assertTrue(big.left >= Math.round(QuickReplyGeometry.GUTTER_DP * D) - 1);
    }
}
