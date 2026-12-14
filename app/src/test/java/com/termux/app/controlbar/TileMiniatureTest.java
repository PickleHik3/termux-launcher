package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.Windows;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** The whole tiling as a window pip draws it (#486): rects in, normalised rects out. */
public class TileMiniatureTest {

    private static final float EPS = 1e-4f;

    /** A window of three: one window on top, two below (the window's fill order). */
    private static Windows.Shape three(long top, long bottomLeft, long bottomRight) {
        return new Windows.Shape(new long[] {top, bottomLeft, bottomRight}, new float[] {
            0f, 0f, 1f, 0.5f,
            0f, 0.5f, 0.5f, 1f,
            0.5f, 0.5f, 1f, 1f}, 0.45f);
    }

    private static Windows.Shape one(long id, float aspect) {
        return new Windows.Shape(new long[] {id}, new float[] {0f, 0f, 1f, 1f}, aspect);
    }

    private static float[] rect(TileMiniature m, int tile) {
        return new float[] {m.left(tile), m.top(tile), m.right(tile), m.bottom(tile)};
    }

    @Test
    public void threeTiledPanesGiveTheTopTheBottomLeftAndTheBottomRight() {
        TileMiniature m = TileMiniature.of(Collections.singletonList(three(7, 8, 9)));
        assertEquals(3, m.count());
        assertArrayEquals(new float[] {0f, 0f, 1f, 0.5f}, rect(m, m.tileOf(7)), EPS);
        assertArrayEquals(new float[] {0f, 0.5f, 0.5f, 1f}, rect(m, m.tileOf(8)), EPS);
        assertArrayEquals(new float[] {0.5f, 0.5f, 1f, 1f}, rect(m, m.tileOf(9)), EPS);
        assertTrue(m.outlined());
        assertFalse(m.alone());
    }

    @Test
    public void windowsStandSideBySideAtTheirOwnWidths() {
        TileMiniature m = TileMiniature.of(Arrays.asList(one(1, 0.5f), one(2, 1.5f)));
        assertArrayEquals("the narrow bay takes a quarter", new float[] {0f, 0f, 0.25f, 1f}, rect(m, 0), EPS);
        assertArrayEquals(new float[] {0.25f, 0f, 1f, 1f}, rect(m, 1), EPS);
    }

    @Test
    public void tilesKeepTheWindowsFillOrder() {
        TileMiniature m = TileMiniature.of(Arrays.asList(three(5, 4, 3), one(2, 0.45f)));
        assertEquals(0, m.tileOf(5));
        assertEquals(1, m.tileOf(4));
        assertEquals(2, m.tileOf(3));
        assertEquals(3, m.tileOf(2));
    }

    @Test
    public void aPaneWithNoPaneHasNoTile() {
        Windows.Shape unplaced = new Windows.Shape(new long[] {1, 2}, new float[] {0f, 0f, 1f, 1f, 0f, 0f, 0f, 0f}, 0.5f);
        TileMiniature m = TileMiniature.of(Collections.singletonList(unplaced));
        assertEquals(1, m.count());
        assertEquals(-1, m.tileOf(2));
        assertEquals("a minimised window is in no bay", -1, m.tileOf(99));
        assertTrue("the placed one fills the tiling alone", m.alone());
    }

    @Test
    public void noWindowsIsAnEmptyMiniature() {
        TileMiniature m = TileMiniature.of(Collections.<Windows.Shape>emptyList());
        assertEquals(0, m.count());
        assertFalse(m.alone());
    }

    @Test
    public void fourTilesAreOutlinedAndFiveFallBack() {
        Windows.Shape four = new Windows.Shape(new long[] {1, 2, 3}, three(1, 2, 3).panes, 0.45f);
        assertTrue(TileMiniature.of(Arrays.asList(four, one(4, 0.45f))).outlined());
        assertFalse(TileMiniature.of(Arrays.asList(four, one(4, 0.45f), one(5, 0.45f))).outlined());
        assertEquals(4, TileMiniature.MOST_OUTLINED);
    }

    @Test
    public void normaliseStretchesTheJointBoundsToOne() {
        float[] out = TileMiniature.normalise(new float[] {10f, 20f, 30f, 60f, 30f, 20f, 50f, 60f});
        assertArrayEquals(new float[] {0f, 0f, 0.5f, 1f, 0.5f, 0f, 1f, 1f}, out, EPS);
    }

    @Test
    public void normaliseLeavesAnAxisWithNoExtentWhole() {
        float[] out = TileMiniature.normalise(new float[] {0f, 5f, 2f, 5f});
        assertArrayEquals(new float[] {0f, 0f, 1f, 1f}, out, EPS);
    }

    @Test
    public void aSharedEdgeStandsHalfTheGapInAndTheBorderOnTheBox() {
        TileMiniature m = TileMiniature.of(Collections.singletonList(three(7, 8, 9)));
        float[] out = new float[4];
        m.placeTile(0, 0f, 0f, 13f, 11f, 1f, out);
        assertArrayEquals(new float[] {0f, 0f, 13f, 5f}, out, EPS);
        m.placeTile(1, 0f, 0f, 13f, 11f, 1f, out);
        assertArrayEquals(new float[] {0f, 6f, 6f, 11f}, out, EPS);
        m.placeTile(2, 0f, 0f, 13f, 11f, 1f, out);
        assertArrayEquals(new float[] {7f, 6f, 13f, 11f}, out, EPS);
    }

    @Test
    public void threePanesPipsAreDistinguishable() {
        TileMiniature m = TileMiniature.of(Collections.singletonList(three(7, 8, 9)));
        float[] a = new float[4];
        float[] b = new float[4];
        for (int i = 0; i < 3; i++) {
            for (int j = i + 1; j < 3; j++) {
                m.placeTile(i, 0f, 0f, 13f, 11f, 1f, a);
                m.placeTile(j, 0f, 0f, 13f, 11f, 1f, b);
                assertNotEquals(Arrays.toString(a), Arrays.toString(b));
            }
        }
    }

    @Test
    public void theFallbackKeepsANarrowTileAtTheLeastSideInsideTheBox() {
        TileMiniature m = TileMiniature.of(Arrays.asList(one(1, 1f), one(2, 1f), one(3, 1f), one(4, 1f),
            one(5, 1f), one(6, 1f)));
        float[] out = new float[4];
        // Six columns of 2px in a 12px box: the last grows to 3px and stays inside.
        m.placeOwn(5, 0f, 0f, 12f, 10f, 3f, out);
        assertArrayEquals(new float[] {9f, 0f, 12f, 10f}, out, EPS);
        m.placeOwn(2, 0f, 0f, 12f, 10f, 3f, out);
        assertArrayEquals("grown about its centre", new float[] {3.5f, 0f, 6.5f, 10f}, out, EPS);
    }

    @Test
    public void equalTilingsAreEqual() {
        assertEquals(TileMiniature.of(Collections.singletonList(three(1, 2, 3))),
            TileMiniature.of(Collections.singletonList(three(1, 2, 3))));
        assertNotEquals(TileMiniature.of(Collections.singletonList(three(1, 2, 3))),
            TileMiniature.of(Collections.singletonList(three(1, 3, 2))));
    }
}
