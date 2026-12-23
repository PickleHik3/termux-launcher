package com.termux.app.launcher.paging;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The dock's page arithmetic, exercised without inflating the row it used to live in. */
public class DockPagingModelTest {

    private static final float DENSITY = 2f;

    // ------------------------------------------------------------ pinned pages

    // --------------------------------------------------------------- A–Z pages

    @Test
    public void anEmptyAzCandidateListIsOneEmptyPage() {
        assertArrayEquals(new int[]{0}, DockPagingModel.azPageStarts(0, 4));
        assertEquals(1, DockPagingModel.azPageCount(0, 4));
        assertEquals(0, DockPagingModel.azPageStart(0, 3, 4));
    }

    @Test
    public void azPagesAdvanceARowAtATime() {
        assertArrayEquals(new int[]{0, 3, 6, 9}, DockPagingModel.azPageStarts(12, 3));
        assertEquals(4, DockPagingModel.azPageCount(12, 3));
    }

    @Test
    public void theLastAzPageIsPulledBackSoItRendersAFullRow() {
        // 10 entries over 3 slots: the tail page starts at 7, not at 9, so no short row is drawn.
        assertArrayEquals(new int[]{0, 3, 6, 7}, DockPagingModel.azPageStarts(10, 3));
        assertEquals(7, DockPagingModel.azPageStart(10, 3, 3));
        assertEquals(10, DockPagingModel.azPageEnd(10, 3, 3));
        // A single overflowing entry shifts the second page by one.
        assertArrayEquals(new int[]{0, 1}, DockPagingModel.azPageStarts(4, 3));
    }

    @Test
    public void azCandidatesThatFitOnOnePageDoNotPaginate() {
        assertArrayEquals(new int[]{0}, DockPagingModel.azPageStarts(3, 3));
        assertArrayEquals(new int[]{0}, DockPagingModel.azPageStarts(1, 3));
        assertEquals(1, DockPagingModel.azPageCount(3, 3));
    }

    @Test
    public void azPageIndexesAreClampedIntoRange() {
        assertEquals(0, DockPagingModel.azPageStart(10, -5, 3));
        assertEquals(7, DockPagingModel.azPageStart(10, 99, 3));
    }

    @Test
    public void azPageBoundsNeverRunPastTheCandidates() {
        assertEquals(0, DockPagingModel.azPageStart(10, 0, 3));
        assertEquals(3, DockPagingModel.azPageEnd(10, 0, 3));
        assertEquals(2, DockPagingModel.azPageEnd(2, 0, 3));
        assertEquals(0, DockPagingModel.azPageEnd(0, 0, 3));
    }

    // ---------------------------------------------------------- page signature

    // --------------------------------------------------------- index handling

    @Test
    public void pageIndexesWrapInBothDirections() {
        assertEquals(0, DockPagingModel.wrap(3, 3));
        assertEquals(2, DockPagingModel.wrap(-1, 3));
        assertEquals(1, DockPagingModel.wrap(4, 3));
        assertEquals(0, DockPagingModel.wrap(-3, 3));
    }

    @Test
    public void wrappingHandlesEmptyAndSinglePageRows() {
        assertEquals(0, DockPagingModel.wrap(5, 0));
        assertEquals(0, DockPagingModel.wrap(-5, 1));
        assertEquals(0, DockPagingModel.wrap(0, -2));
    }

    @Test
    public void clampingKeepsAPageIndexInsideTheRow() {
        assertEquals(0, DockPagingModel.clampPage(-4, 3));
        assertEquals(2, DockPagingModel.clampPage(9, 3));
        assertEquals(1, DockPagingModel.clampPage(1, 3));
        assertEquals(0, DockPagingModel.clampPage(4, 0));
    }

    // ------------------------------------------------------------ drag physics

    /** A fixed digest of paged entries: keys plus whether each icon has loaded. */

    // ------------------------------------------------------------------- the rail

}
