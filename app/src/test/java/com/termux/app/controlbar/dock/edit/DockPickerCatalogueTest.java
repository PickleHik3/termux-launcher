package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;

import org.junit.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Add button sheet's data. */
public class DockPickerCatalogueTest {

    private static List<DockPickerCatalogue.Entry> of(DockPickerCatalogue.Group group, DockLayout layout) {
        List<DockPickerCatalogue.Entry> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.entries(layout)) if (entry.group == group) out.add(entry);
        return out;
    }

    private static boolean has(List<DockPickerCatalogue.Entry> entries, String id) {
        for (DockPickerCatalogue.Entry entry : entries) if (entry.id.equals(id)) return true;
        return false;
    }

    @Test
    public void groupsComeInOrder() {
        List<DockPickerCatalogue.Group> seen = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.entries(DockLayout.empty())) {
            if (seen.isEmpty() || seen.get(seen.size() - 1) != entry.group) seen.add(entry.group);
        }
        assertEquals(java.util.Arrays.asList(DockPickerCatalogue.Group.KEYS, DockPickerCatalogue.Group.MODIFIERS,
            DockPickerCatalogue.Group.ACTIONS, DockPickerCatalogue.Group.BLOCKS, DockPickerCatalogue.Group.CUSTOM), seen);
    }

    @Test
    public void keysHoldTheCommonTerminalKeys() {
        List<DockPickerCatalogue.Entry> keys = of(DockPickerCatalogue.Group.KEYS, DockLayout.empty());
        for (String name : new String[]{"esc", "tab", "up", "down", "left", "right", "home", "end", "pgup", "pgdn",
            "enter", "bksp", "del", "ins", "f1", "f12", "/", "-", "|", "~"}) {
            assertTrue(name, has(keys, "key:" + name));
        }
        for (DockPickerCatalogue.Entry entry : keys) {
            assertEquals(DockAct.Kind.KEY, entry.button.tap().kind());
            assertTrue(entry.id, entry.button.tap().isValid());
        }
    }

    @Test
    public void modifiersAreTheFourModifiers() {
        List<DockPickerCatalogue.Entry> modifiers = of(DockPickerCatalogue.Group.MODIFIERS, DockLayout.empty());
        assertEquals(4, modifiers.size());
        for (DockPickerCatalogue.Entry entry : modifiers) assertEquals(DockAct.Kind.MODIFIER, entry.button.tap().kind());
    }

    @Test
    public void actionsHoldEveryToolActionPasteAndScroll() {
        List<DockPickerCatalogue.Entry> actions = of(DockPickerCatalogue.Group.ACTIONS, DockLayout.empty());
        for (String id : DockAct.TOOL_ACTIONS) assertTrue(id, has(actions, "action:" + id));
        assertTrue(has(actions, "action:keyboard"));
        assertTrue(has(actions, "key:paste"));
        assertTrue(has(actions, "key:scroll"));
    }

    @Test
    public void blocksAreOnlyThoseNotAlreadyPlaced() {
        List<DockPickerCatalogue.Entry> all = of(DockPickerCatalogue.Group.BLOCKS, DockLayout.empty());
        // Status as one item on Home, no separate pieces and no A–Z strip (the Apps row's option).
        assertEquals(java.util.Arrays.asList("block:apps", "block:status"), blockIds(all));
        DockLayout home = DockLayoutDefaults.home(true, false, true);
        Set<String> offered = new HashSet<>();
        for (DockPickerCatalogue.Entry entry : of(DockPickerCatalogue.Group.BLOCKS, home)) offered.add(entry.id);
        assertFalse(offered.contains("block:apps"));
        assertFalse(offered.contains("block:az"));
        assertFalse(offered.contains("block:chip"));
        assertFalse(offered.contains("block:marks"));
        assertFalse(offered.contains("block:readings"));
        assertFalse(offered.contains("block:status"));
        assertEquals(0, offered.size());
        // Null reads as an empty layout.
        assertEquals(2, of(DockPickerCatalogue.Group.BLOCKS, null).size());
    }

    @Test
    public void aBlockRemovedEarlierCanBeAddedBack() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        DockLayoutKind home = DockLayoutKind.HOME;
        DockEdit.Result removed = DockEdit.remove(shipped, home, DockEdit.Spot.of(0, 0, 0));
        assertTrue(removed.message(), removed.isOk());
        DockLayout layout = removed.layouts().of(home);
        assertTrue(has(of(DockPickerCatalogue.Group.BLOCKS, layout), "block:status"));
    }

    @Test
    public void theTwoFormsOpenAForm() {
        List<DockPickerCatalogue.Entry> custom = of(DockPickerCatalogue.Group.CUSTOM, DockLayout.empty());
        assertEquals(2, custom.size());
        assertEquals(DockPickerCatalogue.FORM_TEXT, custom.get(0).id);
        assertEquals(DockPickerCatalogue.FORM_APP, custom.get(1).id);
        for (DockPickerCatalogue.Entry entry : custom) {
            assertTrue(entry.opensForm());
            assertNull(entry.button);
            assertNull(entry.block);
        }
    }

    @Test
    public void idsAreUniqueAndEveryButtonEntryAddsCleanly() {
        Set<String> ids = new HashSet<>();
        DockLayouts layouts = DockLayouts.linked(DockLayout.empty(), DockLayoutDefaults.terminal());
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.entries(layouts.of(DockLayoutKind.TERMINAL))) {
            assertTrue("duplicate " + entry.id, ids.add(entry.id));
            if (entry.button == null) continue;
            DockLayouts withRow = DockEdit.addRow(layouts, DockLayoutKind.TERMINAL, 0, com.termux.app.controlbar.dock.DockRow.Show.TYPING).layouts();
            assertNotNull(withRow);
            DockEdit.Result result = DockEdit.add(withRow, DockLayoutKind.TERMINAL, 1, 0, entry.button);
            assertTrue(entry.id + ": " + result.message(), result.isOk());
            assertFalse(DockLimits.check(result.layouts()).isProblem());
        }
        assertTrue(EnumSet.allOf(DockPickerCatalogue.Group.class).size() == 6);
    }

    @Test
    public void noRootRestartIsOffered() {
        List<String> ids = java.util.Arrays.asList("device.restart", "device.restart_recovery",
            "device.restart_bootloader", "wall.go", "wall.widgets");
        List<DockPickerCatalogue.Entry> all = DockPickerCatalogue.entries(null, ids);
        for (DockPickerCatalogue.Entry entry : all) {
            assertFalse(entry.id, entry.id.startsWith("action:device."));
        }
        assertTrue(has(all, "action:wall.go"));
    }

    @Test
    public void offersTextFieldAndNonBarActions() {
        List<DockPickerCatalogue.Entry> plain = DockPickerCatalogue.entries(null);
        assertTrue(has(plain, "field"));
        for (DockPickerCatalogue.Entry entry : plain) {
            if (entry.id.equals("field")) {
                assertEquals(DockPickerCatalogue.Group.ACTIONS, entry.group);
                assertEquals(DockAct.textField(), entry.button.tap());
            }
        }
        List<String> ids = java.util.Arrays.asList("wall.go", DockAct.TOOL_ACTIONS.get(0), "wall.go");
        List<DockPickerCatalogue.Entry> all = DockPickerCatalogue.entries(null, ids);
        assertTrue(has(all, "action:wall.go"));
        int count = 0;
        for (DockPickerCatalogue.Entry entry : all) if (entry.id.equals("action:wall.go")) count++;
        assertEquals(1, count);
        count = 0;
        for (DockPickerCatalogue.Entry entry : all) if (entry.id.equals("action:" + DockAct.TOOL_ACTIONS.get(0))) count++;
        assertEquals(1, count);
    }

    private static List<String> blockIds(List<DockPickerCatalogue.Entry> entries) {
        List<String> ids = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) if (entry.group == DockPickerCatalogue.Group.BLOCKS) ids.add(entry.id);
        return ids;
    }

    @Test
    public void statusBlocksAreOfferedOnlyWhileTheDockHoldsTheRow() {
        DockLayout empty = DockLayout.empty();
        List<String> inDock = blockIds(DockPickerCatalogue.entries(empty, null, DockLayoutKind.HOME, "dock"));
        assertTrue(inDock.contains("block:status"));
        assertFalse(inDock.contains("block:chip"));
        assertFalse(inDock.contains("block:marks"));
        assertFalse(inDock.contains("block:readings"));
        for (String place : new String[] {"top", "hidden"}) {
            List<String> ids = blockIds(DockPickerCatalogue.entries(empty, null, DockLayoutKind.HOME, place));
            assertFalse(place, ids.contains("block:chip"));
            assertFalse(place, ids.contains("block:marks"));
            assertFalse(place, ids.contains("block:readings"));
            assertFalse(place, ids.contains("block:status"));
            assertTrue(place, ids.contains("block:apps"));
            assertFalse(place, ids.contains("block:az"));
        }
    }

    @Test
    public void theOlderOverloadsStayInTheDock() {
        assertEquals(DockPickerCatalogue.entries(DockLayout.empty()).size(),
            DockPickerCatalogue.entries(DockLayout.empty(), null, DockLayoutKind.HOME, "dock").size());
    }

    /** A Workspace's place chip is its own, so it is offered under every place while it is unplaced. */
    @Test
    public void aWorkspacesPlaceChipIsOfferedUnderEveryPlace() {
        DockLayout placed = DockLayoutDefaults.shipped(true, false, false).of(DockLayoutKind.TERMINAL);
        DockLayout unplaced = DockLayout.empty();
        for (DockLayoutKind kind : new DockLayoutKind[] {DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS}) {
            for (String place : new String[] {"dock", "top", "hidden"}) {
                assertTrue(kind + " " + place, blockIds(
                    DockPickerCatalogue.entries(unplaced, null, kind, place)).contains("block:chip"));
                assertFalse(kind + " " + place, blockIds(
                    DockPickerCatalogue.entries(placed, null, kind, place)).contains("block:chip"));
            }
        }
        // Home's chip is a status item: not offered once status stands elsewhere.
        assertFalse(blockIds(DockPickerCatalogue.entries(unplaced, null, DockLayoutKind.HOME, "top"))
            .contains("block:chip"));
    }

    @Test
    public void workspaceDoesNotOfferInactiveReadings() {
        // The status row is Home's: its marks and readings are offered only to the bar holding it,
        // never to a Workspace's Dock; the Workspace chip is offered under every place.
        for (DockLayoutKind kind : new DockLayoutKind[] {DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS}) {
            for (String place : new String[] {"top", "hidden", "dock"}) {
                List<String> ids = blockIds(DockPickerCatalogue.entries(DockLayout.empty(), null, kind, place));
                assertFalse(kind + " " + place, ids.contains("block:readings"));
                assertFalse(kind + " " + place, ids.contains("block:marks"));
                assertTrue(kind + " " + place, ids.contains("block:chip"));
            }
        }
    }

    @Test
    public void theStatusBarsOwnListHoldsTheStatusBlocksItDoesNotDraw() {
        List<String> all = blockIds(DockPickerCatalogue.statusBarEntries(null));
        assertEquals(java.util.Collections.<String>emptyList(), all);
        DockLayout partial = DockLayout.of(java.util.Collections.singletonList(
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN, true,
                java.util.Collections.singletonList(
                    com.termux.app.controlbar.dock.DockItem.block(DockBlock.PLACE, 0, 2)))));
        // Loose pieces with no Status offer the missing pieces; a row holding none offers Status.
        assertEquals(java.util.Arrays.asList("block:marks", "block:readings"),
            blockIds(DockPickerCatalogue.statusBarEntries(partial)));
        assertEquals(java.util.Collections.singletonList("block:status"),
            blockIds(DockPickerCatalogue.statusBarEntries(DockLayout.empty())));
    }

    @Test
    public void aToolTheTableInForceRetiresIsNotOffered() {
        List<String> tools = java.util.Arrays.asList("window.new_left", "window.new_bay");
        com.termux.launcherctl.LauncherToolRegistry.setTerlDesktop(true);
        try {
            List<DockPickerCatalogue.Entry> entries =
                DockPickerCatalogue.entries(null, tools, DockLayoutKind.HOME, null);
            assertTrue(has(entries, "action:window.new_bay"));
            assertFalse("retired under Terl", has(entries, "action:window.new_left"));
        } finally {
            com.termux.launcherctl.LauncherToolRegistry.setTerlDesktop(false);
        }
        assertTrue("listed off Terl",
            has(DockPickerCatalogue.entries(null, tools, DockLayoutKind.HOME, null), "action:window.new_left"));
    }
}
