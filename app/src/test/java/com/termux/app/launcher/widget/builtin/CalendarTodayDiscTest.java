package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CalendarTodayDiscTest {
    private final float[] out = new float[3];

    private float radius(float w, float h, float pitchX, float pitchY) {
        CalendarTodayDisc.fit(10f, 10f, w, h, pitchX, pitchY, 2f, out);
        return out[2];
    }

    @Test public void holdsItsNumberWhereThereIsRoom() {
        assertTrue(Math.hypot(14f, 9f) / 2f < radius(14f, 9f, 40f, 40f));
    }

    @Test public void endsShortOfTheNumbersBesideAndBelowIt() {
        assertEquals("beside", 24f - 7f - 2f, radius(14f, 20f, 24f, 60f), 0.001f);
        assertEquals("below", 16f - 4.5f - 2f, radius(14f, 9f, 60f, 16f), 0.001f);
        assertEquals("no room at all", 0f, radius(14f, 9f, 8f, 5f), 0f);
    }

    /** Today's mark was drawn half on its shape and half off it, or in the shape's own colour. */
    @Test public void todaysMarkStandsWhollyOnItsShapeOrWhollyUnderIt() {
        // The number ends at 14, the shape at 22; the mark is 4 across and keeps 1 of the shape.
        assertEquals("on it already", 17f, CalendarTodayDisc.markY(17f, 2f, 14f, 22f, 1f), 0f);
        assertEquals("across the edge: moved in", 19f,
            CalendarTodayDisc.markY(21f, 2f, 14f, 22f, 1f), 0f);
        assertEquals("under it already", 25f, CalendarTodayDisc.markY(25f, 2f, 14f, 22f, 1f), 0f);
        assertEquals("no room under the number: moved out", 25f,
            CalendarTodayDisc.markY(21f, 2f, 18f, 22f, 1f), 0f);
    }
}
