package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/** The reel's stations number the Workspaces as they are shown, the Display place without one (ADR 0055). */
public class WorkspaceReelStationsTest {

    @Test
    public void theDisplayStationHasNoNumberWhateverIsInFront() {
        // Home, Workspace 1, the Display place, Workspace 2.
        assertArrayEquals(new String[] {"", "1", "", "2"}, WorkspaceReelDrawer.stationLabels(0, 4, 2));
        // No Home pages: the reel starts at level 1.
        assertArrayEquals(new String[] {"", "1", "2"}, WorkspaceReelDrawer.stationLabels(1, 3, 1));
    }

    @Test
    public void withoutTheDisplayPlaceEveryWorkspaceKeepsItsLevel() {
        assertArrayEquals(new String[] {"", "1", "2", "3"}, WorkspaceReelDrawer.stationLabels(0, 4, 0));
    }
}
