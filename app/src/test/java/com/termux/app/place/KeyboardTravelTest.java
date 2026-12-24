package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;

import org.junit.Test;

/** The docked keyboard sliding on a page that stands still: what is held, and what lets go. */
public class KeyboardTravelTest {

    private static final int KEYBOARD_PX = 900;
    private static final int ROOM_PX = 40;

    private static final class Views implements KeyboardTravel.Views {
        float downPx = Float.NaN;
        int coverPx = -1;
        int covers;
        int ends;
        PageKind broughtUp;

        @Override public void translate(float px) { downPx = px; }
        @Override public void cover(int px) { coverPx = px; covers++; }
        @Override public void bringUp(@NonNull PageKind place) { broughtUp = place; }
        @Override public void endSides() { ends++; }
    }

    private final Views views = new Views();
    private final KeyboardTravel travel = new KeyboardTravel(views);

    /** Pulled up: the window keeps the room it had, cut to the keyboard's top as that rises. */
    @Test
    public void theWindowIsCutToTheRisingKeyboardAndKeepsItsRoom() {
        travel.bringUp(PageKind.HOME, ROOM_PX);
        assertSame(PageKind.HOME, views.broughtUp);
        assertTrue(travel.holds());
        travel.setOverlapPx(KeyboardTravel.overlapPx(KEYBOARD_PX, 0, ROOM_PX));
        for (int up = 0; up <= KEYBOARD_PX; up += 90) {
            travel.frame(KEYBOARD_PX - up);
            assertEquals(KEYBOARD_PX - up, views.downPx, 0f);
            assertEquals("the keyboard's top at " + up, Math.max(0, up - ROOM_PX), views.coverPx);
            assertEquals(ROOM_PX, travel.reservationPx());
        }
    }

    @Test
    public void lettingGoPutsEverythingBackInOneStep() {
        travel.bringUp(PageKind.HOME, ROOM_PX);
        travel.setOverlapPx(KEYBOARD_PX - ROOM_PX);
        travel.frame(200f);
        KeyboardTravel.Released released = travel.release();
        assertTrue(released.held);
        assertTrue(released.broughtUp);
        assertFalse(released.roomGiven);
        assertFalse(travel.holds());
        assertNull(travel.broughtUpFor());
        assertEquals(0f, views.downPx, 0f);
        assertEquals(0, views.coverPx);
        assertEquals(1, views.ends);

        KeyboardTravel.Released again = travel.release();
        assertFalse("nothing of the last travel is handed back twice", again.held || again.broughtUp);
    }

    /** A keyboard going down gives its room at once: the window reaches down behind it. */
    @Test
    public void theRoomGivenAheadIsWhatTheContentRestsIn() {
        assertTrue("the grid is to be paused", travel.giveRoom(KEYBOARD_PX, KEYBOARD_PX + ROOM_PX));
        assertEquals(ROOM_PX, travel.reservationPx());
        assertTrue(travel.release().roomGiven);
    }

    @Test
    public void withNothingHeldAFrameOnlyMovesTheKeyboard() {
        travel.frame(300f);
        assertEquals(300f, views.downPx, 0f);
        assertFalse(travel.release().held);
        assertEquals("no window was cut", 0, views.covers);
    }
}
