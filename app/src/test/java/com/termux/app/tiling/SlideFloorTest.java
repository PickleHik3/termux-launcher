package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.KeyboardMove;

import org.junit.Test;

public class SlideFloorTest {

    private static final float EPS = 1e-3f;

    @Test
    public void keyboardDownHasNoFloor() {
        assertTrue(Float.isNaN(SlideFloor.bottomPx(false, Float.NaN, 2000, 0, 2000)));
    }

    @Test
    public void keyboardUpAtRestIsTheViewsVisibleBottom() {
        // The view already ends above the bar and the keyboard: the floor is its bottom, fixed
        // while a page's translation slides it through.
        assertEquals(1200f, SlideFloor.bottomPx(true, Float.NaN, 1200, 0, 1200), EPS);
        assertEquals(1150f, SlideFloor.bottomPx(true, Float.NaN, 1200, 50, 1200), EPS);
    }

    @Test
    public void duringTheMoveTheFloorIsTheKeyboardsTop() {
        float roomBottom = 1900f;
        int travel = 700;
        // Up or down, keyboard-up flag either way: the keyboard's top as KeyboardMove draws it.
        for (float offset : new float[] {0f, 350f, 700f}) {
            float top = KeyboardMove.roomBottomPx(roomBottom, travel, offset, travel);
            assertEquals(top, SlideFloor.bottomPx(true, top, 2000, 0, 2000), EPS);
            assertEquals(top, SlideFloor.bottomPx(false, top, 2000, 0, 2000), EPS);
        }
    }

    @Test
    public void theRestsFloorStandsTheRoomsEdgeBelowTheLandedMove() {
        // Opening lands with the keyboard's top on the room's bottom of the view laid out for it
        // up (700 shorter); at rest the floor is the view's own bottom, the room's edge lower, so
        // the air and focus halo along the panes' foot show at rest as they always have.
        float edge = 8f;
        int downHeight = 2000;
        int travel = 700;
        float landed = KeyboardMove.roomBottomPx(downHeight - edge, travel, 0f, travel);
        float rest = SlideFloor.bottomPx(true, Float.NaN, downHeight - travel, 0, downHeight - travel);
        assertEquals(edge, rest - landed, EPS);
        assertTrue(rest <= downHeight - travel);
    }

    @Test
    public void neverAboveTheViewsTopAndNoneBeforeLayout() {
        assertEquals(0f, SlideFloor.bottomPx(true, -40f, 2000, 0, 2000), EPS);
        assertTrue(Float.isNaN(SlideFloor.bottomPx(true, Float.NaN, 0, 0, 0)));
        assertEquals(0f, SlideFloor.bottomPx(true, Float.NaN, 30, 60, 30), EPS);
    }

    @Test
    public void aClosingMovesFirstFramesMeasureFromTheRememberedDownRoom() {
        // The room still stands keyboard-up (1300 tall) when the close begins: the floor is
        // measured from the down room's bottom (2000 tall), so it sits on the keyboard's top.
        float top = 100f;
        float down = SlideFloor.downRoomBottomPx(top, top + 1300f, 1000f, 1000f, 2000f);
        assertEquals(top + 2000f, down, EPS);
        assertEquals(top + 1300f, KeyboardMove.roomBottomPx(down, 700, 0f, 700), EPS);
        // Once laid out for the down room, the room itself is the answer.
        assertEquals(top + 2000f, SlideFloor.downRoomBottomPx(top, top + 2000f, 1000f, 1000f, 2000f), EPS);
        // Another width (a rotation) or nothing remembered: the room as it stands.
        assertEquals(top + 1300f, SlideFloor.downRoomBottomPx(top, top + 1300f, 1800f, 1000f, 2000f), EPS);
        assertEquals(top + 1300f, SlideFloor.downRoomBottomPx(top, top + 1300f, 1000f, -1f, -1f), EPS);
    }

    @Test
    public void onlyTheWayToHomeIsLongerThanTheViewAndNeverShorter() {
        // A Dock higher than the view's bottom never shortens the way, nor does one not known yet.
        assertEquals(1200f, SlideFloor.reachPx(0.5f, 1200, 900f), EPS);
        assertEquals(1200f, SlideFloor.reachPx(0.5f, 1200, Float.NaN), EPS);
        // From Workspace 1 on the Dock stands on the view's bottom: a place is the view's height.
        assertEquals(1200f, SlideFloor.reachPx(1f, 1200, 1700f), EPS);
        assertEquals(1200f, SlideFloor.reachPx(2.5f, 1200, 1700f), EPS);
    }

    @Test
    public void theFloorGoesDownWithTheReach() {
        assertEquals(1450f, SlideFloor.bottomPx(true, Float.NaN, 1200, 50, 1450f), EPS);
        assertEquals("at rest the bars' part stays kept", 1150f,
            SlideFloor.bottomPx(true, Float.NaN, 1200, 50, 1200f), EPS);
        assertEquals("the keyboard's own move still says", 900f,
            SlideFloor.bottomPx(true, 900f, 1200, 0, 1450f), EPS);
        assertTrue("keyboard down, no floor", Float.isNaN(SlideFloor.bottomPx(false, Float.NaN, 1200, 0, 1450f)));
    }

    /** Pong 2027-01-01: the terminal's first line stood under Home's Dock till the slide had landed, then went at once. */
    @Test public void aPlaceFadesOnTheLastOfItsWayOut() {
        assertEquals("at rest", 1f, SlideFloor.shown(0f, 1000f), 0f);
        assertEquals("most of the way", 1f, SlideFloor.shown(800f, 1000f), 0.001f);
        assertEquals(0.5f, SlideFloor.shown(900f, 1000f), 0.001f);
        assertEquals("behind the Dock", 0f, SlideFloor.shown(1000f, 1000f), 0f);
        assertEquals("out through the top", 0.5f, SlideFloor.shown(-900f, 1000f), 0.001f);
        assertEquals("a place further on", 0f, SlideFloor.shown(2000f, 1000f), 0f);
        assertEquals("before a layout", 1f, SlideFloor.shown(0f, 0f), 0f);
    }
}
