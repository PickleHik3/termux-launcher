package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where Go to Display goes when there is no Display place: the display window visited last, or none. */
public class TilingStackLastDisplayTest {

    private static final WindowSpec SHELL = WindowSpec.shell("/home");

    @Test
    public void noDisplayOpenIsNowhere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertEquals(TilingStack.NO_WINDOW, stack.lastDisplayWindow());
    }

    @Test
    public void aLinuxAppOrTheX11DisplayIsADisplayAShellIsNot() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        long app = stack.openIn(Place.workspace(1), WindowSpec.linuxApp("org.x.app", "App"), false);
        assertEquals(app, stack.lastDisplayWindow());
    }

    @Test
    public void onHomeItsOwnFloatingDisplayComesFirst() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), WindowSpec.display(), false);
        long floating = stack.openIn(Place.home(0), WindowSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.home(0));
        assertEquals(floating, stack.lastDisplayWindow());
    }

    @Test
    public void onHomeTheFocusedDisplayComesFirst() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.home(0), WindowSpec.display(), false);
        long second = stack.openIn(Place.home(0), WindowSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.home(0));
        stack.focusWindow(second);
        assertEquals(second, stack.lastDisplayWindow());
    }

    @Test
    public void ofSeveralTheOneInThePlaceVisitedLastWins() {
        TilingStack stack = TilingStack.empty(1);
        long first = stack.openIn(Place.workspace(1), WindowSpec.display(), false);
        stack.openIn(Place.workspace(2), SHELL, false);
        long second = stack.openIn(Place.workspace(3), WindowSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.workspace(1));
        stack.goTo(Place.workspace(2));
        assertEquals("Workspace 1 was left last", first, stack.lastDisplayWindow());
        stack.goTo(Place.workspace(3));
        assertEquals("the one in front first", second, stack.lastDisplayWindow());
        stack.goTo(Place.workspace(2));
        assertEquals(second, stack.lastDisplayWindow());
    }
}
