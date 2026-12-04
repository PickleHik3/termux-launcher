package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The bar's host away from the dock: its thickness, its footprint and where it starts. */
public class AzBarHostGeometryTest {

    private static final float DENSITY = 2f;

    @Test
    public void theBarKeepsTheDocksOwnLetterBandAndChin() {
        assertEquals(38, AzBarHostGeometry.letterBandPx(DENSITY));
        assertEquals(20, AzBarHostGeometry.chinPx(DENSITY));
        assertEquals(58, AzBarHostGeometry.thicknessPx(DENSITY));
        assertEquals(0, AzBarHostGeometry.thicknessPx(0f));
    }

    @Test
    public void aColumnClaimsWhatItStartsPastPlusItsMarginsAndItself() {
        assertEquals(58 + 24 + 100, AzBarHostGeometry.footprintPx(100, 12, 58));
        assertEquals(58, AzBarHostGeometry.footprintPx(0, 0, 58));
        assertEquals(0, AzBarHostGeometry.footprintPx(-5, -5, 0));
    }

    @Test
    public void aTopHostIsTheBarAndTheAirAroundIt() {
        assertEquals(58 + 16, AzBarHostGeometry.rowHeightPx(8, 58));
        assertEquals(0, AzBarHostGeometry.rowHeightPx(0, 0));
    }

    /**
     * The column is the band the stack hands it, end to end. It used to subtract a top status
     * bar's height and the dock's, which was true while the side stacks stood outside the content
     * column; since they flank the canvas alone (P4) both of those are outside the band already,
     * and subtracting them left the letters bunched in the top third under a stub of a capsule.
     */
    @Test
    public void aColumnRunsTheWholeBandItIsGiven() {
        assertEquals(1362, AzBarHostGeometry.columnLengthPx(1362));
        assertEquals(0, AzBarHostGeometry.columnLengthPx(0));
        assertEquals(0, AzBarHostGeometry.columnLengthPx(-1));
    }

    /**
     * The Surface (320 dpi, density 2) at b5b19ef99: the rail's pill (2658..2716) is 58 wide on
     * the right edge. The letters were centred on the 34px band left over by the 1dp air and the
     * 11dp chin, at x 19 (2677 on screen, measured 2670..2683), 10 left of the pill's middle at
     * 2687. They stand on the middle now.
     */
    @Test
    public void aColumnsLettersStandOnThePillsMiddle() {
        int column = AzBarHostGeometry.thicknessPx(DENSITY);
        assertEquals(58, column);
        assertEquals(29f, AzBarHostGeometry.columnLetterCentrePx(column, 0f, false), 0f);
        assertEquals(2687f, 2658 + AzBarHostGeometry.columnLetterCentrePx(column, 0f, false), 0f);
        assertEquals(29f, AzBarHostGeometry.columnLetterCentrePx(column, 0f, true), 0f);
        // A phone in landscape (density 2.625): a 76px column, letters on 38.
        int phone = AzBarHostGeometry.thicknessPx(2.625f);
        assertEquals(76, phone);
        assertEquals(38f, AzBarHostGeometry.columnLetterCentrePx(phone, 0f, false), 0f);
    }

    @Test
    public void theWaveCarriesAColumnsLettersAwayFromItsRim() {
        assertEquals(29f - 6f, AzBarHostGeometry.columnLetterCentrePx(58, 6f, false), 0f);
        assertEquals(29f + 6f, AzBarHostGeometry.columnLetterCentrePx(58, 6f, true), 0f);
        assertEquals(29f, AzBarHostGeometry.columnLetterCentrePx(58, Float.NaN, true), 0f);
        assertEquals(0f, AzBarHostGeometry.columnLetterCentrePx(-4, 0f, true), 0f);
    }

    /**
     * A grouped column stands over Home's bar wherever it is placed from (12-04): read on a
     * Workspace (a one-row bar), with the drawer or the Dock editor holding the bar, it slid down
     * behind the Dock and stayed there once Home was back.
     */
    @Test
    public void aGroupedColumnStandsWhereAFreshHomePutsItAfterARoundTrip() {
        int hostBottom = 2200;
        int bandBottom = 2000;
        int gap = 16;
        int last = AzBarHostGeometry.homeBarTopAbovePx(true, 400, AzBarHostGeometry.NO_HOME_READING);
        int fresh = AzBarHostGeometry.groupedColumnFootPx(bandBottom, hostBottom - last, gap);
        // A Workspace's one-row bar, then the drawer's and the editor's: none of them is read.
        for (int other : new int[] {250, 170, 470}) {
            last = AzBarHostGeometry.homeBarTopAbovePx(false, other, last);
            assertEquals(400, last);
        }
        // Back on Home at rest: the same bar, the same foot.
        last = AzBarHostGeometry.homeBarTopAbovePx(true, 400, last);
        assertEquals(fresh, AzBarHostGeometry.groupedColumnFootPx(bandBottom, hostBottom - last, gap));
        // A bar Home itself changed (a keyboard, a Dock row) is read at once.
        assertEquals(520, AzBarHostGeometry.homeBarTopAbovePx(true, 520, last));
    }

    /** Off Home before any Home reading, each placement uses its own bar; none of them is kept. */
    @Test
    public void beforeAnyReadingOnHomeEachBarIsUsedOnceAndOnlyHomesIsKept() {
        int kept = AzBarHostGeometry.NO_HOME_READING;
        for (int offHome : new int[] {250, 170}) {
            assertEquals(offHome, AzBarHostGeometry.homeBarTopAbovePx(false, offHome, kept));
            kept = AzBarHostGeometry.nextHomeReadingPx(false, offHome, kept);
            assertEquals(AzBarHostGeometry.NO_HOME_READING, kept);
        }
        kept = AzBarHostGeometry.nextHomeReadingPx(true, 400, kept);
        assertEquals(400, kept);
        assertEquals(400, AzBarHostGeometry.homeBarTopAbovePx(false, 250, kept));
        assertEquals(400, AzBarHostGeometry.nextHomeReadingPx(false, 250, kept));
    }
}
