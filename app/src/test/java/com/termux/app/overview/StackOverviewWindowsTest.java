package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Overview as the layout stands (spec windows-and-workspaces-2026-12-12): a card for each window
 * with its own split, lines as the places stand, the AI page before Home's pages.
 */
public class StackOverviewWindowsTest {

    private final TilingStack stack = TilingStack.empty(1);
    private long a, b, c, d;
    private Bays.State bays;

    @Before public void setUp() {
        a = stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        b = stack.openIn(Place.workspace(1), WindowSpec.shell("/b"), false);
        c = stack.openIn(Place.workspace(1), WindowSpec.shell("/c"), false);
        d = stack.openIn(Place.workspace(1), WindowSpec.shell("/d"), false);
        stack.goTo(Place.workspace(1));
        // Three panes split in the first window, the fourth alone in the second, b focused there last.
        Bays.Metrics room = new Bays.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
        List<long[]> tiles = new ArrayList<>();
        for (long id : new long[] {a, b, c, d}) {
            tiles.add(new long[] {id});
            bays = Bays.sync(tiles, bays, id, room);
        }
        bays = Bays.focus(bays, b);
        stack.setLayoutState(1, Bays.encode(bays));
    }

    private StackOverviewModel.Row one(StackOverviewModel model) {
        for (StackOverviewModel.Row row : model.rows()) if (Place.workspace(1).equals(row.place)) return row;
        throw new AssertionError("no Workspace 1");
    }

    @Test public void aWorkspaceHasACardForEachWindowHoldingItsPanes() {
        StackOverviewModel model = StackOverviewModel.of(stack);
        List<StackOverviewModel.Card> cards = one(model).cards;
        assertEquals("two windows, not four panes", 2, cards.size());
        assertTrue(cards.get(0).holds(a) && cards.get(0).holds(b) && cards.get(0).holds(c));
        assertFalse(cards.get(0).holds(d));
        assertEquals("the pane focused there last", b, cards.get(0).windowId);
        assertEquals(d, cards.get(1).windowId);
        assertTrue("the split window draws its split", cards.get(0).facts.root instanceof CardFacts.Split);
        assertTrue("one pane: one block", cards.get(1).facts.root instanceof CardFacts.Pane);
        assertEquals("a pane finds its window's card", 1, model.rowOf(c));
        assertEquals(b, model.card(c).windowId);
    }

    @Test public void aNamedWindowsCardCarriesItsName() {
        stack.setLayoutState(1, Bays.encode(Bays.named(bays, 1, "Logs")));
        assertEquals("Logs", one(StackOverviewModel.of(stack)).cards.get(1).name);
    }

    @Test public void linesFollowThePlacementBelowOrBesideHome() {
        StackOverviewModel below = StackOverviewModel.of(stack, StackOverviewModel.NO_TITLES,
            StackOverviewModel.NO_PAGE_NAMES, StackAxis.BELOW, false, false);
        assertEquals("Home, Workspace 1, the waiting one", Arrays.asList(Arrays.asList(0), Arrays.asList(1),
            Arrays.asList(2)), below.lines());
        StackOverviewModel beside = StackOverviewModel.of(stack, StackOverviewModel.NO_TITLES,
            StackOverviewModel.NO_PAGE_NAMES, StackAxis.BESIDE, false, false);
        assertEquals("Workspace 1 shares Home's line", Arrays.asList(Arrays.asList(0, 1), Arrays.asList(2)),
            beside.lines());
    }

    @Test public void theAiPageStandsBeforeHomeOnlyWhenOnAndThereIsAHome() {
        StackOverviewModel on = StackOverviewModel.of(stack, StackOverviewModel.NO_TITLES,
            StackOverviewModel.NO_PAGE_NAMES, StackAxis.BELOW, true, true);
        assertTrue(on.aiPage());
        assertFalse("Workspace 1 is in front, not the AI page", on.aiFront());
        assertFalse(StackOverviewModel.of(stack).aiPage());
        assertFalse(StackOverviewModel.of(TilingStack.empty(0), StackOverviewModel.NO_TITLES,
            StackOverviewModel.NO_PAGE_NAMES, StackAxis.BELOW, true, false).aiPage());
    }

    /** A whole window, taken by its title bar, moves to another Workspace, never to Home or onto a card. */
    @Test public void aWholeWindowDropsOnlyOnAnotherWorkspace() {
        StackOverviewModel model = StackOverviewModel.of(stack);
        int home = -1;
        int waiting = -1;
        for (int r = 0; r < model.rows().size(); r++) {
            Place place = model.rows().get(r).place;
            if (place.isHome()) home = r;
            else if (!Place.workspace(1).equals(place)) waiting = r;
        }
        OverviewDropPolicy.StackDrop drop = OverviewDropPolicy.windowDrop(model, c, waiting);
        assertEquals(OverviewDropPolicy.StackDrop.Type.MOVE, drop.type);
        assertEquals(c, drop.windowId);
        assertEquals(OverviewDropPolicy.StackDrop.Type.NONE, OverviewDropPolicy.windowDrop(model, c, home).type);
        assertEquals("its own Workspace", OverviewDropPolicy.StackDrop.Type.NONE,
            OverviewDropPolicy.windowDrop(model, c, model.rowOf(c)).type);
    }

    /** A pane taken out of its window's split and let go over its own window's card stays put. */
    @Test public void aPaneLetGoOverItsOwnWindowsCardStays() {
        StackOverviewModel model = StackOverviewModel.of(stack);
        assertEquals(OverviewDropPolicy.StackDrop.Type.NONE,
            OverviewDropPolicy.stackDrop(model, c, model.rowOf(c), b).type);
        assertEquals("over the other window's card it joins as a tab", OverviewDropPolicy.StackDrop.Type.TAB,
            OverviewDropPolicy.stackDrop(model, c, model.rowOf(c), d).type);
    }
}
