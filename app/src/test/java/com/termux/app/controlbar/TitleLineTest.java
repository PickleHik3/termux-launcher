package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A bare window's title line: joined under the top row, or alone in its place. */
public class TitleLineTest {

    private static final float EPS = 1e-3f;
    private static final float DENSITY = 2.75f;
    /** The line: TitleBar's 18 dp at this density. */
    private static final int LINE = Math.round(18f * DENSITY);

    @Test
    public void joinedUnderTheRowItRunsTheRowsWidthSquareOnTop() {
        TitleLine.Place p = TitleLine.underRow(30, 1050, 200, LINE, 40f);
        assertEquals(30, p.left);
        assertEquals(1050, p.right);
        assertEquals(200, p.top);
        assertEquals(200, p.bandTop);
        assertEquals(200 + LINE, p.bottom);
        assertTrue(p.squareTop);
        assertTrue(p.joined);
        assertEquals(40f, p.cornerPx, EPS);
    }

    /** Below Android 13, as here, no view is cut to a part of a corner; from there on it is the row's own. */
    @Test
    public void aLargeRowCornerIsHeldToTheLinesHeight() {
        TitleLine.Place p = TitleLine.underRow(0, 1080, 200, LINE, 200f);
        assertEquals(LINE, p.cornerPx, EPS);
    }

    @Test
    public void squareRowCornersGiveASquareLine() {
        assertEquals(0f, TitleLine.underRow(0, 1080, 200, LINE, 0f).cornerPx, EPS);
    }

    @Test
    public void dockedAloneItReachesBehindTheStatusBarFromTheScreensTop() {
        // The layer starts 10 px down the window; the status bar is 80 px, the cutout 90 px.
        TitleLine.Place p = TitleLine.aloneAtTop(true, 1080, 24, 80, 90, 10, LINE, 24f * DENSITY, DENSITY);
        assertEquals(-10, p.top);
        assertEquals(80, p.bandTop);
        assertEquals(80 + LINE, p.bottom);
        assertEquals(0, p.left);
        assertEquals(1080, p.right);
        assertTrue(p.squareTop);
        assertFalse(p.joined);
    }

    @Test
    public void dockedAloneUnderFiveDpCornersIsSquare() {
        TitleLine.Place p = TitleLine.aloneAtTop(true, 1080, 0, 80, 0, 0, LINE, 4f * DENSITY, DENSITY);
        assertEquals(0f, p.cornerPx, EPS);
    }

    @Test
    public void floatingAloneItStandsWhereAFloatingRowStandsRoundAllRound() {
        TitleLine.Place p = TitleLine.aloneAtTop(false, 1080, 24, 80, 0, 0, LINE, 100f, DENSITY);
        int top = StatusPlacement.topBarTopPx(80, 0, DENSITY);
        assertEquals(top, p.top);
        assertEquals(top, p.bandTop);
        assertEquals(top + LINE, p.bottom);
        assertEquals(24, p.left);
        assertEquals(1080 - 24, p.right);
        assertFalse(p.squareTop);
        assertEquals(LINE / 2f, p.cornerPx, EPS);
    }

    @Test
    public void inFullScreenALoneLineRisesBesideTheCamera() {
        int[] box = {480, 0, 625, 136};
        int gap = StatusPlacement.topBarTopPx(0, 0, DENSITY);
        assertEquals("Floating, where a row with no cutout stands", 0,
            TitleLine.cutoutOverPx(box, false, 1080, 24, LINE, 136, 0f, DENSITY));
        assertEquals("Docked, the row's gap over its name", gap,
            TitleLine.cutoutOverPx(box, true, 1080, 24, LINE, 136, 0f, DENSITY));
        assertTrue("lower on a screen with round corners",
            TitleLine.cutoutOverPx(box, false, 1080, 24, LINE, 136, 60f * DENSITY, DENSITY) > 0);
        assertEquals("out of Full screen", 136,
            TitleLine.cutoutOverPx(null, false, 1080, 24, LINE, 136, 0f, DENSITY));
    }

    /** Turned on its side, the Dock beside the windows starts under the top row: the line's glass lay over its first icons. */
    @Test
    public void besideTheDockItEndsWhereTheWindowsDo() {
        TitleLine.Place row = TitleLine.underRow(0, 2400, 137, LINE, 40f);
        TitleLine.Place right = TitleLine.besideDock(row, 0, 378, 2400);
        assertEquals(0, right.left);
        assertEquals(2400 - 378, right.right);
        assertEquals(row.top, right.top);
        assertEquals(row.bottom, right.bottom);
        assertTrue(right.joined);
        assertEquals(378, TitleLine.besideDock(row, 378, 0, 2400).left);
        TitleLine.Place floating = TitleLine.underRow(20, 1980, 137, LINE, 40f);
        assertEquals("a row that ends beside the Dock already keeps its line", floating,
            TitleLine.besideDock(floating, 0, 378, 2400));
    }

    @Test
    public void onTheDockItStandsOnItsTopSquareBelow() {
        TitleLine.Place p = TitleLine.onDock(20, 1060, 2000, LINE, 30f);
        assertEquals(2000 - LINE, p.top);
        assertEquals(2000 - LINE, p.bandTop);
        assertEquals(2000, p.bottom);
        assertEquals(20, p.left);
        assertEquals(1060, p.right);
        assertFalse(p.squareTop);
        assertTrue(p.squareBottom);
        assertTrue(p.joined);
        assertEquals(30f, p.cornerPx, EPS);
    }
}
