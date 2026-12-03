package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static com.termux.app.controlbar.dock.DockTestKit.row;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Which row the app matches of a {@code %word} borrow. */
public class DockSearchRowTest {

    @Test
    public void theRowHoldingThePinnedAppsWins() {
        DockLayout layout = layout(
            always(key("esc", 0)),
            always(block(DockBlock.PINNED_APPS, 0, 8), key("a", 8)),
            always(key("tab", 0)));
        assertEquals(1, DockSearchRow.pick(layout, false));
        assertEquals(1, DockSearchRow.pick(layout, true));
    }

    @Test
    public void withoutPinnedAppsTheFirstShownRowIsBorrowed() {
        DockLayout layout = layout(
            row(DockRow.Show.TYPING, false, key("a", 0)),
            row(DockRow.Show.KEYBOARD_DOWN, false, key("b", 0)),
            always(key("c", 0)));
        assertEquals(1, DockSearchRow.pick(layout, false));
        assertEquals(0, DockSearchRow.pick(layout, true));
    }

    @Test
    public void pinnedAppsInAHiddenRowAreNotTheOnesShowing() {
        DockLayout layout = layout(
            row(DockRow.Show.TYPING, false, block(DockBlock.PINNED_APPS, 0, 10)),
            always(key("c", 0)));
        assertEquals(1, DockSearchRow.pick(layout, false));
        assertEquals(0, DockSearchRow.pick(layout, true));
    }

    @Test
    public void theAzStripIsNeverBorrowed() {
        DockLayout layout = layout(always(block(DockBlock.AZ, 0, 10)), always(key("c", 0)));
        assertEquals(1, DockSearchRow.pick(layout, false));
        assertEquals(DockSearchRow.APPEARS, DockSearchRow.pick(layout(always(block(DockBlock.AZ, 0, 10))), false));
    }

    @Test
    public void whenNothingShowsARowAppearsForTheSearch() {
        assertEquals(-1, DockSearchRow.pick(DockLayout.empty(), false));
        assertEquals(-1, DockSearchRow.pick(layout(row(DockRow.Show.TYPING, false, key("a", 0))), false));
        assertEquals(-1, DockSearchRow.pick(layout(row(DockRow.Show.KEYBOARD_DOWN, false, key("a", 0))), true));
    }

    @Test
    public void theShippedLayoutsBorrowTheirOneAppsRowOrTheFirst() {
        // Home's apps row (index 1, under the status row) holds the Pinned apps block, in both states.
        assertEquals(1, DockSearchRow.pick(DockLayoutDefaults.home(true, true, true), false));
        assertEquals(1, DockSearchRow.pick(DockLayoutDefaults.home(true, true, true), true));
        assertEquals(0, DockSearchRow.pick(DockLayoutDefaults.home(false, true, true), true));
        assertEquals(0, DockSearchRow.pick(DockLayoutDefaults.terminal(), false));
        assertEquals(0, DockSearchRow.pick(DockLayoutDefaults.terminal(), true));
    }
}
