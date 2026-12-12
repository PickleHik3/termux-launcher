package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where Go to Display goes when there is no Display place: the display window visited last, or none. */
public class TilingStackLastDisplayTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");

    @Test
    public void noDisplayOpenIsNowhere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertEquals(TilingStack.NO_PANE, stack.lastDisplayPane());
    }

    @Test
    public void aLinuxAppOrTheX11DisplayIsADisplayAShellIsNot() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        long app = stack.openIn(Place.workspace(1), PaneSpec.linuxApp("org.x.app", "App"), false);
        assertEquals(app, stack.lastDisplayPane());
    }

    @Test
    public void onHomeItsOwnFloatingDisplayComesFirst() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), PaneSpec.display(), false);
        long floating = stack.openIn(Place.home(0), PaneSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.home(0));
        assertEquals(floating, stack.lastDisplayPane());
    }

    @Test
    public void onHomeTheFocusedDisplayComesFirst() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.home(0), PaneSpec.display(), false);
        long second = stack.openIn(Place.home(0), PaneSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.home(0));
        stack.focusPane(second);
        assertEquals(second, stack.lastDisplayPane());
    }

    @Test
    public void ofSeveralTheOneInThePlaceVisitedLastWins() {
        TilingStack stack = TilingStack.empty(1);
        long first = stack.openIn(Place.workspace(1), PaneSpec.display(), false);
        stack.openIn(Place.workspace(2), SHELL, false);
        long second = stack.openIn(Place.workspace(3), PaneSpec.linuxApp("org.x.app", "App"), false);
        stack.goTo(Place.workspace(1));
        stack.goTo(Place.workspace(2));
        assertEquals("Workspace 1 was left last", first, stack.lastDisplayPane());
        stack.goTo(Place.workspace(3));
        assertEquals("the one in front first", second, stack.lastDisplayPane());
        stack.goTo(Place.workspace(2));
        assertEquals(second, stack.lastDisplayPane());
    }
}
