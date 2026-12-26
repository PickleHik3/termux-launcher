package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Where a Linux window (the X11 Display, a Wayland app or desktop) opens: a new window, never a new
 * Workspace while one holds windows. From Home it joins the Workspace visited last.
 */
public class TilingStackOpenAsWindowTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");

    @Test
    public void fromHomeTheDisplayOpensAsANewWindowInTheWorkspaceLeftLast() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        stack.openIn(Place.workspace(2), SHELL, false);
        int workspaces = stack.workspaceCount();
        stack.goTo(Place.workspace(2));
        stack.goTo(Place.home(0));

        long id = stack.openAsWindow(PaneSpec.display());

        assertEquals("no Workspace is added", workspaces, stack.workspaceCount());
        assertEquals(Place.workspace(2), stack.current());
        TilingWorkspace two = stack.workspace(2);
        assertEquals("a window of its own beside the shell", 2, two.groups().size());
        assertTrue(two.panes().contains(stack.pane(id)));
    }

    @Test
    public void fromHomeAWaylandAppJoinsTheSameWay() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        int workspaces = stack.workspaceCount();
        stack.goTo(Place.workspace(1));
        stack.goTo(Place.home(0));

        stack.openAsWindow(PaneSpec.linuxApp("org.x.app", "App"));

        assertEquals(workspaces, stack.workspaceCount());
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(2, stack.workspace(1).groups().size());
    }

    @Test
    public void neverVisitedTheFirstWorkspaceHoldingWindowsTakesIt() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        int workspaces = stack.workspaceCount();

        stack.openAsWindow(PaneSpec.display());

        assertEquals(workspaces, stack.workspaceCount());
        assertEquals(Place.workspace(1), stack.current());
    }

    @Test
    public void aWorkspaceLeftEmptyIsPassedOver() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        long gone = stack.openIn(Place.workspace(2), SHELL, false);
        stack.goTo(Place.workspace(2));
        stack.close(gone);
        stack.goTo(Place.home(0));

        stack.openAsWindow(PaneSpec.display());

        assertEquals(Place.workspace(1), stack.current());
    }

    @Test
    public void withNoWindowAnywhereItStartsAWorkspace() {
        TilingStack stack = TilingStack.empty(1);

        long id = stack.openAsWindow(PaneSpec.display());

        assertEquals(Place.workspace(1), stack.current());
        assertTrue(stack.workspace(1).panes().contains(stack.pane(id)));
    }

    @Test
    public void inAWorkspaceItOpensBesideTheFocusedWindowAsBefore() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        stack.openIn(Place.workspace(2), SHELL, false);
        stack.goTo(Place.workspace(1));

        stack.openAsWindow(PaneSpec.display());

        assertEquals(Place.workspace(1), stack.current());
        assertEquals(2, stack.workspace(1).groups().size());
    }

    /** For a user who went elsewhere while the app started: the tile it would have had, and nobody moves. */
    @Test
    public void asideItTakesTheSamePlaceAndHomeStaysInFront() {
        TilingStack stack = TilingStack.empty(1);
        stack.openIn(Place.workspace(1), SHELL, false);
        stack.openIn(Place.workspace(2), SHELL, false);
        stack.goTo(Place.workspace(2));
        stack.goTo(Place.home(0));

        long id = stack.openAsWindowAside(PaneSpec.linuxApp("firefox", "Firefox"));

        assertEquals(Place.workspace(2), stack.placeOf(id));
        assertEquals(Place.home(0), stack.current());
    }

    @Test
    public void asideItFillsTheEmptyDisplayPlace() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        stack.goTo(Place.workspace(1));
        stack.addDisplayPlace(2);

        long id = stack.openAsWindowAside(PaneSpec.linuxApp("firefox", "Firefox"));

        assertEquals(id, stack.displayPlacePane().id());
        assertEquals(Place.workspace(1), stack.current());
    }
}
