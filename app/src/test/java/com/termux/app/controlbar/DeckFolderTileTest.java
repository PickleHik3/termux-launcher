package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A dock folder's tile on the App deck: its first apps fanned out, inside the icon's square. */
@RunWith(RobolectricTestRunner.class)
public class DeckFolderTileTest {

    private static final int SIZE = 100;

    private Rect at(int index, int count) {
        Rect out = new Rect();
        DeckFolderTile.iconBounds(index, count, SIZE, out);
        return out;
    }

    @Test
    public void threeAppsFanBackMiddleFrontInsideTheTile() {
        Rect back = at(0, 3), middle = at(1, 3), front = at(2, 3);
        for (Rect r : new Rect[]{back, middle, front}) {
            assertTrue(r + " inside", r.left >= 0 && r.top >= 0 && r.right <= SIZE && r.bottom <= SIZE);
        }
        // The front is the largest and lowest; the back the smallest, up and to the left of it.
        assertTrue(front.width() > middle.width() && middle.width() > back.width());
        assertTrue(back.centerX() < front.centerX() && back.centerY() < front.centerY());
        assertTrue(middle.centerX() > front.centerX() && middle.centerY() < front.centerY());
    }

    @Test
    public void theFullFanFillsTheTileOnItsLongerSide() {
        Rect back = at(0, 3), middle = at(1, 3), front = at(2, 3);
        int left = Math.min(back.left, Math.min(middle.left, front.left));
        int right = Math.max(back.right, Math.max(middle.right, front.right));
        assertTrue("fills the width: " + left + ".." + right, left <= 1 && right >= SIZE - 1);
    }

    @Test
    public void twoAppsFanTheBackAndTheFrontAtTheSameScale() {
        assertEquals(0, DeckFolderTile.slot(0, 2));
        assertEquals(2, DeckFolderTile.slot(1, 2));
        // One scale for every fan; a pixel apart at most, from rounding where each one lands.
        assertEquals(at(0, 3).width(), at(0, 2).width(), 1);
        assertEquals(at(2, 3).width(), at(1, 2).width(), 1);
        // Centred on its own extent: as much room left of the pair as right of it.
        Rect back = at(0, 2), front = at(1, 2);
        int left = Math.min(back.left, front.left), right = Math.max(back.right, front.right);
        assertTrue(Math.abs(left - (SIZE - right)) <= 1);
    }

    @Test
    public void oneAppStandsAloneInTheMiddle() {
        Rect only = at(0, 1);
        assertEquals(SIZE / 2, only.centerX(), 1);
        assertEquals(SIZE / 2, only.centerY(), 1);
    }

    @Test
    public void onlyTheFirstThreeAppsShowAndTheBackOneIsFaded() {
        assertEquals(3, DeckFolderTile.PREVIEW);
        assertTrue(DeckFolderTile.ALPHA[0] < 1f);
        assertEquals(1f, DeckFolderTile.ALPHA[2], 0f);
    }

    @Test
    public void aCarryGetsATileOfItsOwn() {
        java.util.List<android.graphics.drawable.Drawable> icons = new java.util.ArrayList<>();
        icons.add(new android.graphics.drawable.ColorDrawable(0xFF00FF00));
        icons.add(new android.graphics.drawable.ColorDrawable(0xFF0000FF));
        DeckFolderTile tile = new DeckFolderTile(icons);
        tile.setBounds(0, 0, 96, 96);
        android.graphics.drawable.Drawable copy = tile.getConstantState().newDrawable();
        org.junit.Assert.assertNotSame(tile, copy);
        assertTrue(copy instanceof DeckFolderTile);
        copy.setBounds(500, 500, 540, 540);
        assertEquals(new Rect(0, 0, 96, 96), tile.getBounds());
    }
}
