package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The pinned run without a deck (one row, the rail): pages of what fits, so no pin is lost. */
public class RunPagesTest {

    @Test
    public void everyPinThatFitsShowsAndNeedsNoPages() {
        assertFalse(RunPages.paged(5, 5));
        assertEquals(5, RunPages.perPage(5, 5));
        assertEquals(1, RunPages.pageCount(5, 3));
    }

    @Test
    public void moreThanFitGiveTheLastCellToTheNextApps() {
        // Five cells, nine pins: four a page, three pages, and the ninth is on the third.
        assertTrue(RunPages.paged(5, 9));
        assertEquals(4, RunPages.perPage(5, 9));
        assertEquals(3, RunPages.pageCount(5, 9));
    }

    @Test
    public void aRunOfOneCellShowsItsPinWithoutPages() {
        assertFalse(RunPages.paged(1, 4));
        assertEquals(1, RunPages.perPage(1, 4));
        assertEquals(0, RunPages.perPage(0, 4));
    }

    @Test
    public void theNextPageAfterTheLastIsTheFirst() {
        assertEquals(1, RunPages.next(0, 3));
        assertEquals(0, RunPages.next(2, 3));
        assertEquals(0, RunPages.next(0, 1));
    }
}
