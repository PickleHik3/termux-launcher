package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Auto's placement of a window opened here (ADR 0045): halve, then stack, then a new column. */
public class AutoPlacementTest {

    /** Pong-ish portrait room in px: 1038 wide, 1900 tall, 16 gap. */
    private static final ScrollingLayoutPolicy.Viewport PORTRAIT = new ScrollingLayoutPolicy.Viewport(1038f, 1900f, 16f, false);
    private static final ScrollingLayoutPolicy.Viewport LANDSCAPE = new ScrollingLayoutPolicy.Viewport(2200f, 900f, 16f, true);
    /** A terminal of about 40 columns by 8 rows. */
    private static final float MIN_W = 40 * 22f;
    private static final float MIN_H = 8 * 48f;

    private static ScrollingLayoutPolicy.Column column(float width, long... ids) {
        return new ScrollingLayoutPolicy.Column(ids, width, true);
    }

    private static ScrollingLayoutPolicy.State state(long focused, ScrollingLayoutPolicy.Column... columns) {
        return new ScrollingLayoutPolicy.State(new ArrayList<>(Arrays.asList(columns)), focused, 0f);
    }

    private static AutoPlacement.Step step(ScrollingLayoutPolicy.State s, ScrollingLayoutPolicy.Viewport v, long id, boolean tabs) {
        return AutoPlacement.place(s, v, id, tabs, MIN_W / 2f, MIN_H).step;
    }

    @Test
    public void aFullColumnHalvesThenAHalfStacksThenANewColumnOpens() {
        assertEquals(AutoPlacement.Step.HALVE, step(state(1, column(1f, 1)), PORTRAIT, 1, false));
        assertEquals(AutoPlacement.Step.STACK, step(state(1, column(0.5f, 1), column(0.5f, 2)), PORTRAIT, 1, false));
        assertEquals(AutoPlacement.Step.NEW_COLUMN, step(state(1, column(0.5f, 1, 3), column(0.5f, 2)), PORTRAIT, 1, false));
    }

    @Test
    public void halvingGivesTwoHalvesAndANewColumnTakesTheFocusedWidth() {
        ScrollingLayoutPolicy.State synced = state(1, column(1f, 1), column(1f, 2));
        ScrollingLayoutPolicy.State halved = AutoPlacement.settle(
            AutoPlacement.place(state(1, column(1f, 1)), PORTRAIT, 1, false, 0f, 0f), synced, PORTRAIT, 1, 2);
        assertEquals(0.5f, halved.column(0).widthFraction, 0.001f);
        assertEquals(0.5f, halved.column(1).widthFraction, 0.001f);
        ScrollingLayoutPolicy.State before = state(1, column(0.5f, 1, 3));
        ScrollingLayoutPolicy.State opened = AutoPlacement.settle(
            AutoPlacement.place(before, PORTRAIT, 1, false, 0f, 0f), state(1, column(0.5f, 1, 3), column(1f, 4)), PORTRAIT, 1, 4);
        assertEquals(0.5f, opened.column(1).widthFraction, 0.001f);
    }

    @Test
    public void aStackTooSmallForTwoTerminalsOpensANewColumn() {
        // A third of a portrait screen is narrower than a 40-column terminal.
        ScrollingLayoutPolicy.State thirds = state(1, column(1f / 3f, 1), column(2f / 3f, 2));
        assertEquals(AutoPlacement.Step.NEW_COLUMN, AutoPlacement.place(thirds, PORTRAIT, 1, false, MIN_W, MIN_H).step);
    }

    @Test
    public void aTabIsSplitBesideItsGroupNeverIntoIt() {
        assertEquals(AutoPlacement.Step.NEW_COLUMN, step(state(1, column(0.5f, 1), column(0.5f, 2)), PORTRAIT, 1, true));
        assertEquals(AutoPlacement.Step.HALVE, step(state(1, column(1f, 1)), PORTRAIT, 1, true));
    }

    @Test
    public void aStackedWindowOpensANewColumn() {
        assertEquals(AutoPlacement.Step.NEW_COLUMN, step(state(3, column(0.5f, 1, 3)), PORTRAIT, 3, false));
    }

    @Test
    public void landscapeTakesThirdsOnceTwoHalvesStandSideBySide() {
        ScrollingLayoutPolicy.State halves = state(1, column(0.5f, 1), column(0.5f, 2));
        AutoPlacement.Decision decision = AutoPlacement.place(halves, LANDSCAPE, 1, false, MIN_W, MIN_H);
        assertEquals(AutoPlacement.Step.THIRDS, decision.step);
        assertEquals(2L, decision.neighbour);
        ScrollingLayoutPolicy.State settled = AutoPlacement.settle(decision,
            state(1, column(0.5f, 1), column(1f, 9), column(0.5f, 2)), LANDSCAPE, 1, 9);
        for (int i = 0; i < 3; i++) assertEquals(1f / 3f, settled.column(i).widthFraction, 0.001f);
        // A full landscape column still halves first.
        assertEquals(AutoPlacement.Step.HALVE, step(state(1, column(1f, 1)), LANDSCAPE, 1, false));
    }

    @Test
    public void aWindowWithNoColumnOpensANewOne() {
        List<ScrollingLayoutPolicy.Column> none = new ArrayList<>();
        assertEquals(AutoPlacement.Step.NEW_COLUMN, step(new ScrollingLayoutPolicy.State(none, 1, 0f), PORTRAIT, 1, false));
    }
}
