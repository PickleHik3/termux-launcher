package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * When a keyboard floats over the place it is opened on, and what that leaves the content — the two
 * questions the accessory stack asks before it decides where the content root ends.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class KeyboardOverlayPolicyTest {

    private TermuxAppSharedPreferences launcher;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = app.getSharedPreferences("keyboard-overlay-policy-test",
            Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        launcher = new TermuxAppSharedPreferences(app, prefs, null);
    }

    private PlaceLayoutStore store() {
        return new PlaceLayoutStore(launcher);
    }

    private boolean overlays(PlaceLayoutStore store, PageKind place,
                             PlaceOrientation orientation) {
        return KeyboardOverlayPolicy.overlays(place, store.resolve(orientation));
    }

    private static PlaceLayout layout(KeyboardMode mode) {
        return layout(mode, KeyboardForm.DOCKED);
    }

    private static PlaceLayout layout(KeyboardMode mode, KeyboardForm form) {
        return new PlaceLayout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM, mode, form, 4, 5);
    }

    // ------------------------------------------------------------------ when it applies

    /** The widget grid is laid against fixed cells; a keyboard that took room would re-cut it. */
    @Test
    public void aDockedKeyboardFloatsOverHomeAndNowhereElseWhateverIsStored() {
        PlaceLayoutStore store = store();
        for (KeyboardMode mode : KeyboardMode.values()) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                store.setKeyboardMode(orientation, mode);
                for (PageKind place : PageKind.values()) {
                    assertEquals(place + " " + mode + " " + orientation, place == PageKind.HOME,
                        overlays(store, place, orientation));
                }
            }
        }
    }

    @Test
    public void goingBetweenHomeAndATerminalChangesTheContentsRoom() {
        PlaceLayout docked = layout(KeyboardMode.OVERLAY);
        assertTrue(KeyboardOverlayPolicy.changesBetween(PageKind.HOME, PageKind.TERMINAL, docked));
        assertTrue(KeyboardOverlayPolicy.changesBetween(PageKind.TERMINAL, PageKind.HOME, docked));
        assertFalse(KeyboardOverlayPolicy.changesBetween(PageKind.TERMINAL, PageKind.DISPLAY, docked));
    }

    /**
     * A floating keyboard is a frame the user parked somewhere: it is over the content by
     * definition, on the terminal as much as anywhere else.
     */
    @Test
    public void aFloatingTypeFloatsOnEveryPlaceWhateverTheModeSays() {
        for (PageKind place : PageKind.values()) {
            assertTrue(place + " resize", KeyboardOverlayPolicy.overlays(place,
                layout(KeyboardMode.RESIZE, KeyboardForm.FLOATING)));
            assertTrue(place + " overlay", KeyboardOverlayPolicy.overlays(place,
                layout(KeyboardMode.OVERLAY, KeyboardForm.FLOATING)));
        }
        PlaceLayoutStore store = store();
        for (PageKind place : PageKind.values()) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                store.setPlaceKeyboardForm(orientation, KeyboardForm.FLOATING);
                assertTrue(place + " " + orientation, overlays(store, place, orientation));
            }
        }
    }

    /** Split is docked: it parts the rows, it does not lift off the bottom edge. */
    @Test
    public void aSplitTypeFloatsExactlyWhereADockedOneDoes() {
        for (PageKind place : PageKind.values()) {
            for (KeyboardMode mode : KeyboardMode.values()) {
                assertEquals(place + " " + mode,
                    KeyboardOverlayPolicy.overlays(place, layout(mode, KeyboardForm.DOCKED)),
                    KeyboardOverlayPolicy.overlays(place, layout(mode, KeyboardForm.SPLIT)));
            }
        }
    }

    // ------------------------------------------------------------------ what it leaves the content

    @Test
    public void aClosedKeyboardOverlapsNothingInEitherMode() {
        assertEquals(0, KeyboardOverlayPolicy.contentOverlapPx(true, false, 700));
        assertEquals(0, KeyboardOverlayPolicy.contentOverlapPx(false, false, 700));
    }

    @Test
    public void anOpenKeyboardOverlapsItsOwnHeightOnlyWhenItFloats() {
        assertEquals(700, KeyboardOverlayPolicy.contentOverlapPx(true, true, 700));
        assertEquals(0, KeyboardOverlayPolicy.contentOverlapPx(false, true, 700));
        assertEquals(0, KeyboardOverlayPolicy.contentOverlapPx(true, true, -5));
    }

    /** The point of the whole phase: the display does not move as the keyboard comes and goes. */
    @Test
    public void aFloatingKeyboardOfAnyHeightLeavesTheContentWhereItWas() {
        int available = 2000;
        int dockPx = 180;
        int marginPx = 24;
        int closed = contentHeight(true, false, 0, available, dockPx, marginPx);
        for (int keyboardPx : new int[] {1, 250, 700, 1200}) {
            assertEquals("keyboard " + keyboardPx, closed,
                contentHeight(true, true, keyboardPx, available, dockPx, marginPx));
        }
    }

    @Test
    public void aResizingKeyboardTakesItsHeightFromTheContent() {
        int available = 2000;
        int dockPx = 180;
        int marginPx = 24;
        int closed = contentHeight(false, false, 0, available, dockPx, marginPx);
        assertEquals(closed - 700, contentHeight(false, true, 700, available, dockPx, marginPx));
        assertEquals(closed - 250, contentHeight(false, true, 250, available, dockPx, marginPx));
    }

    /** The dock rows keep taking their own room from the content, floating keyboard or not. */
    @Test
    public void theDockRowsStillTakeTheirRoomWhileTheKeyboardFloats()  {
        int available = 2000;
        int marginPx = 0;
        int withRows = contentHeight(true, true, 700, available, 180, marginPx);
        int withoutRows = contentHeight(true, true, 700, available, 0, marginPx);
        assertEquals(180, withoutRows - withRows);
    }

    @Test
    public void theContentNeverGoesNegative() {
        assertEquals(0, KeyboardOverlayPolicy.contentHeightPx(100, 400));
        assertEquals(0, KeyboardOverlayPolicy.contentReservationPx(100, 0, 400));
    }

    @Test
    public void twoPlacesRestReservationsDifferByExactlyWhatDiffersBetweenThem() {
        // The terminal with its keyboard up: the Floating dock's gap is the stack's margin, the
        // same as with the keyboard down, so the keyboard coming and going never moves the dock's
        // landing (ChromePolicy.bottomEdgeGapPx).
        int terminalUp = KeyboardOverlayPolicy.restReservationPx(120, 0, true, false, 300, 16);
        assertEquals(436, terminalUp);
        // Home: the keyboard is down and the dock keeps that one gap under it.
        int home = KeyboardOverlayPolicy.restReservationPx(120, 0, false, true, 300, 16);
        assertEquals(136, home);
        // Leaving the terminal for Home gives exactly the keyboard's room back.
        assertEquals(300, terminalUp - home);
        // The display with the keyboard floating over it: the keyboard's room is handed back.
        int displayOverlay = KeyboardOverlayPolicy.restReservationPx(120, 0, true, true, 300, 16);
        assertEquals(136, displayOverlay);
        // The terminal with the keyboard down pads the dock down to a whole row.
        int terminalDown = KeyboardOverlayPolicy.restReservationPx(120, 9, false, false, 300, 16);
        assertEquals(145, terminalDown);
        assertEquals(9, terminalDown - home);
    }

    private static int contentHeight(boolean overlays, boolean keyboardShown, int keyboardPx,
                                     int availablePx, int dockPx, int marginPx) {
        int overlapPx = KeyboardOverlayPolicy.contentOverlapPx(overlays, keyboardShown, keyboardPx);
        int stackPx = dockPx + (keyboardShown ? keyboardPx : 0);
        return KeyboardOverlayPolicy.contentHeightPx(availablePx,
            KeyboardOverlayPolicy.contentReservationPx(stackPx, marginPx, overlapPx));
    }

    /**
     * Moved from the Home chrome policy's test: the dock and the keyboard take no room from the
     * grid on Home (its dock overlays the page), up or down.
     */
    @Test
    public void onAHomePageTheChromeTakesNoRoomWithTheKeyboardUpOrDown() {
        int dock = 120;
        int keyboard = 600;
        int margin = 8;
        assertEquals(0, KeyboardOverlayPolicy.restReservationPx(true, dock, 0, false, true,
            keyboard, margin));
        assertEquals(0, KeyboardOverlayPolicy.restReservationPx(true, dock, 0, true, true,
            keyboard, margin));
        // A window's dock takes its room; its keyboard takes room too unless it floats.
        assertEquals(dock + margin, KeyboardOverlayPolicy.restReservationPx(false, dock, 0, false,
            false, keyboard, margin));
        assertEquals(dock + keyboard + margin, KeyboardOverlayPolicy.restReservationPx(false,
            dock, 0, true, false, keyboard, margin));
        assertEquals("the old signature is a window's", dock + margin,
            KeyboardOverlayPolicy.restReservationPx(dock, 0, true, true, keyboard, margin));
    }

    /** The geometry pass's overlap: the whole stack on Home, the keyboard's share elsewhere. */
    @Test
    public void theContentReachesUnderTheWholeStackOnAHomePage() {
        int stack = 720;
        int margin = 8;
        int overlap = KeyboardOverlayPolicy.overlapPx(true, stack, margin, 600);
        assertEquals(stack + margin, overlap);
        assertEquals("nothing is reserved", 0,
            KeyboardOverlayPolicy.contentReservationPx(stack, margin, overlap));
        assertEquals("with the keyboard down too", 0, KeyboardOverlayPolicy.contentReservationPx(
            120, margin, KeyboardOverlayPolicy.overlapPx(true, 120, margin, 0)));
        assertEquals(600, KeyboardOverlayPolicy.overlapPx(false, stack, margin, 600));
        assertEquals(0, KeyboardOverlayPolicy.overlapPx(false, stack, margin, 0));
    }

    /** On Home the dock stays down, so floats meet the keyboard's own top (#309). */
    @Test
    public void homeFloatsMeetTheKeyboardsTrueTop() {
        assertEquals("the in-app column's top", 1000 - 700,
            KeyboardOverlayPolicy.homeKeyboardTopPx(true, 0, 1000, 700, 123));
        assertEquals("a system keyboard is its own top", 800,
            KeyboardOverlayPolicy.homeKeyboardTopPx(false, 300, 1000, 0, 800));
        assertEquals("nothing up", -1,
            KeyboardOverlayPolicy.homeKeyboardTopPx(false, 0, 1000, 700, 800));
        assertEquals("a column taller than the screen stops at the top", 0,
            KeyboardOverlayPolicy.homeKeyboardTopPx(true, 0, 500, 700, 0));
    }
}
