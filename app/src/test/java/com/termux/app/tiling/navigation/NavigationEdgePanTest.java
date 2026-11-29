package com.termux.app.tiling.navigation;

import static com.termux.app.tiling.navigation.NavigationEdgePan.Edge;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A carried window moves the view only after a deliberate dwell at an edge (#433). */
public class NavigationEdgePanTest {

    private static final float BAND = 100f;
    private static final long DWELL = 600L;
    private static final int ALL = 15;

    private static NavigationEdgePan pan() {
        return new NavigationEdgePan(BAND, DWELL);
    }

    private static Edge step(NavigationEdgePan pan, float x, float y, int allowed, long now) {
        return pan.step(x, y, 0f, 0f, 1000f, 2000f, allowed, now);
    }

    private static Edge fires(float x, float y, int allowed) {
        NavigationEdgePan pan = pan();
        step(pan, x, y, allowed, 0L);
        return step(pan, x, y, allowed, DWELL);
    }

    @Test
    public void awayFromTheEdgesNothingFills() {
        NavigationEdgePan pan = pan();
        assertEquals(Edge.NONE, step(pan, 500f, 1000f, ALL, 0L));
        assertEquals(Edge.NONE, step(pan, 500f, 1000f, ALL, 5000L));
        assertEquals(0f, pan.fill(5000L), 0f);
    }

    @Test
    public void theEdgeMovesOnceAfterTheDwell() {
        NavigationEdgePan pan = pan();
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, 0L));
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL - 1));
        assertEquals(0.5f, pan.fill(DWELL / 2), 0.001f);
        assertEquals(Edge.RIGHT, step(pan, 990f, 1000f, ALL, DWELL));
        // After the move the view stays until the finger dwells again.
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL + 16));
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, 2 * DWELL - 1));
        assertEquals(Edge.RIGHT, step(pan, 990f, 1000f, ALL, 2 * DWELL));
    }

    @Test
    public void eachEdgeNamesItself() {
        assertEquals(Edge.LEFT, fires(10f, 1000f, ALL));
        assertEquals(Edge.TOP, fires(500f, 10f, ALL));
        assertEquals(Edge.BOTTOM, fires(500f, 1990f, ALL));
    }

    @Test
    public void leavingBeforeItFillsCancelsTheMove() {
        NavigationEdgePan pan = pan();
        step(pan, 990f, 1000f, ALL, 0L);
        step(pan, 990f, 1000f, ALL, DWELL - 10);
        assertEquals(Edge.NONE, step(pan, 500f, 1000f, ALL, DWELL - 5));
        assertEquals(0f, pan.fill(DWELL - 5), 0f);
        // Back at the edge it starts from zero.
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL));
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL + 100));
    }

    @Test
    public void anEdgeNotAllowedNeverFillsAndNeverGoesToHome() {
        // The top edge with only Home above is not allowed: no fill, no move.
        int noTop = ALL & ~NavigationEdgePan.ALLOW_TOP;
        NavigationEdgePan pan = pan();
        step(pan, 500f, 10f, noTop, 0L);
        assertEquals(Edge.NONE, step(pan, 500f, 10f, noTop, 10 * DWELL));
        assertEquals(Edge.NONE, pan.edge());
        assertEquals(0f, pan.fill(10 * DWELL), 0f);
    }

    @Test
    public void aCornerTakesTheDeeperEdge() {
        NavigationEdgePan pan = pan();
        assertEquals(Edge.LEFT, pan.edgeAt(10f, 80f, 0f, 0f, 1000f, 2000f, ALL));
        assertEquals(Edge.TOP, pan.edgeAt(80f, 10f, 0f, 0f, 1000f, 2000f, ALL));
    }

    @Test
    public void movingToAnotherEdgeRestartsTheDwell() {
        NavigationEdgePan pan = pan();
        step(pan, 10f, 1000f, ALL, 0L);
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL));
        assertEquals(Edge.RIGHT, step(pan, 990f, 1000f, ALL, 2 * DWELL));
    }

    @Test
    public void resetForgetsTheDwell() {
        NavigationEdgePan pan = pan();
        step(pan, 990f, 1000f, ALL, 0L);
        pan.reset();
        assertEquals(Edge.NONE, step(pan, 990f, 1000f, ALL, DWELL));
    }
}
