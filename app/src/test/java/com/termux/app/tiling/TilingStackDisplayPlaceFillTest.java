package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The Display place holding its one window (ADR 0055 §2-3, spec display-place slices 2 and 3): the
 * X11 display or the first Linux app opened fills it; nothing else enters it; removing it keeps
 * the window.
 */
public class TilingStackDisplayPlaceFillTest {

    private static final WindowSpec SHELL = WindowSpec.shell("/home");

    /** Home (two pages), Workspace 1, the Display place, Workspace 2, the waiting one; Home in front. */
    private static TilingStack withPlace() {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        stack.openInNewWorkspace(SHELL);
        stack.goTo(Place.home(0));
        stack.addDisplayPlace(2);
        return stack;
    }

    @Test
    public void theFirstWindowFillsTheEmptyPlaceAndGoesThere() {
        TilingStack stack = withPlace();

        long id = stack.openInDisplayPlace(WindowSpec.display());

        assertEquals(Place.workspace(2), stack.placeOf(id));
        assertEquals(Place.workspace(2), stack.current());
        assertEquals(id, stack.displayPlaceWindow().id());
        assertEquals(WindowKind.DISPLAY, stack.frontKind());
    }

    @Test
    public void theNextOneIsAnOrdinaryWindow() {
        TilingStack stack = withPlace();
        stack.openInDisplayPlace(WindowSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        assertEquals(TilingStack.NO_WINDOW, stack.openInDisplayPlace(WindowSpec.linuxApp("firefox", "Firefox")));
        assertEquals(1, stack.workspace(2).windows().size());
    }

    @Test
    public void withoutAPlaceNothingOpensThere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");

        assertEquals(TilingStack.NO_WINDOW, stack.openInDisplayPlace(WindowSpec.display()));
        assertNull(stack.displayPlaceWindow());
    }

    @Test
    public void closingItsWindowLeavesThePlaceEmptyAndInFront() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        stack.close(id);

        assertEquals(2, stack.displayPlaceNumber());
        assertEquals(Place.workspace(2), stack.current());
        assertNull(stack.displayPlaceWindow());
        // An emptied place takes the next app opened.
        long next = stack.openInDisplayPlace(WindowSpec.linuxApp("firefox", "Firefox"));
        assertEquals(Place.workspace(2), stack.placeOf(next));
    }

    @Test
    public void nothingJoinsItsWindow() {
        TilingStack stack = withPlace();
        long display = stack.openInDisplayPlace(WindowSpec.display());
        long shell = stack.workspace(1).windows().get(0).id();

        assertFalse(stack.joinTab(shell, display));
        assertFalse(stack.stack(shell, display));
        assertFalse(stack.moveWindow(shell, Place.workspace(2)));
        assertEquals(1, stack.workspace(2).windows().size());
        assertEquals(Place.workspace(1), stack.placeOf(shell));
    }

    @Test
    public void itsWindowSentAwayLeavesItEmpty() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        assertTrue(stack.moveWindow(id, Place.workspace(1)));

        assertEquals(Place.workspace(1), stack.placeOf(id));
        assertEquals(2, stack.displayPlaceNumber());
        assertNull(stack.displayPlaceWindow());
    }

    @Test
    public void aDisplayOpenElsewhereMovesIntoTheEmptyPlaceAndTheFrontStays() {
        TilingStack stack = withPlace();
        stack.goTo(Place.workspace(1));
        long display = stack.open(WindowSpec.display());

        assertTrue(stack.moveIntoDisplayPlace(display));

        assertEquals(Place.workspace(2), stack.placeOf(display));
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(1, stack.workspace(1).windows().size());
        long shell = stack.workspace(1).windows().get(0).id();
        assertFalse(stack.moveIntoDisplayPlace(shell));
    }

    @Test
    public void removingItInFrontTakesItsWindowToTheWorkspaceLastInFront() {
        TilingStack stack = withPlace();
        stack.goTo(Place.workspace(3));
        long id = stack.openInDisplayPlace(WindowSpec.linuxApp("org.gimp.GIMP", "GIMP"));
        long uid = stack.workspace(3).uid();

        assertTrue(stack.removeDisplayPlace());

        assertEquals(0, stack.displayPlaceNumber());
        Place now = stack.placeOf(id);
        assertEquals(uid, stack.workspace(now.workspaceNumber()).uid());
        assertEquals(now, stack.current());
        assertEquals(2, stack.workspace(now.workspaceNumber()).windows().size());
    }

    @Test
    public void removingItBehindTakesItsWindowToTheWorkspaceLastInFrontAndStaysPut() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.display());
        stack.goTo(Place.workspace(1));
        long uid = stack.workspace(1).uid();

        stack.removeDisplayPlace();

        assertEquals(Place.workspace(1), stack.current());
        assertEquals(uid, stack.workspace(stack.placeOf(id).workspaceNumber()).uid());
    }

    @Test
    public void theSavedFormKeepsItsWindow() throws Exception {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.display());

        TilingStack read = TilingStack.fromJson(stack.toJson());

        assertEquals(2, read.displayPlaceNumber());
        assertEquals(id, read.displayPlaceWindow().id());
        assertEquals(Place.workspace(2), read.current());
    }

    @Test
    public void itsWindowDoesNotFloatOrGoAway() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.display());

        assertFalse(stack.setFloat(id, true));
        assertFalse(stack.setMinimised(id, true));
        assertEquals(id, stack.displayPlaceWindow().id());
        assertTrue(stack.setFullScreen(id, true));
    }

    @Test
    public void itsWindowIsShownFillingThePlaceByWhatEveryPageReads() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(WindowSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        // One owner for the render and the landing frame's plan alike.
        assertEquals(id, ShownLayout.maximisedOf(stack.workspace(2)));
        assertEquals(TilingStack.NO_WINDOW, ShownLayout.maximisedOf(stack.workspace(1)));
    }
}
