package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The size tile's diagram and the menu's switch: where their fill and thumb stand. */
public class WindowSizeDiagramTest {

    @Test public void theFillRunsFromTheInsetByItsShareOfTheRoomInsideIt() {
        assertEquals(3f, WindowSizeDiagram.fillRight(48f, 3f, 0f), 0f);
        assertEquals(24f, WindowSizeDiagram.fillRight(48f, 3f, 0.5f), 0f);
        assertEquals(45f, WindowSizeDiagram.fillRight(48f, 3f, 1f), 0f);
    }

    @Test public void aShareBeyondTheBoxIsKeptInsideIt() {
        assertEquals(45f, WindowSizeDiagram.fillRight(48f, 3f, 2f), 0f);
        assertEquals(3f, WindowSizeDiagram.fillRight(48f, 3f, -1f), 0f);
    }

    @Test public void theSwitchThumbStandsAtTheEndWhileOnAndTheStartWhileOff() {
        assertEquals(10f + 3f, WindowMenuSwitch.thumbCentreX(44f, 26f, false, 20f), 0f);
        assertEquals(44f - 3f - 10f, WindowMenuSwitch.thumbCentreX(44f, 26f, true, 20f), 0f);
    }
}
