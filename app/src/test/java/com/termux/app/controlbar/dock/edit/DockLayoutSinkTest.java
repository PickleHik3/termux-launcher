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

    private DockLayoutSink sink() {
        DockLayoutStore.Storage storage = new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
            @Override public void write(@NonNull Map<String, String> lines) {
                file.clear();
                file.putAll(lines);
            }
        };
        return new DockLayoutSink(new DockLayoutStore(storage, () -> shipped, Runnable::run));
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
}
