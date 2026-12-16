package com.termux.view;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * A bare pane's band under the Workspace's top bar (2026-12-16): only lines that scrolled away
 * are drawn above the grid, enough to reach the view's top, none on the alternate screen.
 */
public class HistoryBandRowsTest {

    @Test
    public void theBandReachesTheViewsTop() {
        // Grid top 100 px down, 40 px lines: three lines cover it, the top one cut.
        assertEquals(3, TerminalView.historyBandRows(true, false, 100f, 40, 0, 50));
        assertEquals(2, TerminalView.historyBandRows(true, false, 80f, 40, 0, 50));
    }

    @Test
    public void onlyLinesThatScrolledAwayAreDrawn() {
        assertEquals("a fresh shell has none", 0, TerminalView.historyBandRows(true, false, 100f, 40, 0, 0));
        assertEquals("one line gone so far", 1, TerminalView.historyBandRows(true, false, 100f, 40, 0, 1));
        // Scrolled back to the transcript's top: nothing lies above it.
        assertEquals(0, TerminalView.historyBandRows(true, false, 100f, 40, -5, 5));
        assertEquals(2, TerminalView.historyBandRows(true, false, 100f, 40, -3, 5));
    }

    @Test
    public void noBandWhenOffOnTheAlternateScreenOrWithNoRoom() {
        assertEquals(0, TerminalView.historyBandRows(false, false, 100f, 40, 0, 50));
        assertEquals("a full-screen program shows plain ground", 0,
            TerminalView.historyBandRows(true, true, 100f, 40, 0, 50));
        assertEquals(0, TerminalView.historyBandRows(true, false, 0f, 40, 0, 50));
        assertEquals(0, TerminalView.historyBandRows(true, false, 100f, 0, 0, 50));
    }

    @Test
    public void rowZerosColoursFillTheMarginsOnlyBelowTheInset() {
        // No inset: the fill starts at the view's top, wherever the grid is drawn.
        assertEquals(-12f, TerminalView.paddingFillTopPx(0, 30f, 12f), 1e-3f);
        // Under a bar the inset clears, none above row 0: plain ground, or the old lines, there.
        assertEquals(30f, TerminalView.paddingFillTopPx(200, 30f, 230f), 1e-3f);
    }
}
