package com.termux.app.terminal;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class PanePlacementPolicyTest {

    private static final float EPS = 1e-4f;

    @Test
    public void cellGeometry_roundsEdgesSoNeighboursShareTheirDivider() {
        int[] left = PanePlacementPolicy.cellGeometry(new float[]{0f, 0f, 1f / 3f, 1f}, 100, 40);
        int[] right = PanePlacementPolicy.cellGeometry(new float[]{1f / 3f, 0f, 1f, 1f}, 100, 40);
        assertArrayEquals(new int[]{0, 0, 33, 40}, left);
        assertArrayEquals(new int[]{33, 0, 67, 40}, right);
        assertEquals(100, left[2] + right[2]);
        assertNull(PanePlacementPolicy.cellGeometry(new float[]{0f, 0f, 1f, 1f}, 0, 40));
        assertEquals(10, PanePlacementPolicy.cellsIn(1005, 100));
        assertEquals(0, PanePlacementPolicy.cellsIn(1005, 0));
    }
}
