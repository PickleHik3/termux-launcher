package com.termux.app.place;

import com.termux.app.dock.DockGeometry;
import com.termux.app.dock.DockGeometry.Half;
import com.termux.app.dock.DockGeometry.Snapshot;
import com.termux.app.dock.DockLayoutPolicy;
import com.termux.app.dock.DockStyle;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.RowPlacement;
import com.termux.app.wall.PageRef;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The Terminal's rest as a crossing from Home pre-sizes it ({@link StackLayout.RestInput#ownRows})
 * is the room the landing's pass lays out ({@link StackLayout#layout}), so the terminal's grid is
 * resized once, while the page arrives, and not again at the landing. Home's own layout stands
 * rows the Terminal's does not, so a rest read off the half on screen comes out wrong: pong,
 * 1080 px wide at 420 dpi, a 670 px keyboard.
 */
public class StackLayoutOwnRowsTest {

    private static final float DENSITY = 2.625f;
    private static final int WIDTH = 1080;
    /** Pong's in-app keyboard. */
    private static final int KEYBOARD = 670;

    /** A window: its pinned apps and the A-Z index along the bottom, above the keyboard. */
    private static final PlaceLayout WINDOW = new PlaceLayout(Edge.TOP, RowPlacement.BOTTOM,
        true, Edge.BOTTOM, PlaceLayout.KeyboardMode.RESIZE,
        PlaceLayout.KeyboardForm.DOCKED, 4, 5);
    /** The same window with its pinned apps standing under the keyboard. */
    private static final PlaceLayout WINDOW_APPS_UNDER = WINDOW
        .withSlot(Element.APPS, new Slot(false, Edge.BOTTOM, 0, true));
    /** Home: its pinned apps alone along the bottom. */
    private static final PlaceLayout HOME = new PlaceLayout(Edge.TOP, RowPlacement.BOTTOM,
        false, Edge.BOTTOM, PlaceLayout.KeyboardMode.RESIZE,
        PlaceLayout.KeyboardForm.DOCKED, 4, 5);

    private static Half half(PlaceLayout layout, boolean floating) {
        return Half.builder(layout).floating(floating).dockHeightScale(1.95f)
            .design(DockStyle.GLASS_TRAY).build();
    }

    private static Snapshot.Builder device(PlaceLayout window, boolean floating) {
        return Snapshot.builder(half(HOME, floating), half(window, floating))
            .density(DENSITY).widthPx(WIDTH)
            .baseToolbarHeightPx(DockLayoutPolicy.baseToolbarHeightPx(DENSITY))
            .pinnedSlotCount(7)
            .preferencesAvailable(true);
    }

    /** The crossing's rest of the Terminal, read while Home is committed. */
    private static int restFromHome(PlaceLayout window, boolean floating) {
        Snapshot fromHome = device(window, floating).rows(PageRef.HOME).arrangement(HOME).build();
        StackLayout.RestInput in = new StackLayout.RestInput(fromHome, PageRef.TERMINAL)
            .ownRows();
        in.keyboardShown = true;
        in.keyboardHeightPx = KEYBOARD;
        return StackLayout.restReservationPx(in);
    }

    /** The landing's pass on the Terminal, the keyboard up, filled the way the activity fills it. */
    private static int settled(PlaceLayout window, boolean floating) {
        Snapshot onTerminal = device(window, floating).rows(PageRef.TERMINAL).arrangement(window)
            .build();
        StackLayout.Input in = new StackLayout.Input(onTerminal);
        in.toolbarShown = PlaceChromePolicy.dockShown(window);
        in.keyboardShown = true;
        in.keyboardHeightPx = KEYBOARD;
        in.flushAllowed = true;
        return StackLayout.layout(in, new DockGeometry()).contentReservationPx;
    }

    @Test
    public void theTerminalsRestFromHomeIsTheRoomItsLandingLaysOut() {
        assertEquals(settled(WINDOW, false), restFromHome(WINDOW, false));
        assertEquals("Floating", settled(WINDOW, true), restFromHome(WINDOW, true));
    }

    @Test
    public void bandsUnderTheKeyboardAreInTheRestToo() {
        assertFalse(EdgeStackPolicy.underKeyboard(WINDOW).contains(Element.APPS));
        assertTrue(EdgeStackPolicy.underKeyboard(WINDOW_APPS_UNDER).contains(Element.APPS));
        assertEquals(settled(WINDOW_APPS_UNDER, false), restFromHome(WINDOW_APPS_UNDER, false));
        assertEquals("Floating", settled(WINDOW_APPS_UNDER, true),
            restFromHome(WINDOW_APPS_UNDER, true));
    }
}
