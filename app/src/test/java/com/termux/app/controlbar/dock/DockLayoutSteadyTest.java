package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** A steady layout: the Dock keeps its keyboard-down rows while a keyboard is up. */
public class DockLayoutSteadyTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static DockRow row(DockRow.Show show, String key) {
        return DockRow.of(show, false, Collections.singletonList(DockItem.button(DockButton.of(DockAct.key(key)), 0, C)));
    }

    private static DockLayout layout() {
        return DockLayout.of(Arrays.asList(row(DockRow.Show.ALWAYS, "a"), row(DockRow.Show.KEYBOARD_DOWN, "b"),
            row(DockRow.Show.TYPING, "c")));
    }

    @Test
    public void aLayoutThatFollowsTheKeyboardIsItselfAtRest() {
        DockLayout layout = layout();
        assertFalse(layout.steady());
        assertSame(layout, layout.atRest());
    }

    @Test
    public void steadyTheKeyboardDownRowsStandInBothStates() {
        DockLayout rest = layout().withSteady(true).atRest();
        assertEquals(rest.rowsShown(false), rest.rowsShown(true));
        assertEquals(2, rest.rowsShown(true).size());
        for (DockRow row : rest.rows()) assertFalse("a typing row stays hidden", row.show() == DockRow.Show.TYPING);
    }

    @Test
    public void steadyIsWrittenAndReadBack() {
        DockLayouts layouts = DockLayouts.linked(DockLayout.empty(), layout().withSteady(true));
        Map<String, String> lines = DockLayoutText.format(layouts);
        assertEquals("steady", lines.get("bar.terminal.keyboard"));
        // An empty Dock that follows the keyboard says so, so it reads back empty rather than missing.
        assertEquals("follows", lines.get("bar.home.keyboard"));
        DockLayoutText.Result back = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        assertTrue(back.problems().toString(), back.ok());
        assertTrue(back.layouts().of(DockLayoutKind.TERMINAL).steady());
        assertFalse(back.layouts().of(DockLayoutKind.HOME).steady());
    }
}
