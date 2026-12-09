package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A Workspace's window pips, in the Home pages' pill style (#486). */
public class WindowPipsTest {

    private static final float EPS = 1e-3f;

    @Test
    public void aPipIsAsTallAsTheHomePagesTrackAndSquare() {
        assertEquals(PageSegments.HEIGHT_DP * 2f, WindowPips.cellPx(200f, 2f), EPS);
        assertEquals("a short band narrows it", 20f, WindowPips.cellPx(20f, 2f), EPS);
    }

    @Test
    public void pipsPackWithTheirGap() {
        assertEquals(0f, WindowPips.packedPx(0, 28f, 2f), EPS);
        assertEquals(28f, WindowPips.packedPx(1, 28f, 2f), EPS);
        assertEquals(88f, WindowPips.packedPx(3, 28f, 2f), EPS);
    }

    @Test
    public void theDiscIsTheLitFillSquaredToACircle() {
        float[] out = new float[4];
        WindowPips.disc(0f, 28f, 0f, 28f, 1f, out);
        assertArrayEquals(new float[] {3f, 3f, 25f, 25f}, out, EPS);
        // A wider cell keeps a circle on its centre.
        WindowPips.disc(0f, 40f, 0f, 28f, 1f, out);
        assertEquals(out[2] - out[0], out[3] - out[1], EPS);
        assertEquals(20f, (out[0] + out[2]) / 2f, EPS);
    }

    @Test
    public void contentShrinksOnlyWhenTheCellIsNarrowed() {
        assertEquals(1f, WindowPips.scale(28f, 28f, 1f), EPS);
        assertEquals(1f, WindowPips.scale(60f, 56f, 2f), EPS);
        assertEquals(0.5f, WindowPips.scale(14f, 28f, 1f), EPS);
    }

    @Test
    public void theMiniatureBoxIsUprightAndWiderThanTall() {
        float[] out = new float[4];
        WindowPips.miniatureBox(14f, 14f, 1f, 1f, out);
        assertEquals(WindowPips.MINIATURE_WIDTH_DP, out[2] - out[0], EPS);
        assertEquals(WindowPips.MINIATURE_HEIGHT_DP, out[3] - out[1], EPS);
        assertTrue(out[2] - out[0] > out[3] - out[1]);
        assertEquals(14f, (out[1] + out[3]) / 2f, EPS);
    }

    @Test
    public void theCornerMarkSitsOnTheDiscsTopRight() {
        float[] out = new float[4];
        WindowPips.cornerMark(3f, 3f, 25f, 25f, 1f, 1f, out);
        float cx = (out[0] + out[2]) / 2f;
        float cy = (out[1] + out[3]) / 2f;
        assertTrue("right of centre", cx > 14f);
        assertTrue("above centre", cy < 14f);
        assertEquals(WindowPips.CORNER_MARK_DP, out[2] - out[0], EPS);
        // On the disc's edge, nudged out along the diagonal.
        float lean = (float) (11f / Math.sqrt(2.0)) + WindowPips.CORNER_OUT_DP;
        assertEquals(14f + lean, cx, EPS);
        assertEquals(14f - lean, cy, EPS);
    }

    @Test
    public void theFocusedPipsInkStandsOutOnTheAccent() {
        assertEquals("the board's light blue takes the dark ink", WindowPips.ON_LIGHT_ACCENT,
            WindowPips.onAccent(0xFF9BD4FA));
        assertEquals(WindowPips.ON_DARK_ACCENT, WindowPips.onAccent(0xFF0D47A1));
        assertEquals(WindowPips.ON_LIGHT_ACCENT, WindowPips.onAccent(0xFFFFFFFF));
    }

    /** A Dock item shows as many window marks as it holds, then "+n"; a wider one shows more; the front one always shows. */
    @org.junit.Test public void aDockItemsMarksFoldByItsWidth() {
        WindowPips.Fold all = WindowPips.fold(3, 0, 100f, 20f, 4f);
        org.junit.Assert.assertEquals(0, all.first);
        org.junit.Assert.assertEquals(3, all.shown);
        org.junit.Assert.assertEquals(0, all.hidden);
        // Room for four cells: three pips and "+n".
        WindowPips.Fold some = WindowPips.fold(9, 1, 92f, 20f, 4f);
        org.junit.Assert.assertEquals(3, some.shown);
        org.junit.Assert.assertEquals(6, some.hidden);
        org.junit.Assert.assertEquals(0, some.first);
        WindowPips.Fold wider = WindowPips.fold(9, 1, 188f, 20f, 4f);
        org.junit.Assert.assertTrue("wider shows more", wider.shown > some.shown);
        WindowPips.Fold late = WindowPips.fold(9, 7, 92f, 20f, 4f);
        org.junit.Assert.assertTrue("the window in front shows", late.first <= 7 && 7 < late.first + late.shown);
        WindowPips.Fold none = WindowPips.fold(0, -1, 92f, 20f, 4f);
        org.junit.Assert.assertEquals(0, none.shown);
        WindowPips.Fold tight = WindowPips.fold(5, 4, 10f, 20f, 4f);
        org.junit.Assert.assertEquals("one pip at least", 1, tight.shown);
        org.junit.Assert.assertEquals(4, tight.first);
    }
}
