package com.termux.app.place;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The navigation inset's one owner: what the root pads, what a page reaches past it, and the band
 * the keyboard's container keeps under the keys.
 */
public class BottomInsetsTest {

    /** Pong: a 63 px gesture inset (2412 - 2349). */
    private static final int NAV = 63;

    /**
     * Pong's reply panel: the keyboard (972 px fit) comes up over Home and goes again. The content
     * column hangs above the keyboard's container, which stands on the kept band until its pass, so the
     * inset dispatch must move the column by exactly the root's padding change, both ways, or the
     * grid is laid out a band short (up) or a band tall (down) for one layout.
     */
    @Test
    public void homeReachAnswersTheRootPaddingAndTheBandTogether() {
        int ime = 972;
        int restTake = KeyboardOverlayPolicy.systemImeTakePx(NAV, NAV, 0);
        int imeTake = KeyboardOverlayPolicy.systemImeTakePx(ime, NAV, 0);
        int restReach = BottomInsets.homeContentReachPx(restTake,
            BottomInsets.keptPx(false, NAV, NAV));
        int imeReach = BottomInsets.homeContentReachPx(imeTake,
            BottomInsets.keptPx(true, ime, NAV));
        int paddingUp = BottomInsets.rootPaddingPx(true, ime, NAV)
            - BottomInsets.rootPaddingPx(false, NAV, NAV);
        assertEquals(ime, paddingUp);
        // Keyboard up: the column reaches down by all the root's padding grew by.
        assertEquals(paddingUp, imeReach - restReach);
        // Keyboard down: and back by the same, not by the take alone (a band short of it).
        assertEquals(-paddingUp, restReach - imeReach);
        assertEquals(ime - NAV, imeTake - restTake);
    }

    @Test
    public void homeReachIgnoresNegativeInputs() {
        assertEquals(0, BottomInsets.homeContentReachPx(-5, -5));
        assertEquals(-NAV, BottomInsets.homeContentReachPx(0, NAV));
    }

    /** The keyboard's foot changing hands moves nothing but the foot. */
    @Test
    public void theKeptBandIsLaidOutTheSameWhoeverWearsIt() {
        for (int kept : new int[] {0, NAV}) for (int margin : new int[] {0, 21}) {
            BottomInsets bare = BottomInsets.forKept(kept, margin, false);
            BottomInsets foot = BottomInsets.forKept(kept, margin, true);
            assertEquals(margin, bare.containerMarginPx);
            assertEquals(margin, foot.containerMarginPx);
            assertEquals(kept, bare.containerExtraPx);
            assertEquals(kept, foot.containerExtraPx);
            assertEquals("under the keyboard", kept, bare.keyboardMarginPx);
            assertEquals("or in it", 0, foot.keyboardMarginPx);
            assertEquals(0, bare.keyboardFootPx);
            assertEquals(kept, foot.keyboardFootPx);
        }
    }

    /** The band under the keys follows the share of the keys that is gone. */
    @Test
    public void theCutTakesTheFootWithTheKeys() {
        int keys = 654;
        assertEquals(0, BottomInsets.keyboardHiddenPx(0f, NAV, keys));
        assertEquals(0, BottomInsets.keyboardHiddenPx(-80f, NAV, keys));
        assertEquals(327 + Math.round(NAV / 2f), BottomInsets.keyboardHiddenPx(327f, NAV, keys));
        assertEquals(keys + NAV, BottomInsets.keyboardHiddenPx(keys, NAV, keys));
        assertEquals("no foot", 300, BottomInsets.keyboardHiddenPx(300f, 0, keys));
    }
}
