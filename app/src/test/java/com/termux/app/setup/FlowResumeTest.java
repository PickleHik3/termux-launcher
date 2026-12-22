package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class FlowResumeTest {

    @After
    public void tearDown() {
        FlowResume.clear();
    }

    @Test
    public void aNewActivityCarriesOnAtTheStepWithThePicksAndTheSamePerson() {
        // Home after making Trmx the home app starts a new activity mid-flow.
        FlowPicks picks = new FlowPicks();
        FlowResume.begin(false, picks);
        FlowResume.at(3);
        FlowResume.editing(DockSection.class);
        assertTrue(FlowResume.pending());
        assertEquals("and the page opened from it", DockSection.class, FlowResume.editor());
        assertEquals(3, FlowResume.index(6));
        assertFalse(FlowResume.updater());
        assertSame(picks, FlowResume.picks());
    }

    @Test
    public void theStepStaysInsideAShorterFlow() {
        FlowResume.begin(true, new FlowPicks());
        FlowResume.at(5);
        assertEquals(4, FlowResume.index(5));
    }

    @Test
    public void aFinishedRunLeavesNothing() {
        FlowResume.begin(false, new FlowPicks());
        FlowResume.at(2);
        FlowResume.clear();
        assertFalse(FlowResume.pending());
        assertNull(FlowResume.picks());
        FlowResume.at(4);
        assertFalse(FlowResume.pending());
    }

    @Test
    public void aWindowRebuiltDuringTheRunDoesNotPassThePagesIconsOffAsTheLaunchers() {
        FlowResume.begin(false, new FlowPicks());
        assertEquals(false, FlowResume.launcherIcons(false));
        assertEquals(false, FlowResume.launcherIcons(true));
        FlowResume.clear();
        FlowResume.begin(true, new FlowPicks());
        assertEquals(true, FlowResume.launcherIcons(true));
        FlowResume.clear();
    }
}
