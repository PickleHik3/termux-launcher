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

    @Test
    public void aCarryGetsATileOfItsOwn() {
        java.util.List<android.graphics.drawable.Drawable> icons = new java.util.ArrayList<>();
        icons.add(new android.graphics.drawable.ColorDrawable(0xFF00FF00));
        icons.add(new android.graphics.drawable.ColorDrawable(0xFF0000FF));
        DeckFolderTile tile = new DeckFolderTile(icons, 0xFFFFFFFF);
        tile.setBounds(0, 0, 96, 96);
        android.graphics.drawable.Drawable copy = tile.getConstantState().newDrawable();
        org.junit.Assert.assertNotSame(tile, copy);
        org.junit.Assert.assertTrue(copy instanceof DeckFolderTile);
        copy.setBounds(500, 500, 540, 540);
        assertEquals(new Rect(0, 0, 96, 96), tile.getBounds());
    }
}
