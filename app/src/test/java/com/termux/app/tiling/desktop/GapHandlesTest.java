package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class GapHandlesTest {

    /** The upright handle lay over half a pixel at both sides: blurred, and wider than the flat one. */
    @Test
    public void anUprightHandleAtRestIsAsCrispAndAsLargeAsAFlatOne() {
        float[] drawn = new float[4];
        Canvas canvas = new Canvas() {
            @Override
            public void drawRoundRect(float left, float top, float right, float bottom, float rx, float ry, @NonNull Paint paint) {
                drawn[0] = left;
                drawn[1] = top;
                drawn[2] = right;
                drawn[3] = bottom;
            }
        };
        GapHandles handles = new GapHandles(2.625f);
        View strip = new View(RuntimeEnvironment.getApplication());

        handles.draw(canvas, strip, 0, 540f, 660f, false, 800f);
        assertArrayEquals(new float[] {538f, 618f, 543f, 702f}, drawn, 0f);

        handles.draw(canvas, strip, 0, 275f, 1089.5f, true, 500f);
        assertArrayEquals(new float[] {233f, 1087f, 317f, 1092f}, drawn, 0f);
    }
}
