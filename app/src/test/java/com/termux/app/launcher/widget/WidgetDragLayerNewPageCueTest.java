package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The trailing edge's new-page cue on the drag layer: it keeps the layer up with nothing carried,
 * outlives a dropped picture, and the layer goes once neither is left.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class WidgetDragLayerNewPageCueTest {
    private WidgetDragLayerView layer;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        layer = new WidgetDragLayerView(activity);
    }

    @Test public void theCueAloneKeepsTheLayerUp() {
        assertEquals(View.GONE, layer.getVisibility());
        layer.setNewPageCue(1, false);
        assertEquals(View.VISIBLE, layer.getVisibility());
        assertEquals(1, layer.newPageCue());
        assertFalse(layer.newPageCueArmed());
        layer.setNewPageCue(1, true);
        assertTrue(layer.newPageCueArmed());
        layer.setNewPageCue(0, true);
        assertEquals(0, layer.newPageCue());
        assertFalse("no cue, nothing armed", layer.newPageCueArmed());
        assertEquals(View.GONE, layer.getVisibility());
    }

    @Test public void aDroppedPictureLeavesTheCueUpAndTheCueGoingLeavesThePicture() {
        layer.setNewPageCue(1, false);
        layer.liftIcon(new ColorDrawable(0xFF00FF00), 48, new Rect(0, 0, 100, 100));
        layer.drop(null, false);
        assertFalse(layer.isLifted());
        assertEquals("the cue is still up", View.VISIBLE, layer.getVisibility());

        layer.liftIcon(new ColorDrawable(0xFF00FF00), 48, new Rect(0, 0, 100, 100));
        layer.setNewPageCue(0, false);
        assertEquals("the picture is still carried", View.VISIBLE, layer.getVisibility());
        layer.drop(null, false);
        assertEquals(View.GONE, layer.getVisibility());
    }

    @Test public void theLeadingEdgeIsNeverMarked() {
        layer.setNewPageCue(-1, true);
        assertEquals(0, layer.newPageCue());
        assertEquals(View.GONE, layer.getVisibility());
    }
}
