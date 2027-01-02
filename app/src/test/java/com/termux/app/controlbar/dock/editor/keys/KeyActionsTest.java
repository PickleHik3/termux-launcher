package com.termux.app.controlbar.dock.editor.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockLayoutKind;

import org.junit.Test;

import juloo.keyboard2.KeyValue;

/** Every Dock button a key can hold becomes the keyboard's own key for it, never typed text. */
public class KeyActionsTest {

    @Test
    public void everyKeyTheTableOffersIsAKeyOfTheKeyboard() {
        int keys = 0;
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.table(null, DockLayoutKind.TERMINAL)) {
            if (entry.button == null) continue;
            DockAct tap = entry.button.tap();
            String name = KeyActions.keyNameOf(tap);
            if (name == null) continue;
            KeyValue value = KeyValue.getKeyByName(name);
            assertNotNull(entry.id, value);
            if (tap.kind() == DockAct.Kind.ACTION) {
                assertEquals(entry.id, KeyValue.Kind.Launcher_tool, value.getKind());
                assertEquals(entry.id, tap.value(), KeyActions.actionOf(value).value());
            } else if (name.length() > 1) {
                // A named key, not the letters of its name typed out.
                assertNotEquals(entry.id, KeyValue.Kind.String, value.getKind());
                keys++;
            }
        }
        assertTrue("the table offers keys", keys > 20);
    }

    /** The window menu opens over its Dock button; from a key it would have nowhere to open. */
    @Test
    public void aKeyIsNotOfferedTheWindowMenu() {
        assertNull(KeyActions.keyNameOf(DockAct.action("window_menu")));
    }
}
