package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/** The adapter from the editing session to the store. */
public class DockLayoutSinkTest {

    private final Map<String, String> file = new LinkedHashMap<>();
    private final DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);

    private DockLayouts shippedNow = shipped;
    private DockLayoutStore store;

    private DockLayoutSink sink() {
        DockLayoutStore.Storage storage = new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
            @Override public void write(@NonNull Map<String, String> lines) {
                file.clear();
                file.putAll(lines);
            }
        };
        store = new DockLayoutStore(storage, () -> shippedNow, Runnable::run);
        return new DockLayoutSink(store);
    }

    @Test
    public void aSavedStepReturnsTrueAndStoresIt() {
        DockLayoutSink sink = sink();
        DockLayouts changed = shipped.with(DockLayoutKind.TERMINAL,
            shipped.of(DockLayoutKind.TERMINAL).withRowHeightDp(50));
        assertTrue(sink.save(changed));
        assertNull(sink.lastRefusal());
        assertFalse(file.isEmpty());
    }

    @Test
    public void aRefusingStoreReturnsFalseAndSaysWhy() {
        DockLayoutSink sink = sink();
        DockLayouts bad = shipped.with(DockLayoutKind.TERMINAL, shipped.of(DockLayoutKind.TERMINAL).withCells(99));
        assertFalse(sink.save(bad));
        assertNotNull(sink.lastRefusal());
        assertEquals("The cells across must be from 6 to 12.", sink.lastRefusal());
        assertTrue(file.isEmpty());
    }

    @Test
    public void liveFollowsAShippedLayoutThatChangesAfterAnEdit() {
        DockLayoutSink sink = sink();
        DockEditSession session = new DockEditSession(sink.live(), shipped, sink);
        assertNull(session.apply(DockEdit.setRowHeight(session.current(), DockLayoutKind.TERMINAL, 50)));
        shippedNow = shipped.with(DockLayoutKind.HOME, shipped.of(DockLayoutKind.HOME).withRowHeightDp(52));
        store.refresh();
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(shippedNow.of(DockLayoutKind.HOME)), sink.live().of(DockLayoutKind.HOME));
        // Undo takes the session's own step back and keeps the Home the setting derived.
        assertNull(session.undo());
        assertEquals(0, session.changes());
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(shippedNow.of(DockLayoutKind.HOME)), sink.live().of(DockLayoutKind.HOME));
        assertEquals(shipped.of(DockLayoutKind.TERMINAL).rowHeightDp(),
            sink.live().of(DockLayoutKind.TERMINAL).rowHeightDp());
    }
}
