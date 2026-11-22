package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import com.termux.app.chrome.CaptureStandIn.Route;

import org.junit.Test;

/**
 * How the frozen page layer's capture draws each view: a slab holding its live node stands in as
 * its still frame, every group above one is drawn straight into the capture (its own draw when it
 * has drawing of its own, else walked), and everything else is recorded by its node as before.
 */
public class CaptureStandInTest {

    @Test
    public void aSlabHoldingItsLiveNodeStandsIn() {
        assertEquals(Route.STAND_IN, CaptureStandIn.route(true, false, false));
    }

    @Test
    public void aViewWithNoLiveSlabBeneathIsRecordedByItsNode() {
        assertEquals(Route.RECORD, CaptureStandIn.route(false, false, false));
        // A pane's frame with no live slab in it keeps its own node, bezel and clip included.
        assertEquals(Route.RECORD, CaptureStandIn.route(false, false, true));
    }

    @Test
    public void aFrameAboveALiveSlabDrawsItselfAndAsksForEachChild() {
        assertEquals(Route.OWN_DRAW, CaptureStandIn.route(false, true, true));
    }

    @Test
    public void aPlainGroupAboveALiveSlabIsWalked() {
        assertEquals(Route.WALK, CaptureStandIn.route(false, true, false));
    }
}
