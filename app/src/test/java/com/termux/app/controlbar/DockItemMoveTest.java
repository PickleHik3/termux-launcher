package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** A button carried along the live Dock: what is shown under the finger, and which stored row it changes. */
public class DockItemMoveTest {

    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    private static DockRow row(DockRow.Show show, DockItem... items) {
        return DockRow.of(show, false, Arrays.asList(items));
    }

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    /** A steady Dock whose typing row, stored first, is not shown: the row on screen is stored second. */
    private static DockLayouts steady() {
        DockLayout terminal = DockLayout.of(Arrays.asList(row(DockRow.Show.TYPING, key("esc", 0)),
            row(DockRow.Show.KEYBOARD_DOWN, key("a", 0), key("b", 1), key("c", 2)))).withSteady(true);
        return DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()), terminal);
    }

    private static Item item(int first) {
        return new Item(DockEdit.Spot.of(0, 0, first * C), new Box(first * 40, 100, (first + 1) * 40, 150), C);
    }

    private static final Geometry ON_SCREEN = new Geometry(new Box(0, 100, 400, 150), Collections.singletonList(
        new Row(0, new Box(0, 100, 400, 150), 0, 1, Arrays.asList(item(0), item(1), item(2)))));

    @Test
    public void theRestPartOnScreenAndTheStoredRowChanges() {
        DockLayouts stored = steady();
        DockItemMove move = DockItemMove.lift(stored, T, stored.of(T).atRest(), ON_SCREEN, item(0), 20);
        assertNotNull(move);
        assertTrue(move.to(100, 120));
        DockRow shown = move.shown().rows().get(1);
        assertEquals("b and c went to its room, it is under the finger", Arrays.asList(key("b", 0), key("c", 1)),
            shown.pages().get(0));
        assertEquals(Arrays.asList(key("b", 0), key("c", 1), key("a", 2)),
            move.result().layouts().of(T).rows().get(1).pages().get(0));
        assertEquals(stored.of(T).rows().get(0), move.result().layouts().of(T).rows().get(0));
    }

    @Test
    public void aLinkedDisplayDockChangesTerminals() {
        DockLayouts stored = steady();
        DockLayoutKind linked = DockLayoutKind.LINUX_APPS;
        DockItemMove move = DockItemMove.lift(stored, linked, stored.of(linked).atRest(), ON_SCREEN, item(0), 20);
        move.to(100, 120);
        assertTrue(move.result().message(), move.result().isOk());
        assertEquals(Arrays.asList(key("b", 0), key("c", 1), key("a", 2)),
            move.result().layouts().of(linked).rows().get(1).pages().get(0));
        assertTrue(move.result().layouts().isLinked());
    }

    @Test
    public void offTheDockItGoesBack() {
        DockLayouts stored = steady();
        DockItemMove move = DockItemMove.lift(stored, T, stored.of(T).atRest(), ON_SCREEN, item(0), 20);
        move.to(100, 120);
        assertTrue(move.to(100, 20));
        assertNull(move.result());
        assertEquals(Arrays.asList(key("b", 1), key("c", 2)), move.shown().rows().get(1).pages().get(0));
    }

    @Test
    public void aDockShownOtherThanItIsStoredMovesNothing() {
        DockLayouts stored = steady();
        DockLayout other = DockLayout.of(Collections.singletonList(row(DockRow.Show.ALWAYS, key("a", 0))));
        assertNull(DockItemMove.lift(stored, T, other, ON_SCREEN, item(0), 20));
    }
}
