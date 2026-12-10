package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The reel is placed again when its places change with Home in front (ADR 0055 review). */
public class ReelStationsTest {

    @Test
    public void aDisplayPlaceAddedOrMovedOnHomeMovesTheStations() {
        ReelStations stations = new ReelStations();
        assertTrue(stations.moved(0, 3, 0));
        assertFalse(stations.moved(0, 3, 0));

        // Added from Overview while Home stays in front: one more place, the Display at level 2.
        assertTrue(stations.moved(0, 4, 2));
        // Dragged to level 3: the same count, the Display elsewhere.
        assertTrue(stations.moved(0, 4, 3));
        assertFalse(stations.moved(0, 4, 3));
        // A Workspace closed elsewhere.
        assertTrue(stations.moved(0, 3, 3));
    }
}
