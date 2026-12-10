package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.HomePlacePolicy.StartIn;

import org.junit.Test;

/** Which place is home under Terl, from Start in and Use as (ADR 0051 §6). */
public class HomePlacePolicyTest {

    @Test
    public void readsWorkspaceAndEverythingElseAsHome() {
        assertEquals(StartIn.WORKSPACE, StartIn.read("workspace"));
        assertEquals(StartIn.HOME, StartIn.read("home"));
        assertEquals("v1's Display is a window now", StartIn.HOME, StartIn.read("display"));
        assertEquals(StartIn.HOME, StartIn.read("assistant"));
        assertEquals(StartIn.HOME, StartIn.read(null));
    }

    @Test
    public void startInHomeKeepsTodaysWay() {
        assertNull("a cold start opens where it was left", HomePlacePolicy.coldStart(StartIn.HOME, true));
        assertEquals(Place.home(2), HomePlacePolicy.homePress(StartIn.HOME, true, 2));
        assertFalse("a press from an app returns to the place left",
            HomePlacePolicy.homeOnReturn(StartIn.HOME, true));
        assertFalse(HomePlacePolicy.moves(StartIn.HOME, true, 0, Place.home(0)));
        assertTrue(HomePlacePolicy.moves(StartIn.HOME, true, 0, Place.workspace(1)));
    }

    @Test
    public void startInWorkspaceMakesWorkspaceOneHome() {
        assertEquals(Place.workspace(1), HomePlacePolicy.coldStart(StartIn.WORKSPACE, true));
        assertEquals(Place.workspace(1), HomePlacePolicy.homePress(StartIn.WORKSPACE, true, 1));
        assertTrue("from another app too", HomePlacePolicy.homeOnReturn(StartIn.WORKSPACE, true));
        assertTrue("from the Home page", HomePlacePolicy.moves(StartIn.WORKSPACE, true, 0, Place.home(0)));
        assertTrue(HomePlacePolicy.moves(StartIn.WORKSPACE, true, 0, Place.workspace(3)));
        assertFalse("pressed there it stays",
            HomePlacePolicy.moves(StartIn.WORKSPACE, true, 0, Place.workspace(1)));
    }

    @Test
    public void terminalOnlyKeepsTodaysWayWhateverStartInSays() {
        for (StartIn startIn : StartIn.values()) {
            assertNull(HomePlacePolicy.coldStart(startIn, false));
            assertEquals(Place.workspace(1), HomePlacePolicy.homePress(startIn, false, 0));
            assertFalse(HomePlacePolicy.homeOnReturn(startIn, false));
        }
    }

    @Test
    public void workspaceHomeAfterOverlayExit() {
        assertTrue("Start in = Workspace: closing an overlay goes on to Workspace 1",
            HomePlacePolicy.homeAfterClose(StartIn.WORKSPACE, true));
        assertFalse("Start in = Home: the page underneath stays",
            HomePlacePolicy.homeAfterClose(StartIn.HOME, true));
        assertFalse(HomePlacePolicy.homeAfterClose(null, true));
        for (StartIn startIn : StartIn.values()) {
            assertFalse("Terminal only keeps the place underneath",
                HomePlacePolicy.homeAfterClose(startIn, false));
        }
    }

    @Test
    public void noStartInReadsAsHome() {
        assertNull(HomePlacePolicy.coldStart(null, true));
        assertEquals(Place.home(0), HomePlacePolicy.homePress(null, true, -1));
        assertFalse(HomePlacePolicy.homeOnReturn(null, true));
    }

    /** Developer 12-10: home is chosen in Overview, on any Home page's card or Workspace 1's. */
    @Test
    public void overviewOffersHomeOnAnyHomePageAndWorkspaceOneOnly() {
        HomePlacePolicy.StartIn home = HomePlacePolicy.StartIn.HOME;
        HomePlacePolicy.StartIn workspace = HomePlacePolicy.StartIn.WORKSPACE;
        // Start in Home, page 2 set as home: pages 1 and 3 and Workspace 1 offer it, page 2 and Workspace 2 do not.
        assertTrue(HomePlacePolicy.offersHome(Place.home(0), home, true, 1));
        assertFalse(HomePlacePolicy.offersHome(Place.home(1), home, true, 1));
        assertTrue(HomePlacePolicy.offersHome(Place.workspace(1), home, true, 1));
        assertFalse(HomePlacePolicy.offersHome(Place.workspace(2), home, true, 1));
        // Workspace 1 home: it no longer offers, every Home page does.
        assertFalse(HomePlacePolicy.offersHome(Place.workspace(1), workspace, true, 1));
        assertTrue(HomePlacePolicy.offersHome(Place.home(1), workspace, true, 1));
        // What each choice writes.
        assertEquals(home, HomePlacePolicy.choose(Place.home(2), true));
        assertEquals(workspace, HomePlacePolicy.choose(Place.workspace(1), true));
        assertNull(HomePlacePolicy.choose(Place.workspace(3), true));
        assertEquals("workspace", HomePlacePolicy.stored(workspace));
        assertEquals("home", HomePlacePolicy.stored(home));
        assertEquals(workspace, HomePlacePolicy.StartIn.read(HomePlacePolicy.stored(workspace)));
    }

    @Test
    public void withoutAHomePageWorkspaceOneIsHomeAndNothingOffersIt() {
        assertTrue(HomePlacePolicy.isHome(Place.workspace(1), HomePlacePolicy.StartIn.HOME, false, 0));
        assertFalse(HomePlacePolicy.offersHome(Place.workspace(1), HomePlacePolicy.StartIn.HOME, false, 0));
        assertNull(HomePlacePolicy.choose(Place.workspace(1), false));
    }
}
