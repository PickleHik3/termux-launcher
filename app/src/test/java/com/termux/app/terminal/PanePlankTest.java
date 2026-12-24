package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A pressed terminal pane tips toward the finger and lands flat when it lifts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PanePlankTest {

    private View pane;
    private PanePlank plank;
    private long nanos;

    @Before public void setUp() {
        pane = new View(RuntimeEnvironment.getApplication());
        pane.layout(0, 0, 1080, 2000);
        plank = new PanePlank(pane);
    }

    @Test public void aPressTipsTowardTheFingerWithoutOvershoot() {
        plank.press(1f, 1f);
        for (int i = 0; i < 60; i++) {
            run(1);
            assertTrue("tilt overshot: " + pane.getRotationY(), pane.getRotationY() <= 1.1f + 1e-3f);
        }
        assertEquals(1.1f, pane.getRotationY(), 1e-4f);
        assertEquals(-1.1f, pane.getRotationX(), 1e-4f);
        assertTrue("it slides the same way", pane.getTranslationX() > 0f && pane.getTranslationY() > 0f);
        // An edge comes in by one dp at most, however large the pane.
        float density = pane.getResources().getDisplayMetrics().density;
        assertTrue(pane.getScaleY() < 1f);
        assertTrue((1f - pane.getScaleY()) * 2000 / 2f <= density + 1e-2f);
    }

    /**
     * Pong 12-23: a terminal pane pressed once stood a thousandth of a degree off flat from then
     * on, in a layer of its own for good, and its springs drew half a second of still frames.
     */
    @Test public void aLiftedPaneLandsExactlyFlatAndStopsDrawingOnceItLooksStill() {
        plank.press(0.9f, 0.9f);
        run(60);
        assertEquals("held at its lean", 0.88f, pane.getRotationY(), 1e-4f);

        plank.release();
        run(6);
        assertTrue("still on its way", pane.getRotationY() > 0.05f);
        run(36);
        assertEquals("flat within 0.7 s", 0f, pane.getRotationY(), 0f);
        assertEquals(0f, pane.getRotationX(), 0f);
        assertEquals("at its own size", 1f, pane.getScaleX(), 0f);
    }

    @Test public void aPaneGoingAwayMidPressIsPutBackFlat() {
        plank.press(0.95f, 0.05f);
        run(30);
        assertTrue(pane.getRotationY() > 0.5f);

        plank.reset();
        assertEquals(0f, pane.getRotationY(), 0f);
        assertEquals(0f, pane.getTranslationY(), 0f);
        assertEquals(1f, pane.getScaleX(), 0f);
    }

    private void run(int frames) {
        for (int i = 0; i < frames; i++) plank.doFrame(nanos += 16_666_666L);
    }
}
