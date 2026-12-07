package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DockQuickAddTest {

    private static List<String> ids(List<DockPickerCatalogue.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) out.add(entry.id);
        return out;
    }

    private static List<DockPickerCatalogue.Entry> top(DockLayout editing, DockLayoutKind kind, String place) {
        return DockPickerCatalogue.onPage(DockPickerCatalogue.quick(editing, null, kind, place),
            DockPickerCatalogue.Page.TOP);
    }

    @Test
    public void theFirstListIsShort() {
        DockLayout empty = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.<DockItem>emptyList())));
        assertEquals(Arrays.asList("block:apps", "action:drawer", "action:search", "block:status",
                DockPickerCatalogue.PAGE_KEYS, DockPickerCatalogue.FORM_MACRO, DockPickerCatalogue.PAGE_CUSTOM),
            ids(top(empty, DockLayoutKind.HOME, StatusPlacement.DOCK)));
    }

    @Test
    public void whatIsPlacedOrHeldElsewhereIsLeftOut() {
        // The shipped Home holds the apps row and Status.
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        assertEquals(Arrays.asList("action:drawer", "action:search", DockPickerCatalogue.PAGE_KEYS,
            DockPickerCatalogue.FORM_MACRO, DockPickerCatalogue.PAGE_CUSTOM),
            ids(top(home, DockLayoutKind.HOME, StatusPlacement.DOCK)));
        // Status on top: the Dock is not offered it.
        DockLayout bare = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Collections.<DockItem>emptyList())));
        assertFalse(ids(top(bare, DockLayoutKind.HOME, StatusPlacement.TOP)).contains("block:status"));
        // A Workspace's Status is its own chip.
        assertTrue(ids(top(bare, DockLayoutKind.TERMINAL, StatusPlacement.DOCK)).contains("block:chip"));
    }

    @Test
    public void extraKeysHoldKeysModifiersAndActionsAndCustomItsTwoForms() {
        List<DockPickerCatalogue.Entry> all = DockPickerCatalogue.quick(null, null, DockLayoutKind.HOME, StatusPlacement.DOCK);
        List<DockPickerCatalogue.Entry> keys = DockPickerCatalogue.onPage(all, DockPickerCatalogue.Page.KEYS);
        assertTrue(ids(keys).contains("key:esc"));
        assertTrue(ids(keys).contains("mod:ctrl"));
        assertFalse("not repeated", ids(keys).contains("action:drawer"));
        for (DockPickerCatalogue.Entry entry : keys) {
            assertTrue(entry.group == DockPickerCatalogue.Group.KEYS || entry.group == DockPickerCatalogue.Group.MODIFIERS
                || entry.group == DockPickerCatalogue.Group.ACTIONS);
        }
        assertEquals(Arrays.asList(DockPickerCatalogue.FORM_TEXT, DockPickerCatalogue.FORM_APP),
            ids(DockPickerCatalogue.onPage(all, DockPickerCatalogue.Page.CUSTOM)));
        // No block is offered beyond the short list: the A–Z strip is the Apps row's option.
        for (DockPickerCatalogue.Entry entry : all) {
            assertTrue(entry.block == null || entry.block == DockBlock.PINNED_APPS || entry.block == DockBlock.STATUS);
        }
    }

    @Test
    public void theDoorsOpenTheirPagesAndMacroIsAForm() {
        List<DockPickerCatalogue.Entry> top = top(null, DockLayoutKind.HOME, StatusPlacement.DOCK);
        for (DockPickerCatalogue.Entry entry : top) {
            if (entry.id.equals(DockPickerCatalogue.PAGE_KEYS)) assertEquals(DockPickerCatalogue.Page.KEYS, entry.opens());
            else if (entry.id.equals(DockPickerCatalogue.PAGE_CUSTOM)) assertEquals(DockPickerCatalogue.Page.CUSTOM, entry.opens());
            else assertNull(entry.opens());
            assertEquals(entry.id.equals(DockPickerCatalogue.FORM_MACRO), entry.opensForm());
        }
    }

    @Test
    public void theAppsRowsAzOptionPutsTheStripRightUnderIt() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        DockLayouts layouts = DockLayouts.linked(home, DockLayoutDefaults.terminal());
        int apps = 1;
        assertFalse(DockEdit.hasAzStrip(home, apps));
        DockEdit.Result on = DockEdit.setAzStrip(layouts, DockLayoutKind.HOME, apps, true);
        assertTrue(on.message(), on.isOk());
        DockLayout withStrip = on.layouts().of(DockLayoutKind.HOME);
        assertTrue(DockEdit.hasAzStrip(withStrip, apps));
        DockEdit.Result off = DockEdit.setAzStrip(on.layouts(), DockLayoutKind.HOME, apps, false);
        assertTrue(off.isOk());
        assertEquals(home, off.layouts().of(DockLayoutKind.HOME));
        // Only the row holding the apps has the option.
        assertFalse(DockEdit.setAzStrip(layouts, DockLayoutKind.HOME, 0, true).isOk());
    }
}
