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

    /** A window is a pip where it is tight, a tab on one line with room, a card on a taller item. */
    @Test public void aWindowsFormFollowsItsRoom() {
        float d = 2f;
        org.junit.Assert.assertEquals(WindowPips.Form.PIP, WindowPips.form(26f * d, 44f * d, d));
        org.junit.Assert.assertEquals(WindowPips.Form.TAB, WindowPips.form(WindowPips.TAB_LEAST_DP * d, 44f * d, d));
        org.junit.Assert.assertEquals(WindowPips.Form.CARD, WindowPips.form(WindowPips.CARD_LEAST_DP * d, 88f * d, d));
        org.junit.Assert.assertEquals("too narrow for a card", WindowPips.Form.PIP, WindowPips.form(30f * d, 88f * d, d));
    }

    /** The windows share the item's spare width, a tab each at most, never under their least cell. */
    @Test public void theWindowsTakeTheSpareWidth() {
        float d = 2f;
        float least = WindowPips.leastCellPx(44f * d, d);
        org.junit.Assert.assertEquals("three share 300", (300f - 2f * 4f) / 3f,
            WindowPips.spreadCellPx(3, 300f, 4f, least, 44f * d, d), 0.01f);
        org.junit.Assert.assertEquals("a tab at most", WindowPips.TAB_MOST_DP * d,
            WindowPips.spreadCellPx(2, 2000f, 4f, least, 44f * d, d), 0.01f);
        org.junit.Assert.assertEquals("never under the least", least,
            WindowPips.spreadCellPx(9, 100f, 4f, least, 44f * d, d), 0.01f);
        org.junit.Assert.assertEquals("a card at most on a taller item", WindowPips.CARD_MOST_DP * d,
            WindowPips.spreadCellPx(1, 2000f, 4f, WindowPips.leastCellPx(88f * d, d), 88f * d, d), 0.01f);
    }

    /** The accent fill is the pip's disc, and the whole tab once the cell is a tab: the drawer's and the move's one answer. */
    @Test public void theLitFillIsTheDiscOrTheWholeTab() {
        float d = 2f;
        float[] out = new float[4];
        WindowPips.lit(0f, 26f * d, 0f, 26f * d, d, out);
        org.junit.Assert.assertEquals("a disc", out[2] - out[0], out[3] - out[1], 0.01f);
        WindowPips.lit(0f, 90f * d, 0f, 26f * d, d, out);
        org.junit.Assert.assertTrue("the tab", out[2] - out[0] > 2f * (out[3] - out[1]));
    }

    /** Terminal only on a 420 dpi phone: the narrowest tab drew a round pip behind its glyph and number. */
    @Test public void theNarrowestTabIsLitWholeWhereverItStands() {
        float d = 2.625f;
        float cell = WindowPips.TAB_LEAST_DP * d;
        org.junit.Assert.assertEquals(WindowPips.Form.TAB, WindowPips.form(cell, 41f * d, d));
        float[] out = new float[4];
        for (float start : new float[] {225f, 225.3f, 225.48f}) {
            WindowPips.lit(start, start + cell, 0f, 41f * d, d, out);
            org.junit.Assert.assertTrue("at " + start, out[2] - out[0] > 1.1f * (out[3] - out[1]));
        }
    }

    @Test
    public void aTabWrapsItsNameBetweenItsLeastAndItsMost() {
        float d = 2f;
        float[] out = new float[3];
        WindowPips.hugTabsPx(new float[] {30f * d, 60f * d, 200f * d}, 3, 1000f * d, 2f * d, d, out);
        org.junit.Assert.assertEquals("a short name keeps the least tab", WindowPips.TAB_LEAST_DP * d, out[0], 0.01f);
        org.junit.Assert.assertEquals("a name that fits is wrapped", 60f * d, out[1], 0.01f);
        org.junit.Assert.assertEquals("a long name stops at the most", WindowPips.TAB_NAME_MOST_DP * d, out[2], 0.01f);
    }

    @Test
    public void tooLittleRoomCutsTheWidestTabsFirst() {
        float d = 1f;
        float[] out = new float[3];
        // 50 + 80 + 80 = 210 wanted, 170 + two gaps of 5 = 180 of room.
        WindowPips.hugTabsPx(new float[] {50f, 80f, 80f}, 3, 180f, 5f, d, out);
        org.junit.Assert.assertEquals("the short one stays whole", 50f, out[0], 0.01f);
        org.junit.Assert.assertEquals(60f, out[1], 0.01f);
        org.junit.Assert.assertEquals(60f, out[2], 0.01f);
    }

    /**
     * A tab's glyph and words keep their air inside the lit fill whatever its corner: the glyph
     * stood 3.5 dp from the fill's start and the number 5 dp from its end, which only a capsule's
     * round ends made look roomy; with a smaller Workspace corner the fill's edge crowded both.
     */
    @Test public void aTabsGlyphAndWordsKeepTheirAirInsideTheLitFill() {
        float d = 2.625f;
        float band = 44f * d;
        float height = PageSegments.heightPx(band, d);
        float top = PageSegments.top(band / 2f, height);
        float start = 100f;
        float end = start + 70f * d;
        float[] lit = new float[4];
        WindowPips.lit(start, end, top, height, d, lit);
        float[] disc = new float[4];
        WindowPips.tabDisc(start, end, top, height, d, disc);
        float glyph = WindowPips.GLYPH_DP * d;
        float glyphStart = (disc[0] + disc[2]) / 2f - glyph / 2f;
        assertEquals("the glyph stands its lead in from the fill", WindowPips.TAB_LEAD_DP * d, glyphStart - lit[0], 0.01f);
        assertEquals("the words start a gap after the glyph", WindowPips.TAB_GAP_DP * d,
            WindowPips.tabWordsStart(start, end, top, height, d) - (glyphStart + glyph), 0.01f);
        assertEquals("the words end their trail before the fill's end", WindowPips.TAB_TRAIL_DP * d,
            lit[2] - WindowPips.tabWordsEnd(start, end, top, height, d), 0.01f);
        assertEquals("the disc keeps the pip's size", disc[3] - disc[1], disc[2] - disc[0], 0.01f);
    }

    /** A tab asks for the room its glyph, its air and its words take, so the words are never cut by the air. */
    @Test public void aTabWantsItsWordsWithTheirAir() {
        float d = 2f;
        float band = 44f * d;
        float height = PageSegments.heightPx(band, d);
        float words = 20f * d;
        float want = WindowPips.tabWantPx(words, height, d);
        float room = WindowPips.tabWordsEnd(0f, want, 0f, height, d) - WindowPips.tabWordsStart(0f, want, 0f, height, d);
        assertEquals(words, room, 0.01f);
        assertTrue("the least tab holds a one-digit number (about 7 dp)",
            WindowPips.tabWantPx(7f * d, height, d) <= WindowPips.TAB_LEAST_DP * d);
    }
}
