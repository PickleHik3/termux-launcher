package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;


import org.junit.Test;

import java.util.List;

/** The one list of launcher action ids. */
public class DockNamesTest {

    @Test
    public void everyActionIdIsAnAction() {
        List<String> ids = DockNames.INSTANCE.actionIds();
        assertFalse(ids.isEmpty());
        for (String id : ids) assertTrue(id, DockNames.INSTANCE.isAction(id));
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
