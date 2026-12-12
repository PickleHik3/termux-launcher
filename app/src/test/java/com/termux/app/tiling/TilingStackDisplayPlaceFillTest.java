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

    private static final PaneSpec SHELL = PaneSpec.shell("/home");

    /** Home (two pages), Workspace 1, the Display place, Workspace 2, the waiting one; Home in front. */
    private static TilingStack withPlace() {
        TilingStack stack = TilingStack.firstStart(2, "/home");
        stack.openInNewWorkspace(SHELL);
        stack.goTo(Place.home(0));
        stack.addDisplayPlace(2);
        return stack;
    }

    @Test
    public void theFirstPaneFillsTheEmptyPlaceAndGoesThere() {
        TilingStack stack = withPlace();

        long id = stack.openInDisplayPlace(PaneSpec.display());

        assertEquals(Place.workspace(2), stack.placeOf(id));
        assertEquals(Place.workspace(2), stack.current());
        assertEquals(id, stack.displayPlacePane().id());
        assertEquals(PaneKind.DISPLAY, stack.frontKind());
    }

    @Test
    public void theNextOneIsAnOrdinaryPane() {
        TilingStack stack = withPlace();
        stack.openInDisplayPlace(PaneSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        assertEquals(TilingStack.NO_PANE, stack.openInDisplayPlace(PaneSpec.linuxApp("firefox", "Firefox")));
        assertEquals(1, stack.workspace(2).panes().size());
    }

    @Test
    public void withoutAPlaceNothingOpensThere() {
        TilingStack stack = TilingStack.firstStart(1, "/home");

        assertEquals(TilingStack.NO_PANE, stack.openInDisplayPlace(PaneSpec.display()));
        assertNull(stack.displayPlacePane());
    }

    @Test
    public void closingItsPaneLeavesThePlaceEmptyAndInFront() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        stack.close(id);

        assertEquals(2, stack.displayPlaceNumber());
        assertEquals(Place.workspace(2), stack.current());
        assertNull(stack.displayPlacePane());
        // An emptied place takes the next app opened.
        long next = stack.openInDisplayPlace(PaneSpec.linuxApp("firefox", "Firefox"));
        assertEquals(Place.workspace(2), stack.placeOf(next));
    }

    @Test
    public void nothingJoinsItsPane() {
        TilingStack stack = withPlace();
        long display = stack.openInDisplayPlace(PaneSpec.display());
        long shell = stack.workspace(1).panes().get(0).id();

        assertFalse(stack.joinTab(shell, display));
        assertFalse(stack.stack(shell, display));
        assertFalse(stack.movePane(shell, Place.workspace(2)));
        assertEquals(1, stack.workspace(2).panes().size());
        assertEquals(Place.workspace(1), stack.placeOf(shell));
    }

    @Test
    public void itsPaneSentAwayLeavesItEmpty() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        assertTrue(stack.movePane(id, Place.workspace(1)));

        assertEquals(Place.workspace(1), stack.placeOf(id));
        assertEquals(2, stack.displayPlaceNumber());
        assertNull(stack.displayPlacePane());
    }

    @Test
    public void aDisplayOpenElsewhereMovesIntoTheEmptyPlaceAndTheFrontStays() {
        TilingStack stack = withPlace();
        stack.goTo(Place.workspace(1));
        long display = stack.open(PaneSpec.display());

        assertTrue(stack.moveIntoDisplayPlace(display));

        assertEquals(Place.workspace(2), stack.placeOf(display));
        assertEquals(Place.workspace(1), stack.current());
        assertEquals(1, stack.workspace(1).panes().size());
        long shell = stack.workspace(1).panes().get(0).id();
        assertFalse(stack.moveIntoDisplayPlace(shell));
    }

    @Test
    public void removingItInFrontTakesItsPaneToTheWorkspaceLastInFront() {
        TilingStack stack = withPlace();
        stack.goTo(Place.workspace(3));
        long id = stack.openInDisplayPlace(PaneSpec.linuxApp("org.gimp.GIMP", "GIMP"));
        long uid = stack.workspace(3).uid();

        assertTrue(stack.removeDisplayPlace());

        assertEquals(0, stack.displayPlaceNumber());
        Place now = stack.placeOf(id);
        assertEquals(uid, stack.workspace(now.workspaceNumber()).uid());
        assertEquals(now, stack.current());
        assertEquals(2, stack.workspace(now.workspaceNumber()).panes().size());
    }

    @Test
    public void removingItBehindTakesItsPaneToTheWorkspaceLastInFrontAndStaysPut() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.display());
        stack.goTo(Place.workspace(1));
        long uid = stack.workspace(1).uid();

        stack.removeDisplayPlace();

        assertEquals(Place.workspace(1), stack.current());
        assertEquals(uid, stack.workspace(stack.placeOf(id).workspaceNumber()).uid());
    }

    @Test
    public void theSavedFormKeepsItsPane() throws Exception {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.display());

        TilingStack read = TilingStack.fromJson(stack.toJson());

        assertEquals(2, read.displayPlaceNumber());
        assertEquals(id, read.displayPlacePane().id());
        assertEquals(Place.workspace(2), read.current());
    }

    @Test
    public void itsPaneDoesNotFloatOrGoAway() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.display());

        assertFalse(stack.setFloat(id, true));
        assertFalse(stack.setMinimised(id, true));
        assertEquals(id, stack.displayPlacePane().id());
        assertTrue(stack.setFullScreen(id, true));
    }

    @Test
    public void itsPaneIsShownFillingThePlaceByWhatEveryPageReads() {
        TilingStack stack = withPlace();
        long id = stack.openInDisplayPlace(PaneSpec.linuxApp("org.gimp.GIMP", "GIMP"));

        // One owner for the render and the landing frame's plan alike.
        assertEquals(id, ShownLayout.maximisedOf(stack.workspace(2)));
        assertEquals(TilingStack.NO_PANE, ShownLayout.maximisedOf(stack.workspace(1)));
    }
}
