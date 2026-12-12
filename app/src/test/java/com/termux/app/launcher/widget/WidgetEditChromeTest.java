package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The widget edit chrome's geometry (#506): handle hit areas and where the pill and chip stand. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WidgetEditChromeTest {
    // 1 px = 1 dp throughout, so the numbers read as the board's.
    private static final float HIT = WidgetEditChrome.HANDLE_HIT_DP;
    private static final float RING = WidgetEditChrome.RING_OFFSET_DP;
    private static final float GAP = WidgetEditChrome.CLEARANCE_DP;
    private static final RectF SCREEN = new RectF(0f, 0f, 412f, 800f);

    @Test public void theDimmedDockIsTheOneShown() {
        // Under Trmx the control bar is the dock and v1's bars stand down.
        assertEquals("bar", WidgetEditChrome.dimmedDock("bar", "v1"));
        // Without it, v1's bar is the dock.
        assertEquals("v1", WidgetEditChrome.dimmedDock(null, "v1"));
        assertNull(WidgetEditChrome.dimmedDock(null, null));
    }

    @Test public void aHandleIsGrabbedAnywhereInItsFortyEightDpSquare() {
        RectF frame = new RectF(100f, 200f, 300f, 400f);
        // The bar is 7 dp thick, the square 48: 23 dp out from the edge still takes it.
        assertEquals(WidgetEditPolicy.Handle.LEFT,
            WidgetEditChrome.handleAt(frame, true, true, 100f - 23f, 300f + 23f, HIT));
        assertEquals(WidgetEditPolicy.Handle.RIGHT,
            WidgetEditChrome.handleAt(frame, true, true, 300f + 20f, 300f, HIT));
        assertEquals(WidgetEditPolicy.Handle.TOP,
            WidgetEditChrome.handleAt(frame, true, true, 200f + 23f, 200f - 23f, HIT));
        assertEquals(WidgetEditPolicy.Handle.BOTTOM,
            WidgetEditChrome.handleAt(frame, true, true, 200f, 400f + 10f, HIT));
        assertNull("past the square the press is the widget's",
            WidgetEditChrome.handleAt(frame, true, true, 100f - 25f, 300f, HIT));
        assertNull("the frame's middle is not a handle",
            WidgetEditChrome.handleAt(frame, true, true, 200f, 300f, HIT));
    }

    @Test public void onlyResizableEdgesHaveHandles() {
        RectF frame = new RectF(100f, 200f, 300f, 400f);
        assertNull(WidgetEditChrome.handleAt(frame, false, true, 100f, 300f, HIT));
        assertNull(WidgetEditChrome.handleAt(frame, true, false, 200f, 200f, HIT));
    }

    @Test public void onASmallWidgetTheNearerHandleWins() {
        RectF frame = new RectF(100f, 100f, 140f, 140f);
        assertEquals(WidgetEditPolicy.Handle.TOP,
            WidgetEditChrome.handleAt(frame, true, true, 125f, 102f, HIT));
        assertEquals(WidgetEditPolicy.Handle.LEFT,
            WidgetEditChrome.handleAt(frame, true, true, 102f, 125f, HIT));
    }

    @Test public void barsAreShortAlongTheirEdgeAndThinAcrossIt() {
        RectF frame = new RectF(100f, 200f, 300f, 400f);
        RectF bar = new RectF();
        WidgetEditChrome.handleBar(WidgetEditPolicy.Handle.LEFT, frame, 30f, 7f, bar);
        assertEquals(new RectF(96.5f, 285f, 103.5f, 315f), bar);
        WidgetEditChrome.handleBar(WidgetEditPolicy.Handle.BOTTOM, frame, 30f, 7f, bar);
        assertEquals(new RectF(185f, 396.5f, 215f, 403.5f), bar);
    }

    @Test public void theChipStandsAboveTheFrameAtItsStart() {
        RectF frame = new RectF(100f, 200f, 300f, 400f);
        RectF chip = new RectF();
        WidgetEditChrome.place(frame, SCREEN, RING, GAP, 40f, 22f, chip);
        assertEquals(frame.left - RING, chip.left, 0.01f);
        assertEquals(frame.top - RING - GAP, chip.bottom, 0.01f);
    }

    @Test public void aTopRowWidgetWearsTheChipBelow() {
        RectF frame = new RectF(8f, 6f, 200f, 200f);
        RectF chip = new RectF();
        WidgetEditChrome.place(frame, SCREEN, RING, GAP, 40f, 22f, chip);
        assertEquals(frame.bottom + RING + GAP, chip.top, 0.01f);
        assertInside(chip);
    }

    @Test public void aWidgetFillingTheScreenTucksTheChipInside() {
        RectF frame = new RectF(8f, 6f, 404f, 794f);
        RectF chip = new RectF();
        WidgetEditChrome.place(frame, SCREEN, RING, GAP, 40f, 22f, chip);
        assertEquals(frame.top + GAP, chip.top, 0.01f);
        assertInside(chip);
    }

    @Test public void theChipNeverLeavesTheScreenAtTheEdges() {
        RectF chip = new RectF();
        // Every widget position across the screen, including ones hanging off it mid-drag.
        for (float left = -60f; left < SCREEN.right; left += 37f) {
            for (float top = -40f; top < SCREEN.bottom; top += 53f) {
                RectF frame = new RectF(left, top, left + 66f, top + 76f);
                WidgetEditChrome.place(frame, SCREEN, RING, GAP, 40f, 22f, chip);
                assertInside(chip);
            }
        }
    }

    private static void assertInside(RectF rect) {
        assertTrue(rect + " inside " + SCREEN, rect.left >= SCREEN.left - 0.01f
            && rect.top >= SCREEN.top - 0.01f && rect.right <= SCREEN.right + 0.01f
            && rect.bottom <= SCREEN.bottom + 0.01f);
    }
}
