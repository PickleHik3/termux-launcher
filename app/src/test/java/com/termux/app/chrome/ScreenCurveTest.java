package com.termux.app.chrome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A pane's glass keeps the bend of its text through the stacks and swaps it is built of. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ScreenCurveTest {

    private static final float[] RECT = {4f, 20f, 104f, 220f};

    private static final class Glass extends ColorDrawable implements ScreenCurve.Curved {
        float bend;
        final float[] rect = new float[4];

        @Override
        public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
            this.bend = bend;
            rect[0] = left;
            rect[1] = top;
            rect[2] = right;
            rect[3] = bottom;
        }
    }

    @Test
    public void aFrameLandingInCurvedGlassIsCurvedAsTheOneBeforeIt() {
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        Glass first = new Glass();
        worn.show(first);
        ScreenCurve.apply(new LayerDrawable(new Drawable[] {new ColorDrawable(0), worn}), 0.1f, RECT);
        assertEquals(0.1f, first.bend, 0f);
        assertArrayEquals(RECT, first.rect, 0f);

        Glass landed = new Glass();
        worn.show(landed);
        assertEquals("no flat frame between two curved ones", 0.1f, landed.bend, 0f);
        assertArrayEquals(RECT, landed.rect, 0f);

        ScreenCurve.apply(worn, 0f, RECT);
        assertEquals("the effect went off", 0f, landed.bend, 0f);
    }
}
