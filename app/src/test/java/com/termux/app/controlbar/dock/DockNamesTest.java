package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The one list of launcher action ids. */
public class DockNamesTest {

    @Test
    public void everyActionIdIsAnActionAndThePickerOffersIt() {
        List<String> ids = DockNames.INSTANCE.actionIds();
        assertFalse(ids.isEmpty());
        Set<String> offered = new HashSet<>();
        for (DockPickerCatalogue.Entry e : DockPickerCatalogue.entries(null, ids)) offered.add(e.id);
        for (String id : ids) {
            assertTrue(id, DockNames.INSTANCE.isAction(id));
            if (DockAct.isWord(id) && !com.termux.launcherctl.LauncherToolRegistry.isPaletteOnly(id)) assertTrue(id, offered.contains("action:" + id));
        }
    }

    @Test
    public void anOldActionIdIsStillAnAction() {
        assertTrue(DockNames.INSTANCE.isAction("window.float"));
        assertTrue(DockNames.INSTANCE.isAction("session.browser"));
        assertFalse(DockNames.INSTANCE.isAction("no.such_action"));
    }

    @Test
    public void aSearchFieldBlockIsAnUnknownName() {
        assertNull(DockBlock.ofId("search_field"));
    }
}
