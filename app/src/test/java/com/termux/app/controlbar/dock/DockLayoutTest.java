package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.items;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static com.termux.app.controlbar.dock.DockTestKit.row;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Dock layout model: kinds, buttons, rows, pages and what shows when. */
public class DockLayoutTest {

    @Test
    public void theLayoutFollowsTheWindowInFront() {
        assertEquals(DockLayoutKind.HOME, DockLayoutKind.of(true, false));
        assertEquals(DockLayoutKind.HOME, DockLayoutKind.of(true, true));
        assertEquals(DockLayoutKind.TERMINAL, DockLayoutKind.of(false, false));
        assertEquals(DockLayoutKind.LINUX_APPS, DockLayoutKind.of(false, true));
    }

    @Test
    public void kindsAndBlocksAreFoundByTheirStoredNames() {
        for (DockLayoutKind kind : DockLayoutKind.values()) assertSame(kind, DockLayoutKind.ofId(kind.id()));
        assertNull(DockLayoutKind.ofId("desktop"));
        assertNull(DockLayoutKind.ofId(null));
        assertEquals("linux_apps", DockLayoutKind.LINUX_APPS.id());
        for (DockBlock block : DockBlock.values()) assertSame(block, DockBlock.ofId(block.id()));
        assertEquals("apps", DockBlock.PINNED_APPS.id());
        assertEquals("chip", DockBlock.PLACE.id());
        assertNull(DockBlock.ofId("search"));
    }

    @Test
    public void onlyActionsAndAppsWorkWithNoTerminalInFront() {
        assertTrue(DockButton.of(DockAct.key("esc")).needsTerminal());
        assertTrue(DockButton.of(DockAct.modifier("ctrl")).needsTerminal());
        assertTrue(DockButton.of(DockAct.text("ls", true)).needsTerminal());
        assertTrue(DockButton.of(DockAct.textField()).needsTerminal());
        assertFalse(DockButton.of(DockAct.action("search")).needsTerminal());
        assertFalse(DockButton.of(DockAct.app("org.mozilla.firefox")).needsTerminal());
    }

    @Test
    public void anActKeepsItsPartsAndKeyNamesAreLowerCase() {
        assertEquals("ctrl+c", DockAct.key("Ctrl+C").value());
        DockAct app = DockAct.app("org.mozilla.firefox", ".App");
        assertEquals("org.mozilla.firefox", app.packageName());
        assertEquals(".App", app.activity());
        assertNull(DockAct.app("org.mozilla.firefox").activity());
        assertTrue(DockAct.text("ls", true).enter());
        assertTrue(DockAct.isToolAction("new_terminal"));
        assertFalse(DockAct.isToolAction("apps"));
    }

    @Test
    public void rowsShownFollowsTheKeyboardState() {
        DockRow always = row(DockRow.Show.ALWAYS, false, key("a", 0));
        DockRow down = row(DockRow.Show.KEYBOARD_DOWN, false, key("b", 0));
        DockRow typing = row(DockRow.Show.TYPING, false, key("c", 0));
        DockLayout layout = layout(always, down, typing);
        assertEquals(Arrays.asList(always, down), layout.rowsShown(false));
        assertEquals(Arrays.asList(always, typing), layout.rowsShown(true));
        assertTrue(layout(down).rowsShown(true).isEmpty());
        assertTrue(DockLayout.empty().rowsShown(false).isEmpty());
    }

    @Test
    public void pagesTurnOnlyOnRowsThatTurn() {
        DockRow stays = row(DockRow.Show.ALWAYS, true, key("a", 0))
            .withPage(1, items(key("x", 0))).withPage(2, items(key("y", 0)));
        DockRow turns = new DockRow(Arrays.asList(items(key("b", 0)), items(key("c", 0))),
            DockRow.Show.ALWAYS, false);
        assertEquals(3, stays.pages().size());
        assertEquals(1, stays.pageCount());
        assertEquals(2, turns.pageCount());
        DockLayout layout = layout(stays, turns);
        assertEquals(2, layout.pageCount());
        // The staying row shows its page 1 whatever the page.
        assertEquals(items(key("a", 0)), layout.itemsOf(0, 0));
        assertEquals(items(key("a", 0)), layout.itemsOf(0, 1));
        // The turning row shows its own page, and nothing past its last.
        assertEquals(items(key("b", 0)), layout.itemsOf(1, 0));
        assertEquals(items(key("c", 0)), layout.itemsOf(1, 1));
        assertTrue(layout.itemsOf(1, 2).isEmpty());
        assertTrue(layout.itemsOf(5, 0).isEmpty());
    }

    @Test
    public void aLayoutHasAtLeastOnePageAndARowAlwaysHasPageOne() {
        assertEquals(1, DockLayout.empty().pageCount());
        DockRow bare = new DockRow(Collections.<List<DockItem>>emptyList(), DockRow.Show.ALWAYS, false);
        assertEquals(1, bare.pages().size());
        assertTrue(bare.pages().get(0).isEmpty());
    }

    @Test
    public void theMostPagesAnyTurningRowHasIsThePageCount() {
        DockRow three = new DockRow(Arrays.asList(items(), items(), items()), DockRow.Show.TYPING, false);
        assertEquals(3, layout(always(key("a", 0)), three).pageCount());
    }

    @Test
    public void aRowOfOnlyTheAzBlockIsTheStrip() {
        assertTrue(always(block(DockBlock.AZ, 0, 10)).isAzStrip());
        assertFalse(always(block(DockBlock.AZ, 0, 5), key("a", 5)).isAzStrip());
        assertFalse(always(block(DockBlock.PINNED_APPS, 0, 10)).isAzStrip());
        assertFalse(always(block(DockBlock.AZ, 0, 10)).withPage(1, items(key("a", 0))).isAzStrip());
    }

    @Test
    public void aRowSortsItsItemsAndNumbersItsPillsByAppearance() {
        DockRow row = always(key("b", 4, 1, 7), key("a", 0, 1, 9), key("c", 1, 1, 9), key("d", 5, 1, 7));
        assertEquals("a", row.itemsOf(0).get(0).button().tap().value());
        assertEquals(Arrays.asList(1, 1, 2, 2), Arrays.asList(row.itemsOf(0).get(0).pill(),
            row.itemsOf(0).get(1).pill(), row.itemsOf(0).get(2).pill(), row.itemsOf(0).get(3).pill()));
        // The same arrangement under other pill numbers is equal.
        assertEquals(row, always(key("a", 0, 1, 1), key("c", 1, 1, 1), key("b", 4, 1, 2), key("d", 5, 1, 2)));
    }

    @Test
    public void aRowIsImmutable() {
        DockRow row = always(key("a", 0));
        DockRow changed = row.withShow(DockRow.Show.TYPING).withEveryPage(true);
        assertEquals(DockRow.Show.ALWAYS, row.show());
        assertFalse(row.everyPage());
        assertEquals(DockRow.Show.TYPING, changed.show());
        assertTrue(changed.everyPage());
        try {
            row.pages().get(0).add(key("b", 1));
            throw new AssertionError("the page is writable");
        } catch (UnsupportedOperationException expected) {
            // fine
        }
    }

    @Test
    public void theDefaultCellsAndHeightAreOneConstantEach() {
        DockLayout layout = DockLayout.empty();
        assertEquals(DockLayout.DEFAULT_CELLS, layout.cells());
        assertEquals(DockLayout.DEFAULT_ROW_HEIGHT_DP, layout.rowHeightDp());
        assertEquals(10, DockLayout.DEFAULT_CELLS);
        assertEquals(44, DockLayout.DEFAULT_ROW_HEIGHT_DP);
        assertEquals(6, layout.withCells(6).cells());
        assertEquals(40, layout.withRowHeightDp(40).rowHeightDp());
    }
}
