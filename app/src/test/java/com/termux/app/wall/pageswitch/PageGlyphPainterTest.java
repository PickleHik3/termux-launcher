package com.termux.app.wall.pageswitch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.page.PageKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PageGlyphPainterTest {

    private static final int[] NUMBERS = {1, 2, 7, 9, 10, 12, 88, 99};
    /** A twentieth of a unit, for the digits' overshoot and the outline's float error. */
    private static final float SLACK = 0.05f;
    /** A lone digit's cap height, in units of the glyph's 24: over a quarter of it. */
    private static final float MIN_CAP_UNITS = 6.5f;
    private static final float[] DENSITIES = {2f, 2.625f, 3f, 3.5f};

    /** The distance from ({@code x}, {@code y}) to the rect, 0 inside it. */
    private static float distance(float x, float y, RectF r) {
        float dx = Math.max(Math.max(r.left - x, 0f), x - r.right);
        float dy = Math.max(Math.max(r.top - y, 0f), y - r.bottom);
        return (float) Math.hypot(dx, dy);
    }

    @Test public void aLoneDigitStandsLargerThanTwoAndEachCountOneSize() {
        PageGlyphPainter painter = new PageGlyphPainter();
        float[] one = new float[3];
        float[] two = new float[3];
        painter.placeNumber(PageKind.HOME, 1, one);
        painter.placeNumber(PageKind.TERMINAL, 12, two);
        assertTrue(one[2] + " vs " + two[2], one[2] > two[2] * 1.2f);
        for (int n = 1; n < 10; n++) {
            painter.placeNumber(PageKind.TERMINAL, n, two);
            assertEquals(one[2], two[2], 1e-4f);
        }
        painter.placeNumber(PageKind.HOME, 10, one);
        for (int n = 10; n < 100; n++) {
            painter.placeNumber(PageKind.TERMINAL, n, two);
            assertEquals(one[2], two[2], 1e-4f);
        }
    }

    @Test public void displayAndAssistantShowNoNumber() {
        PageGlyphPainter painter = new PageGlyphPainter();
        float[] layout = new float[3];
        assertFalse(painter.numberLayout(PageKind.DISPLAY, 2, layout));
        assertFalse(painter.numberLayout(PageKind.ASSISTANT, 2, layout));
        assertFalse(painter.numberLayout(PageKind.HOME, 0, layout));
    }
}
