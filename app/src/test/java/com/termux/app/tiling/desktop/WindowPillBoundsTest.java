package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The window menu's anchor is the capsule: its centre is the window's, not the chevron's. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(application = android.app.Application.class)
public class WindowPillBoundsTest {

    private static final float D = 2f;
    private static final float WIDTH = 540f * D;

    @Test
    public void theAnchorIsCentredOnTheFrameNotOnTheChevron() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        Rect anchor = new Rect();
        WindowPill.bounds(capsule, anchor);
        assertEquals(WIDTH / 2f, anchor.exactCenterX(), 1f);
        Rect chevron = new Rect();
        float slot = capsule.width() / WindowPill.GLYPHS.length;
        chevron.set(Math.round(capsule.right - slot), Math.round(capsule.top), Math.round(capsule.right), Math.round(capsule.bottom));
        assertNotEquals(chevron.exactCenterX(), anchor.exactCenterX(), 1f);
        assertEquals(Math.round(capsule.bottom), anchor.bottom);
    }
}
