package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The flush bar's glass reaches below the bar, so its rounded corners are clipped away. */
@RunWith(RobolectricTestRunner.class)
public class FlushGlassTest {

    @Test
    public void theGlassStandsTallerThanTheBarByItsRadius() {
        ColorDrawable inner = new ColorDrawable(0xFF000000);
        FlushGlass glass = new FlushGlass(inner, ControlBarPlacement.FlushEdge.BOTTOM, 30);
        glass.setBounds(0, 0, 400, 100);
        assertEquals(new Rect(0, 0, 400, 130), inner.getBounds());
    }

    @Test
    public void theGlassReachesPastWhicheverEdgeIsFlush() {
        ColorDrawable inner = new ColorDrawable(0xFF000000);
        new FlushGlass(inner, ControlBarPlacement.FlushEdge.TOP, 30).setBounds(0, 0, 400, 100);
        assertEquals(new Rect(0, -30, 400, 100), inner.getBounds());
        new FlushGlass(inner, ControlBarPlacement.FlushEdge.LEFT, 30).setBounds(0, 0, 100, 400);
        assertEquals(new Rect(-30, 0, 100, 400), inner.getBounds());
        new FlushGlass(inner, ControlBarPlacement.FlushEdge.RIGHT, 30).setBounds(0, 0, 100, 400);
        assertEquals(new Rect(0, 0, 130, 400), inner.getBounds());
    }

    @Test
    public void aSheetDrawnInTakesItsRimAlong() {
        ColorDrawable inner = new ColorDrawable(0xFF000000);
        FlushGlass glass = new FlushGlass(inner, 0, 30, 0, 0);
        glass.setBounds(0, 0, 400, 100);
        glass.cut(-10, 80);
        assertEquals(new Rect(0, -40, 400, 20), inner.getBounds());
        glass.cut(0, 0);
        assertEquals(new Rect(0, -30, 400, 100), inner.getBounds());
    }
}
