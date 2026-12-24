package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.List;

/** The room the keyboard takes from a page: at rest, while a slide holds it, and over Home. */
@RunWith(Parameterized.class)
public class KeyboardRoomTest {

    private static final boolean[] BOOLS = {false, true};
    private static final PageKind HOME = PageKind.HOME;
    private static final PageKind WINDOW = PageKind.TERMINAL;
    private static final int LIFT = 40;

    @Parameterized.Parameters(name = "{0}")
    public static List<Object[]> fixtures() {
        return LayoutFixtures.parameters();
    }

    private final LayoutFixtures.Fixture f;

    public KeyboardRoomTest(LayoutFixtures.Fixture fixture) {
        f = fixture;
    }

    private String at(PageKind page, boolean up, boolean floating) {
        return f + " " + page + " up=" + up + " floating=" + floating;
    }

    /** What a crossing pre-sizes a page to is what its landing lays out. */
    @Test public void aPagesRestIsTheRoomItsLandingLaysOut() {
        for (PageKind page : new PageKind[] {HOME, WINDOW, PageKind.DISPLAY})
            for (boolean up : BOOLS) for (boolean floating : BOOLS)
                assertEquals(at(page, up, floating),
                    f.settle(page, up, floating).contentReservationPx,
                    f.restReservationPx(page, up, floating));
    }

    @Test public void aWindowGivesUpTheKeyboardAndTheGapUnderItUnlessTheKeyboardOverlays() {
        for (PageKind page : new PageKind[] {WINDOW, PageKind.DISPLAY}) for (boolean floating : BOOLS) {
            boolean overlays = page == PageKind.DISPLAY && f == LayoutFixtures.OVERLAY;
            int gap = KeyboardRoom.edgeGapPx(floating, LayoutFixtures.DENSITY);
            assertEquals(gap, f.settle(page, false, floating).contentReservationPx);
            assertEquals(at(page, true, floating), gap + (overlays ? 0 : f.keyboardLaidOutPx()),
                f.settle(page, true, floating).contentReservationPx);
        }
    }

    @Test public void homeGivesUpNothingAndItsSideRailKeepsItsLength() {
        for (boolean floating : BOOLS) {
            for (boolean up : BOOLS)
                assertEquals(0, f.settle(HOME, up, floating).contentReservationPx);
            assertEquals(f.settle(HOME, false, floating).sideOverlapPx,
                f.settle(HOME, true, floating).sideOverlapPx);
        }
    }

    /** A keyboard laid out during a slide floats over the content, which resizes at the landing. */
    @Test public void whileASlideHoldsTheContentItKeepsTheRoomItWasCommittedWith() {
        for (PageKind page : new PageKind[] {HOME, WINDOW}) for (boolean floating : BOOLS) {
            int held = f.settle(page, false, floating).contentReservationPx;
            KeyboardRoom.Input in = f.pass(page, true, floating);
            in.travelHoldsContent = true;
            in.heldReservationPx = held;
            in.systemImeTakePx = 25;
            KeyboardRoom.Result r = KeyboardRoom.layout(in);
            assertEquals(at(page, true, floating), held, r.contentReservationPx);
            assertEquals("a slide holds no system keyboard reach", 0, r.homeImeReachPx);
        }
    }

    @Test public void theSystemKeyboardLiftsAWindowsKeyboardAndAnAlwaysOnHomesButNotHomes() {
        int window = f.settle(WINDOW, true, true).bottomMarginPx;
        assertEquals(window + LIFT, lifted(WINDOW, false).bottomMarginPx);
        int home = f.settle(HOME, true, true).bottomMarginPx;
        assertEquals(home, lifted(HOME, false).bottomMarginPx);
        assertEquals(home + LIFT, lifted(HOME, true).bottomMarginPx);
        assertEquals("Home's floats still read the push", LIFT,
            lifted(HOME, false).homeFloatImePushPx);
    }

    private KeyboardRoom.Result lifted(PageKind page, boolean homeAlwaysOn) {
        KeyboardRoom.Input in = f.pass(page, true, true);
        in.imeLiftPx = LIFT;
        in.homeKeyboardAlwaysOn = homeAlwaysOn;
        return KeyboardRoom.layout(in);
    }

    @Test public void homesGridReachesUnderTheSystemKeyboardToo() {
        KeyboardRoom.Input in = f.pass(HOME, true, false);
        in.systemImeTakePx = 25;
        KeyboardRoom.Result r = KeyboardRoom.layout(in);
        assertEquals(25, r.homeImeReachPx);
        assertEquals(r.heightPx + r.bottomMarginPx + 25, r.contentOverlapPx);
        assertEquals(0, r.contentReservationPx);
    }

    @Test public void theTerminalRestsRoomIsTheRoomItsLandingLaysOut() {
        for (boolean up : BOOLS) for (boolean floating : BOOLS) {
            assertEquals(at(WINDOW, up, floating),
                f.settle(WINDOW, up, floating).contentReservationPx,
                PageRoom.bottomInsetPx(f.rest(WINDOW, up, floating)));
        }
    }

    /** A page's bottom is its room, and where it stands on the kept band, the band with it. */
    @Test public void aPagesBottomIsItsRoomOverTheKeptBand() {
        for (PageKind page : new PageKind[] {HOME, WINDOW})
            for (boolean up : BOOLS) for (boolean floating : BOOLS) for (int kept : new int[] {0, 48}) {
                KeyboardRoom.Result r = f.settle(page, up, floating);
                int room = PageRoom.bottomInsetPx(f.rest(page, up, floating));
                assertEquals(at(page, up, floating), r.contentReservationPx, room);
                // The container's top over the window's bottom, less what the page reaches past it.
                BottomInsets insets = BottomInsets.forKept(kept, r.bottomMarginPx, !floating);
                assertEquals(at(page, up, floating) + " kept=" + kept,
                    r.heightPx + insets.containerExtraPx + insets.containerMarginPx
                        - r.contentOverlapPx, PageRoom.wallInsetPx(room, kept));
            }
    }

    @Test public void aReturnResizesOnlyWhereTheRestChangedWhileAway() {
        int down = PageRoom.bottomInsetPx(f.rest(WINDOW, false, false));
        int up = PageRoom.bottomInsetPx(f.rest(WINDOW, true, false));
        assertEquals(f.keyboardLaidOutPx() > 0, PageRoom.resizesOnReturn(down, up));
        assertTrue(!PageRoom.resizesOnReturn(up, up));
    }
}
