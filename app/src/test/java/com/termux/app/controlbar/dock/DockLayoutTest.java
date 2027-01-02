package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.items;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static com.termux.app.controlbar.dock.DockTestKit.row;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Dock layout model: kinds, buttons, rows, pages and what shows when. */
public class DockLayoutTest {

    @Test
    public void theLayoutFollowsThePaneInFront() {
        assertEquals(DockLayoutKind.HOME, DockLayoutKind.of(true, false, false));
        assertEquals(DockLayoutKind.HOME, DockLayoutKind.of(true, false, true));
        assertEquals(DockLayoutKind.TERMINAL, DockLayoutKind.of(false, false, false));
        assertEquals(DockLayoutKind.LINUX_APPS, DockLayoutKind.of(false, false, true));
        assertEquals(DockLayoutKind.ASSISTANT, DockLayoutKind.of(true, true, false));
        assertEquals("a Workspace covers it", DockLayoutKind.TERMINAL, DockLayoutKind.of(false, true, false));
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
    public void aRowOfOnlyTheAzBlockIsTheStrip() {
        assertTrue(always(block(DockBlock.AZ, 0, 10)).holdsOnlyAz());
        assertFalse(always(block(DockBlock.AZ, 0, 5), key("a", 5)).holdsOnlyAz());
        assertFalse(always(block(DockBlock.PINNED_APPS, 0, 10)).holdsOnlyAz());
        assertFalse(always(block(DockBlock.AZ, 0, 10)).withPage(1, items(key("a", 0))).holdsOnlyAz());
    }
}
