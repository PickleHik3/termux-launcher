package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;

import com.termux.app.terminal.inappkeyboard.KeyboardTravelGate.Ask;
import com.termux.app.terminal.inappkeyboard.KeyboardTravelGate.Why;

import org.junit.Test;

/** When the keyboard's travel takes the launcher keyboard, for its one move and for the wall's swipe. */
public class KeyboardTravelGateTest {

    /** A docked keyboard at rest, down, on the Terminal: the travel takes it. */
    private static Ask free(boolean forMove, boolean opening) {
        Ask ask = new Ask();
        ask.forMove = forMove;
        ask.opening = opening;
        ask.hasKeyboard = true;
        ask.docked = true;
        ask.keyboardUp = !opening;
        return ask;
    }

    @Test
    public void aDockedKeyboardAtRestTravelsBothWays() {
        for (boolean forMove : new boolean[] {true, false}) {
            assertEquals(Why.NONE, KeyboardTravelGate.why(free(forMove, true)));
            assertEquals(Why.NONE, KeyboardTravelGate.why(free(forMove, false)));
        }
    }

    /** The pong log (2026-12-03): every ask on Home snapped. A move on Home travels like anywhere else. */
    @Test
    public void aMoveTravelsOnHomeWhateverTheHomeSwipeRules() {
        for (boolean opening : new boolean[] {true, false}) {
            Ask ask = free(true, opening);
            ask.home = true;
            ask.homePaletteGesture = false;
            ask.paletteOpen = true;
            ask.homeAlwaysOn = true;
            assertEquals(Why.NONE, KeyboardTravelGate.why(ask));
        }
    }

    @Test
    public void aHomeSwipeKeepsItsReleaseRules() {
        Ask up = free(false, true);
        up.home = true;
        assertEquals("up is the palette gesture: off, the release decides",
            Why.HOME_GESTURE, KeyboardTravelGate.why(up));
        up.homePaletteGesture = true;
        assertEquals(Why.NONE, KeyboardTravelGate.why(up));

        Ask down = free(false, false);
        down.home = true;
        assertEquals(Why.NONE, KeyboardTravelGate.why(down));
        down.paletteOpen = true;
        assertEquals("down collapses the palette on release", Why.HOME_GESTURE, KeyboardTravelGate.why(down));
        down.paletteOpen = false;
        down.homeAlwaysOn = true;
        assertEquals("always on keeps it up", Why.HOME_GESTURE, KeyboardTravelGate.why(down));
    }

    @Test
    public void underTheDrawerItsOwnRevealMovesTheKeyboardNotTheTravel() {
        Ask ask = free(true, true);
        ask.home = true;
        ask.drawerEngaged = true;
        assertEquals(Why.DRAWER, KeyboardTravelGate.why(ask));
    }

    @Test
    public void reducedMotionAndAFloatingKeyboardStayInstant() {
        Ask reduced = free(true, true);
        reduced.reducedMotion = true;
        assertEquals(Why.REDUCED_MOTION, KeyboardTravelGate.why(reduced));
        Ask floating = free(true, true);
        floating.docked = false;
        assertEquals(Why.NOT_DOCKED, KeyboardTravelGate.why(floating));
    }

    @Test
    public void eachRefusalIsNamed() {
        Ask taken = free(true, true);
        taken.travelTaken = true;
        assertEquals(Why.TAKEN, KeyboardTravelGate.why(taken));
        Ask none = free(true, true);
        none.hasKeyboard = false;
        assertEquals(Why.NO_KEYBOARD, KeyboardTravelGate.why(none));
        Ask crossing = free(true, true);
        crossing.crossing = true;
        assertEquals(Why.CROSSING, KeyboardTravelGate.why(crossing));
        Ask editor = free(true, true);
        editor.editorActive = true;
        assertEquals(Why.EDITOR, KeyboardTravelGate.why(editor));
        Ask room = free(true, true);
        room.roomUnsettled = true;
        assertEquals(Why.NO_ROOM, KeyboardTravelGate.why(room));
        Ask off = free(true, true);
        off.turnedOff = true;
        assertEquals(Why.TURNED_OFF, KeyboardTravelGate.why(off));
        Ask display = free(true, true);
        display.displayRoutes = true;
        assertEquals(Why.DISPLAY, KeyboardTravelGate.why(display));
        Ask already = free(true, true);
        already.keyboardUp = true;
        assertEquals(Why.ALREADY, KeyboardTravelGate.why(already));
        assertEquals("home_gesture", KeyboardTravelGate.word(Why.HOME_GESTURE));
    }
}
