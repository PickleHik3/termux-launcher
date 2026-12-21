package com.termux.app.chrome;

import android.app.Application;
import android.os.Build;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/** The surfaces a slide redraws: a full list still takes the surface drawn last. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class FrameGlideTest {

    @After
    public void tearDown() {
        FrameGlide.clearForTest();
    }

    @Test
    public void aSurfaceDrawnAfterTheListFilledIsStillRedrawnByTheSlide() {
        int[] redrawn = new int[1];
        FrameGlide.Surface[] earlier = new FrameGlide.Surface[40];
        for (int i = 0; i < earlier.length; i++) {
            earlier[i] = () -> { };
            FrameGlide.noteDrawn(earlier[i]);
        }
        FrameGlide.Surface dock = () -> redrawn[0]++;
        FrameGlide.noteDrawn(dock);

        FrameGlide.moved();
        assertEquals(1, redrawn[0]);
    }
}
