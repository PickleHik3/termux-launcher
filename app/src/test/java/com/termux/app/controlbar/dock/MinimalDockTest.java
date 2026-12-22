package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** What the Minimal Look leaves of a Workspace's Dock. */
public class MinimalDockTest {

    private static final DockItem KEY = DockTestKit.key("ESC", 0);

    private static DockRow top() {
        return DockRow.of(DockRow.Show.TOP, true, Arrays.asList(DockItem.block(DockBlock.PLACE, 0, 1),
            DockItem.block(DockBlock.MARKS, 1, 1), DockItem.block(DockBlock.CPU, 2, 1),
            DockItem.block(DockBlock.CLOCK, 3, 1)));
    }

    private static DockLayout full() {
        return DockLayout.of(Arrays.asList(top(),
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 6))),
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(DockItem.block(DockBlock.AZ, 0, 6))),
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(KEY))));
    }

    @Test public void aLonePaneKeepsItsButtonsTheWayHomeAndTheClock() {
        DockLayout quiet = MinimalDock.of(full(), true);
        assertEquals(2, quiet.rows().size());
        assertEquals(2, quiet.rows().get(0).itemsOf(0).size());
        assertTrue(quiet.rows().get(0).holds(DockBlock.PLACE));
        assertTrue(quiet.rows().get(0).holds(DockBlock.CLOCK));
        assertEquals(Collections.singletonList(KEY), quiet.rows().get(1).itemsOf(0));
    }

    @Test public void theMarksComeBackWithAnotherWindow() {
        DockRow top = MinimalDock.of(full(), false).rows().get(0);
        assertTrue(top.holds(DockBlock.PLACE));
        assertTrue(top.holds(DockBlock.MARKS));
        assertFalse(top.holds(DockBlock.CPU));
    }

    @Test public void aDockOfAppsAndLettersAloneIsKept() {
        DockLayout only = DockLayout.of(Arrays.asList(top(),
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 6)))));
        assertTrue(MinimalDock.of(only, true).rows().get(1).holds(DockBlock.PINNED_APPS));
    }

    @Test public void buttonsShownOnlyWhileTypingAreNoDockWithTheKeyboardDown() {
        DockLayout apart = DockLayout.of(Arrays.asList(top(),
            DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 6))),
            DockRow.of(DockRow.Show.TYPING, true, Collections.singletonList(KEY))));
        assertTrue(MinimalDock.of(apart, true).rows().get(1).holds(DockBlock.PINNED_APPS));
    }
}
