package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FacePosesTest {
    private static final int W = FaceParams.HERO;
    private static final float LIT = .25f;

    private final float[] accent = new float[W * 13];
    private final float[] white = new float[W * 13];

    private void renderPleased() {
        FaceParams p = new FaceParams();
        FacePoses.fill(FaceState.PLEASED, W, p);
        new FaceRaster(W).render(p, 0, accent, white);
    }

    private float at(int row, int col) {
        return accent[row * W + col] + white[row * W + col];
    }

    @Test
    public void pleasedEyesAreOpenArcsWithNothingLitUnderThem() {
        renderPleased();
        int[][] eyeColumns = {{2, 6}, {10, 14}};
        for (int[] cols : eyeColumns) {
            int lowest = -1;
            for (int row = 0; row < 9; row++) {
                for (int col = cols[0]; col <= cols[1]; col++) {
                    if (at(row, col) >= LIT) lowest = Math.max(lowest, row);
                }
            }
            assertTrue("an arc is lit", lowest >= 0);
            // The arc is the lit cells; below its lowest row, down to the mouth, all dark.
            for (int row = lowest + 1; row < 9; row++) {
                for (int col = cols[0]; col <= cols[1]; col++) {
                    assertTrue("row " + row + " col " + col, at(row, col) < LIT);
                }
            }
            // One stroke: each column holds one lit cell above the lowest row, outer columns lower.
            for (int col = cols[0]; col <= cols[1]; col++) {
                int lit = 0;
                for (int row = 0; row <= lowest; row++) if (at(row, col) >= LIT) lit++;
                assertEquals("column " + col, 1, lit);
            }
        }
    }

    @Test
    public void pleasedCheeksSitOutsideTheEyeColumns() {
        renderPleased();
        int[] cheekCols = {0, 1, 15, 16};
        for (int col : cheekCols) {
            assertTrue("cheek " + col, at(8, col) >= .3f);
            for (int row = 0; row < 8; row++) assertTrue(at(row, col) < LIT);
        }
        for (int col = 2; col <= 14; col++) assertTrue("row 8 col " + col, at(8, col) < LIT);
    }

    @Test
    public void everyStateHasAPoseAndLoopsHavePeriods() {
        FaceParams p = new FaceParams();
        for (FaceState s : FaceState.values()) {
            FacePoses.fill(s, FaceParams.MINI, p);
            assertEquals(FaceParams.MINI, p.width);
        }
        assertEquals(3.6, FacePoses.period(FaceState.LISTENING), 0);
        assertEquals(0, FacePoses.period(FaceState.PLEASED), 0);
    }
}
