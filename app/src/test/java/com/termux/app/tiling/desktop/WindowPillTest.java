package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The window pill (spec "The tiling wall", The window pill): a 44 x 5 dp pill centred on a
 * window's top border with a 44 dp tall touch area; a tap opens the window's card (#496). A screen
 * reader finds minimize, maximize, close and the card in a capsule's slots.
 */
public class WindowPillTest {

    private static final float D = 2f;
    private static final float EPS = 0.01f;
    private static final float WIDTH = 360f * D;

    @Test
    public void theRestingPillIs44By5dpCentredOnTheTopBorder() {
        WindowPill.Box pill = WindowPill.rest(WIDTH, D);
        assertEquals(44f * D, pill.width(), EPS);
        assertEquals(5f * D, pill.height(), EPS);
        assertEquals(WIDTH / 2f, pill.centerX(), EPS);
        assertTrue("the pill sits on the border", pill.top >= 0f && pill.top <= 4f * D);
    }

    @Test
    public void theRestingTouchAreaIs44dpTallAndTakesNothingElse() {
        float cx = WIDTH / 2f;
        WindowPill.Box touch = WindowPill.resting(WIDTH, D);
        assertTrue(touch.contains(cx, 1f));
        assertTrue(touch.contains(cx, 21f * D));
        assertFalse("below the half of the 44dp area inside the window", touch.contains(cx, 23f * D));
        assertFalse("the terminal keeps the rest of the top", touch.contains(10f * D, 4f * D));
    }

    @Test
    public void theControlsAreMinimizeMaximizeCloseAndTheCardInThatOrder() {
        WindowPill.Box capsule = WindowPill.expanded(WIDTH, D);
        assertEquals(40f * D, capsule.height(), EPS);
        assertEquals(WIDTH / 2f, capsule.centerX(), EPS);
        assertEquals(4, WindowPill.GLYPHS.length);
        assertEquals(TilingTabStrip.Button.MINIMISE, WindowPill.GLYPHS[0]);
        assertEquals(TilingTabStrip.Button.MAXIMISE, WindowPill.GLYPHS[1]);
        assertEquals(TilingTabStrip.Button.CLOSE, WindowPill.GLYPHS[2]);
        assertEquals(TilingTabStrip.Button.MORE, WindowPill.GLYPHS[3]);
    }

    @Test
    public void theNamePillIsCentredFromTheRestTopAndNeverNarrowerThanTheRestPill() {
        WindowPill.Box named = WindowPill.named(WIDTH, 100f * D, 13f * D, D);
        assertEquals(WIDTH / 2f, named.centerX(), EPS);
        assertEquals(WindowPill.REST_TOP_DP * D, named.top, EPS);
        assertEquals((100f + 2f * WindowPill.NAME_PAD_DP) * D, named.width(), EPS);
        assertEquals((13f + 2f * WindowPill.NAME_PAD_Y_DP) * D, named.height(), EPS);
        WindowPill.Box tiny = WindowPill.named(WIDTH, 2f * D, 13f * D, D);
        assertEquals(WindowPill.REST_WIDTH_DP * D, tiny.width(), EPS);
    }

    @Test
    public void aNamesRoomStopsAtTheMostWidthAndShrinksWithANarrowFrame() {
        float most = (WindowPill.NAME_MAX_WIDTH_DP - 2f * WindowPill.NAME_PAD_DP) * D;
        assertEquals(most, WindowPill.nameRoomPx(WIDTH, D), EPS);
        float narrow = 120f * D;
        float room = WindowPill.nameRoomPx(narrow, D);
        assertEquals(narrow - 2f * (WindowPill.NAME_SIDE_DP + WindowPill.NAME_PAD_DP) * D, room, EPS);
        assertTrue("a name pill fits inside the frame", room + 2f * WindowPill.NAME_PAD_DP * D <= narrow);
        assertTrue("too narrow for any name", WindowPill.nameRoomPx(30f * D, D) <= 0f);
    }

    @Test
    public void theTouchAreaCoversAWideNamePill() {
        WindowPill.Box touch = WindowPill.resting(WIDTH, D, 150f * D);
        assertEquals(150f * D, touch.width(), EPS);
        assertEquals(WindowPill.TOUCH_WIDTH_DP * D, WindowPill.resting(WIDTH, D, 40f * D).width(), EPS);
    }

    @Test
    public void aNarrowWindowKeepsTheCapsuleInside() {
        float narrow = 120f * D;
        WindowPill.Box capsule = WindowPill.expanded(narrow, D);
        assertTrue(capsule.left >= 0f);
        assertTrue(capsule.right <= narrow);
    }
}
