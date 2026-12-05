package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The line round the subject Depth effects draws on the live screen. */
public class SubjectOutlineTest {

    @Test public void aSquareInFrontIsOutlinedAtItsEdgeOnly() {
        byte[] front = new byte[6 * 6];
        for (int y = 1; y < 5; y++) for (int x = 1; x < 5; x++) front[y * 6 + x] = (byte) 255;
        byte[] edge = SubjectOutline.edgeOf(front, 6, 6);
        int on = 0;
        for (byte b : edge) if (b != 0) on++;
        // A 4 x 4 block has 12 edge pixels; its 2 x 2 middle has none.
        assertEquals(12, on);
        assertEquals(0, edge[2 * 6 + 2]);
        assertEquals(0, edge[3 * 6 + 3]);
        assertTrue(SubjectOutline.any(edge));
    }

    @Test public void theBordersOfThePictureAreNotAnEdge() {
        byte[] front = new byte[4 * 4];
        java.util.Arrays.fill(front, (byte) 255);
        assertFalse(SubjectOutline.any(SubjectOutline.edgeOf(front, 4, 4)));
    }

    @Test public void nothingInFrontHasNoOutline() {
        assertFalse(SubjectOutline.any(SubjectOutline.edgeOf(new byte[16], 4, 4)));
    }
}
