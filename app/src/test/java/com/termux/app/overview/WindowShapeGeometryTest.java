package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.TilingStack;

import org.junit.Test;

/** Overview's picture of a window and the pane a finger is on agree. */
public class WindowShapeGeometryTest {

    /** A tall window: one pane on top, two side by side below. */
    private static final Windows.Shape T = new Windows.Shape(new long[] {10, 20, 30},
        new float[] {0f, 0f, 1f, 0.5f, 0f, 0.5f, 0.5f, 1f, 0.5f, 0.5f, 1f, 1f}, 0.5f);

    @Test
    public void theSplitFitsTheBoxAtItsOwnAspectCentred() {
        float[] out = new float[12];
        // A 0.5 window in a 100 x 100 box: 50 wide, centred.
        WindowShapeGeometry.fit(T, 100f, 100f, 0f, out);
        assertEquals(25f, out[0], 0.01f);
        assertEquals(75f, out[2], 0.01f);
        assertEquals(0f, out[1], 0.01f);
        assertEquals(50f, out[3], 0.01f);
        assertEquals("the right half below", 50f, out[8], 0.01f);
        WindowShapeGeometry.fit(T, 100f, 100f, 4f, out);
        assertEquals("inset by half the gap", 27f, out[0], 0.01f);
    }

    @Test
    public void aFingerFindsThePaneDrawnUnderIt() {
        assertEquals(10, WindowShapeGeometry.paneAt(T, 100f, 100f, 50f, 20f));
        assertEquals(20, WindowShapeGeometry.paneAt(T, 100f, 100f, 30f, 80f));
        assertEquals(30, WindowShapeGeometry.paneAt(T, 100f, 100f, 70f, 80f));
        assertEquals("beside the window", TilingStack.NO_PANE, WindowShapeGeometry.paneAt(T, 100f, 100f, 10f, 50f));
    }

    @Test
    public void aWindowOfMoreThanThreePanesIsCountedNotDrawn() {
        Windows.Shape four = new Windows.Shape(new long[] {1, 2, 3, 4},
            new float[] {0f, 0f, 0.5f, 0.5f, 0.5f, 0f, 1f, 0.5f, 0f, 0.5f, 0.5f, 1f, 0.5f, 0.5f, 1f, 1f}, 1f);
        assertTrue(WindowShapeGeometry.drawn(T));
        assertFalse(WindowShapeGeometry.drawn(four));
        assertEquals("no pane of it is held", TilingStack.NO_PANE, WindowShapeGeometry.paneAt(four, 100f, 100f, 25f, 25f));
    }
}
