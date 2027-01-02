package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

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

    /** A valued button carries its value as the tool key's argument; strict reading keeps it. */
    @Test
    public void aValuedActionReadsBackStrictly() {
        assertTrue(DockNames.INSTANCE.isAction("keyboard.set_form:form=split"));
        assertTrue(DockNames.INSTANCE.isAction("keyboard.select_layout:layout=main"));
        assertFalse(DockNames.INSTANCE.isAction("no.such_action:form=split"));
        assertFalse("the tool key's own prefix is no action", DockNames.INSTANCE.isAction("tool:drawer"));
        DockLayouts layouts = DockLayouts.linked(DockLayout.empty(), DockLayoutDefaults.terminal());
        DockLayouts withRow = com.termux.app.controlbar.dock.edit.DockEdit.addRow(layouts, DockLayoutKind.TERMINAL, 0,
            DockRow.Show.TYPING).layouts();
        com.termux.app.controlbar.dock.edit.DockEdit.Result placed = com.termux.app.controlbar.dock.edit.DockEdit.add(
            withRow, DockLayoutKind.TERMINAL, 1, 0, DockButton.of(DockAct.action("keyboard.set_form:form=split")));
        assertTrue(placed.message(), placed.isOk());
        DockLayoutText.Result back = DockLayoutText.parse(DockLayoutText.format(placed.layouts()), null,
            DockNames.INSTANCE);
        assertTrue(back.problems().toString(), back.ok());
        assertEquals(placed.layouts(), back.layouts());
    }
}
