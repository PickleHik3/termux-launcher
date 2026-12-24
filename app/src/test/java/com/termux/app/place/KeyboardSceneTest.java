package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where a crossing's frame draws the keyboard, and that its two ends are the pages' rests. */
public class KeyboardSceneTest {

    private static final boolean[] BOOLS = {false, true};
    private static final int WIDTH = 1080;
    private static final int KEYS = 654;
    private static final int STEPS = 32;

    /** A docked keyboard with {@code footPx} of kept band under its keys. */
    private static KeyboardScene.Geometry docked(int footPx) {
        KeyboardScene.Geometry g = new KeyboardScene.Geometry();
        g.displayWidthPx = WIDTH;
        g.displayHeightPx = 2400;
        g.containerWidthPx = WIDTH;
        g.containerHeightPx = KEYS + footPx;
        g.keyboardPresent = true;
        g.keyboardDocked = true;
        g.keyboardWidthPx = WIDTH;
        g.keyboardHeightPx = KEYS + footPx;
        g.keyboardFootPx = footPx;
        g.bodyWidthPx = WIDTH;
        g.bodyHeightPx = 2300;
        g.bodyLaidOutRoomPx = 100;
        return g;
    }

    private static KeyboardScene.Ends ends(boolean fromUp, boolean toUp, float progress) {
        KeyboardScene.Ends e = new KeyboardScene.Ends();
        e.fromHome = true;
        e.fromUp = fromUp;
        e.toUp = toUp;
        e.fromRoomPx = 100;
        e.toRoomPx = 400;
        e.progress = progress;
        return e;
    }

    private static KeyboardScene.Frame frame(KeyboardScene.Ends e, KeyboardScene.Geometry g,
                                             float travelPx) {
        KeyboardScene.Motion m = new KeyboardScene.Motion();
        m.travelPx = travelPx;
        KeyboardScene.Frame out = new KeyboardScene.Frame();
        KeyboardScene.at(e, m, g, out);
        return out;
    }

    /** The share of the keyboard a crossing hides at {@code e}'s progress. */
    private static float travel(KeyboardScene.Ends e) {
        float share = SeamFade.share(e.progress);
        float reveal = (e.fromUp ? 1f - share : 0f) + (e.toUp ? share : 0f);
        return KeyboardScene.keyboardTranslationPx(reveal, KEYS);
    }

    /** The keyboard's top over the screen's bottom, as drawn; its left edge; what is cut of it. */
    private static float top(KeyboardScene.Frame f) {
        return f.containerTyPx + f.keyboardHoldPx;
    }

    @Test public void aDownKeyboardIsCutWholeItsFootWithIt() {
        for (int foot : new int[] {0, 63}) {
            KeyboardScene.Frame f = frame(ends(false, false, 0f), docked(foot), KEYS);
            assertTrue(f.clipped[KeyboardScene.V_KEYBOARD]);
            assertEquals("foot=" + foot, 0, f.clipBottom[KeyboardScene.V_KEYBOARD]);
        }
    }

    /** Half the keys gone take half the foot, so no band of keys stands under the gesture pill. */
    @Test public void theFootGoesUnderThePillWithTheKeys() {
        KeyboardScene.Frame f = frame(ends(false, false, 0f), docked(64), KEYS / 2f);
        assertEquals(KEYS + 64 - KEYS / 2 - 32, f.clipBottom[KeyboardScene.V_KEYBOARD]);
    }

    @Test public void aCrossingsEndsAreItsPagesRests() {
        for (int foot : new int[] {0, 63}) for (boolean fromUp : BOOLS) for (boolean toUp : BOOLS)
            for (float p : new float[] {0f, 1f}) {
                boolean up = p == 0f ? fromUp : toUp;
                KeyboardScene.Geometry g = docked(foot);
                KeyboardScene.Ends e = ends(fromUp, toUp, p);
                KeyboardScene.Frame at = frame(e, g, travel(e));
                KeyboardScene.Frame rest = frame(ends(up, up, p), g,
                    KeyboardScene.keyboardTranslationPx(up ? 1f : 0f, KEYS));
                String what = "foot=" + foot + " " + fromUp + "->" + toUp + " p=" + p;
                assertEquals(what, rest.containerTyPx, at.containerTyPx, 0f);
                assertEquals(what, 0f, at.keyboardTxPx, 0f);
                assertEquals(what, 0f, at.keyboardHoldPx, 0f);
                for (int v = 0; v < KeyboardScene.V_COUNT; v++) {
                    assertEquals(what + " view " + v, rest.clipped[v], at.clipped[v]);
                    if (at.clipped[v])
                        assertEquals(what + " view " + v, rest.clipBottom[v], at.clipBottom[v]);
                }
            }
    }

    /** One page's keyboard slides with that page, whole and at its rest height the whole way. */
    @Test public void aKeyboardOneEndHasUpNeverRisesOrSinksWhileItShows() {
        for (boolean fromUp : BOOLS) {
            float last = fromUp ? 0f : WIDTH;
            for (int i = 1; i < STEPS; i++) {
                KeyboardScene.Ends e = ends(fromUp, !fromUp, i / (float) STEPS);
                KeyboardScene.Frame f = frame(e, docked(63), travel(e));
                assertEquals("p=" + e.progress, 0f, top(f), 0f);
                assertFalse(f.clipped[KeyboardScene.V_KEYBOARD]);
                assertTrue("one way, no jump at p=" + e.progress,
                    f.keyboardTxPx < last && last - f.keyboardTxPx <= WIDTH / (float) STEPS + 1f);
                last = f.keyboardTxPx;
            }
        }
    }

    /** The system keyboard lifts the container and cuts nothing from it. */
    @Test public void aLiftRaisesTheContainerUncut() {
        KeyboardScene.Motion m = new KeyboardScene.Motion();
        m.imeLiftPx = 300f;
        KeyboardScene.Frame f = new KeyboardScene.Frame();
        KeyboardScene.at(ends(true, true, 0f), m, docked(0), f);
        assertEquals(-300f, f.containerTyPx, 0f);
        assertFalse(f.clipped[KeyboardScene.V_CONTAINER]);
        assertFalse(f.clipped[KeyboardScene.V_KEYBOARD]);
    }

    @Test public void theBodyIsCutFromItsLayoutUpToTheBlendedRoom() {
        assertEquals(60, KeyboardScene.bodyCutPx(100, 40, 0f, 40));
        assertEquals(30, KeyboardScene.bodyCutPx(100, 40, 0.5f, 40));
        assertEquals(0, KeyboardScene.bodyCutPx(100, 40, 2f, 40));
        assertEquals("never below the layout", 0, KeyboardScene.bodyCutPx(30, 20, 0.5f, 40));
    }

    @Test public void homesShareRunsOneWayAndStaysPutBetweenTwoHomes() {
        KeyboardScene.Ends e = ends(false, false, 0f);
        float last = 1f;
        for (int i = 0; i <= STEPS; i++) {
            e.progress = i / (float) STEPS;
            float share = KeyboardScene.homeShare(e);
            assertTrue(share <= last);
            last = share;
        }
        assertEquals(0f, last, 0f);
        e.toHome = true;
        e.progress = 0.5f;
        assertEquals(1f, KeyboardScene.homeShare(e), 0f);
    }

    /**
     * A Home page landed on from another draws its own keyboard until its show or hide is laid out,
     * and both draw it in one place, so a keyboard that rode with its page never stands at its old
     * rest for a frame.
     */
    @Test public void aHomePagesKeyboardAtTheLandingIsTheLaidOutRestAfterIt() {
        int rest = PlaceKeyboard.PAGE_REST;
        // Down, still laid out up; then up, still laid out down.
        assertEquals(KeyboardScene.restKeyboardDownPx(rest, KEYS, KEYS),
            KeyboardScene.restKeyboardDownPx(PlaceKeyboard.PAGE_DOWN, 0, KEYS), 0f);
        assertFalse(KeyboardScene.pageKeyboardLaidOut(PlaceKeyboard.PAGE_DOWN, 0, KEYS));
        assertTrue(KeyboardScene.pageKeyboardLaidOut(PlaceKeyboard.PAGE_DOWN, KEYS, KEYS));
        assertEquals(KeyboardScene.restKeyboardDownPx(rest, 0, KEYS),
            KeyboardScene.restKeyboardDownPx(PlaceKeyboard.PAGE_UP, KEYS, KEYS), 0f);
        assertFalse(KeyboardScene.pageKeyboardLaidOut(PlaceKeyboard.PAGE_UP, KEYS, KEYS));
        assertTrue(KeyboardScene.pageKeyboardLaidOut(PlaceKeyboard.PAGE_UP, 0, KEYS));
        assertTrue("no keyboard to hold",
            KeyboardScene.pageKeyboardLaidOut(PlaceKeyboard.PAGE_DOWN, 0, 0));
    }
}
