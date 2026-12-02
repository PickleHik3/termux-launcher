package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A dock folder's tile on the App deck: its first apps in a two-by-two grid, centred. */
@RunWith(RobolectricTestRunner.class)
public class DeckFolderTileTest {

    private final Rect out = new Rect();

    @Test
    public void fourAppsFillATwoByTwoGridCentredInTheTile() {
        // 100 px: minis of 34, a gap of 6, so a 74 px block from 13.
        DeckFolderTile.miniBounds(0, 4, 100, out);
        assertEquals(new Rect(13, 13, 47, 47), out);
        DeckFolderTile.miniBounds(3, 4, 100, out);
        assertEquals(new Rect(53, 53, 87, 87), out);
    }

    @Test
    public void twoAppsMakeOneCentredRow() {
        DeckFolderTile.miniBounds(0, 2, 100, out);
        assertEquals(new Rect(13, 33, 47, 67), out);
        DeckFolderTile.miniBounds(1, 2, 100, out);
        assertEquals(new Rect(53, 33, 87, 67), out);
    }

    @Test
    public void aThirdAppSitsCentredUnderTheFirstRow() {
        DeckFolderTile.miniBounds(2, 3, 100, out);
        assertEquals(new Rect(33, 53, 67, 87), out);
    }
}
