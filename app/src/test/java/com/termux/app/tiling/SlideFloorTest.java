package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.KeyboardMove;

import org.junit.Test;

public class SlideFloorTest {

    private static final float EPS = 1e-3f;

    @Test
    public void keyboardDownHasNoFloor() {
        assertTrue(Float.isNaN(SlideFloor.bottomPx(false, Float.NaN, 2000, 0)));
    }

    @Test
    public void keyboardUpAtRestIsTheViewsVisibleBottom() {
        // The view already ends above the bar and the keyboard: the floor is its bottom, fixed
        // while a page's translation slides it through.
        assertEquals(1200f, SlideFloor.bottomPx(true, Float.NaN, 1200, 0), EPS);
        assertEquals(1150f, SlideFloor.bottomPx(true, Float.NaN, 1200, 50), EPS);
    }

    @Test
    public void duringTheMoveTheFloorIsTheKeyboardsTop() {
        float roomBottom = 1900f;
        int travel = 700;
        // Up or down, keyboard-up flag either way: the keyboard's top as KeyboardMove draws it.
        for (float offset : new float[] {0f, 350f, 700f}) {
            float top = KeyboardMove.keyboardTopPx(roomBottom, travel, offset);
            assertEquals(top, SlideFloor.bottomPx(true, top, 2000, 0), EPS);
            assertEquals(top, SlideFloor.bottomPx(false, top, 2000, 0), EPS);
        }
    }

    @Test
    public void theRestsFloorStandsTheRoomsEdgeBelowTheLandedMove() {
        // Opening lands with the keyboard's top on the room's bottom of the view laid out for it
        // up (700 shorter); at rest the floor is the view's own bottom, the room's edge lower, so
        // the air and focus halo along the windows' foot show at rest as they always have.
        float edge = 8f;
        int downHeight = 2000;
        int travel = 700;
        float landed = KeyboardMove.keyboardTopPx(downHeight - edge, travel, 0f);
        float rest = SlideFloor.bottomPx(true, Float.NaN, downHeight - travel, 0);
        assertEquals(edge, rest - landed, EPS);
        assertTrue(rest <= downHeight - travel);
    }

    @Test
    public void neverAboveTheViewsTopAndNoneBeforeLayout() {
        assertEquals(0f, SlideFloor.bottomPx(true, -40f, 2000, 0), EPS);
        assertTrue(Float.isNaN(SlideFloor.bottomPx(true, Float.NaN, 0, 0)));
        assertEquals(0f, SlideFloor.bottomPx(true, Float.NaN, 30, 60), EPS);
    }
}
