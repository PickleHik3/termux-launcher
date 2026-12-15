package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockRow;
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
            shipped.of(DockLayoutKind.TERMINAL).withSteady(true));
        assertTrue(sink.save(changed));
        assertNull(sink.lastRefusal());
        assertFalse(file.isEmpty());
    }

    @Test
    public void aRefusingStoreReturnsFalseAndSaysWhy() {
        DockLayoutSink sink = sink();
        // A button narrower than the least width is refused.
        DockRow thin = DockRow.of(DockRow.Show.ALWAYS, true, java.util.Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("esc")), 0, DockLayout.LEAST_WIDTH - 1)));
        DockLayouts bad = shipped.with(DockLayoutKind.TERMINAL, DockLayout.of(java.util.Collections.singletonList(thin)));
        assertFalse(sink.save(bad));
        assertNotNull(sink.lastRefusal());
        assertEquals("A button or block cannot be narrower.", sink.lastRefusal());
        assertTrue(file.isEmpty());
    }

    @Test
    public void liveFollowsAShippedLayoutThatChangesAfterAnEdit() {
        DockLayoutSink sink = sink();
        DockEditSession session = new DockEditSession(sink.live(), shipped, sink);
        assertNull(session.apply(DockEdit.setSteady(session.current(), DockLayoutKind.TERMINAL, true)));
        shippedNow = shipped.with(DockLayoutKind.HOME, shipped.of(DockLayoutKind.HOME).withSteady(true));
        store.refresh();
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(shippedNow.of(DockLayoutKind.HOME)), sink.live().of(DockLayoutKind.HOME));
        // Undo takes the session's own step back and keeps the Home the setting derived.
        assertNull(session.undo());
        assertEquals(0, session.changes());
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(shippedNow.of(DockLayoutKind.HOME)), sink.live().of(DockLayoutKind.HOME));
        assertEquals(shipped.of(DockLayoutKind.TERMINAL).steady(),
            sink.live().of(DockLayoutKind.TERMINAL).steady());
    }
}
