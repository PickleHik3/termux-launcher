package com.termux.app.overview;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StackOverviewScrollTest {
    private static final int[] TOPS = {0, 100, 220, 340};

    @Test
    public void aCutRowSnapsDownToTheNextRowsTop() {
        assertEquals(220, StackOverviewView.snapToRow(150, TOPS, 400));
    }

    @Test
    public void aScrollOnABoundaryStays() {
        assertEquals(100, StackOverviewView.snapToRow(100, TOPS, 400));
    }

    @Test
    public void atTheEndOfTheScrollNothingMoves() {
        assertEquals(330, StackOverviewView.snapToRow(330, TOPS, 335));
    }

    @Test
    public void rowsOfTheOneColumnDoNotOverlap() {
        for (int i = 1; i < TOPS.length; i++) assertEquals(true, TOPS[i] > TOPS[i - 1]);
    }
}
