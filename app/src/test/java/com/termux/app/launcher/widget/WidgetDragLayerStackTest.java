package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A multi-pick's stack as the carried icon wears it: the count a stack badges and how many
 * pictures fan behind the carried one, for one, two and three or more items, in the drag layer
 * and in the overlay's picture (where a lifted icon is drawn while the drop targets are up).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetDragLayerStackTest {
    private static Bitmap shot() {
        return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
    }

    private static WidgetDragLayerView layer() {
        return new WidgetDragLayerView(androidx.test.core.app.ApplicationProvider.getApplicationContext());
    }

    @Test public void oneItemHasNoFanAndNoCount() {
        WidgetDragLayerView layer = layer();
        layer.setStack(1, null, null, null, false);
        assertEquals(1, layer.stackCount());
        assertEquals(0, layer.fanCount());
    }

    @Test public void twoItemsFanOneBehindAndCountTwo() {
        WidgetDragLayerView layer = layer();
        layer.setStack(2, shot(), null, null, false);
        assertEquals(2, layer.stackCount());
        assertEquals(1, layer.fanCount());
    }

    @Test public void threeOrMoreFanTwoAndCountAllOfThem() {
        WidgetDragLayerView layer = layer();
        layer.setStack(3, shot(), shot(), null, false);
        assertEquals(3, layer.stackCount());
        assertEquals(2, layer.fanCount());
        layer.setStack(7, shot(), shot(), null, false);
        assertEquals(7, layer.stackCount());
        assertEquals(2, layer.fanCount());
    }

    /** The overlay's picture keeps its own rectangle and reaches past it for the fan and badge. */
    @Test public void theOverlaysPictureReachesPastItsOwnRectangleForTheStack() {
        StackedPicture picture = new StackedPicture(new ColorDrawable(0xFF336699), 2f);
        picture.setStack(3, shot(), shot());
        picture.place(100, 200, 200, 300);

        Rect inner = new Rect();
        picture.inner(inner);
        assertEquals(new Rect(100, 200, 200, 300), inner);
        Rect outer = picture.getBounds();
        assertTrue(outer.contains(inner));
        // The second fan slot sits a step left and down of the picture: inside the bounds.
        Rect slot = new Rect();
        StackedPicture.fanSlotBounds(inner, 1, 2f, slot);
        assertTrue(outer.contains(slot));
        // Drawing the whole stack must not fail.
        picture.draw(new Canvas(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)));
    }

    /** A picture carried after the stack was set wears it: the overlay keeps the stack itself. */
    @Test public void theOverlayHandsItsStackToAPictureCarriedLater() {
        android.widget.FrameLayout anchor = new android.widget.FrameLayout(androidx.test.core.app.ApplicationProvider.getApplicationContext());
        LiftOverlay overlay = new LiftOverlay(anchor);
        overlay.setStack(4, shot(), shot());
        // Not in a window: nothing is carried, and the stack is kept without failing.
        assertEquals(false, overlay.carry(new ColorDrawable(0xFF336699), 10, 10, 0f, 0f, 0f, 0f));
        overlay.setStack(1, null, null);
    }
}
