package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.StatusRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Dock layouts' store: stored per layout over shipped ones, never blank, told once. */
public class DockLayoutStoreTest {

    private final Map<String, String> file = new LinkedHashMap<>();
    private int writes;
    private boolean statusInDock = true;
    private final List<DockLayouts> told = new ArrayList<>();

    private final DockLayoutStore.Storage storage = new DockLayoutStore.Storage() {
        @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
        @Override public void write(Map<String, String> lines) {
            writes++;
            file.clear();
            file.putAll(lines);
        }
    };

    private DockLayoutStore store() {
        DockLayoutStore store = new DockLayoutStore(storage,
            () -> DockLayoutDefaults.shipped(statusInDock, false, false), Runnable::run);
        store.addListener(told::add);
        return store;
    }

    private static DockLayout withSecondRow(DockLayout layout) {
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.add(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, false, DockTestKit.key("esc", 0),
            DockTestKit.key("tab", 1)));
        return layout.withRows(rows);
    }

    /** The Home layout a Dock edit saved before the format line: status Top, so no status blocks. */
    private DockLayoutStore storeOverLegacyHome(DockLayout home) {
        return storeOverLegacyHome(home, StatusPlacement.TOP);
    }

    private DockLayoutStore storeOverLegacyHome(DockLayout home, String place) {
        DockLayouts layouts = DockLayoutDefaults.shipped(false, false, false)
            .with(DockLayoutKind.HOME, home);
        Map<String, String> lines = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : DockLayoutText.format(layouts, DockNames.INSTANCE).entrySet()) {
            if (entry.getKey().startsWith("bar.home") || entry.getKey().startsWith("bar.button.")) {
                lines.put(entry.getKey(), entry.getValue());
            }
        }
        file.clear();
        file.putAll(lines);
        return new DockLayoutStore(storage, placed(place), Runnable::run);
    }

    private static DockShippedLayouts.Source placed(String place) {
        return new DockShippedLayouts.Source() {
            @Override public DockLayouts layouts() { return DockLayoutDefaults.shipped(false, false, false); }
            @Override public String statusPlace() { return place; }
        };
    }

    private static DockLayout sixCells(DockLayout layout) {
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(
            DockItem.block(DockBlock.PINNED_APPS, 0, 6))));
        rows.addAll(layout.rows().subList(layout.rows().size() - 1, layout.rows().size()));
        return DockLayout.of(rows).withCells(6);
    }

    @Test
    public void migratesSixCellHome() {
        DockLayout edited = sixCells(withSecondRow(DockLayoutDefaults.home(false, false, false)));
        assertEquals(6, edited.cells());
        DockLayoutStore store = storeOverLegacyHome(edited);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertFalse(DockLimits.check(store.current()).isProblem());
        assertEquals(DockLayoutDefaults.statusRow(6), home.rows().get(0));
        assertEquals(edited.rows(), home.rows().subList(1, home.rows().size()));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        DockLayout again = new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run)
            .current().of(DockLayoutKind.HOME);
        assertEquals(home, again);
    }

    @Test
    public void statusRowValidatesAtEveryAllowedCellCount() {
        for (int cells = DockLayout.MIN_CELLS; cells <= DockLayout.MAX_CELLS; cells++) {
            DockLayout home = DockLayout.of(Collections.singletonList(DockLayoutDefaults.statusRow(cells)))
                .withCells(cells);
            assertFalse("cells " + cells, DockLimits.check(
                DockLayoutDefaults.shipped(false, false, false).with(DockLayoutKind.HOME, home)).isProblem());
            assertEquals(1, DockLayoutDefaults.statusRow(cells).itemsOf(0).size());
        }
    }

    @Test
    public void preservesLegacyEmptyDock() {
        DockLayout empty = withSecondRow(DockLayoutDefaults.home(false, false, false));
        DockLayoutStore store = storeOverLegacyHome(empty, StatusPlacement.DOCK);
        assertFalse(holdsStatus(store.current().of(DockLayoutKind.HOME)));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        DockLayoutStore unknown = storeOverLegacyHome(empty, null);
        assertFalse(holdsStatus(unknown.current().of(DockLayoutKind.HOME)));
        assertNull(file.get(DockLayoutStore.FORMAT_KEY));
    }

    private static boolean holdsStatus(DockLayout home) {
        for (DockRow row : home.rows()) {
            for (DockItem item : row.itemsOf(0)) if (item.isBlock() && item.block().isStatus()) return true;
        }
        return false;
    }

    @Test
    public void unrelatedSavePreservesWaitingStatusRow() {
        // A legacy Home with every keyboard-down row taken: no room to give the status row back.
        List<DockRow> rows = new ArrayList<>();
        for (int i = 0; i < DockLimits.MAX_ROWS_KEYBOARD_DOWN; i++) {
            rows.add(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, false, DockTestKit.key("esc", 0)));
        }
        DockLayoutStore store = storeOverLegacyHome(DockLayout.of(rows));
        assertTrue(store.statusRowWaiting());
        DockLayout terminal = DockLayout.of(Collections.singletonList(
            DockTestKit.row(DockRow.Show.ALWAYS, false, DockTestKit.key("tab", 0))));
        assertNull(store.update(store.current().with(DockLayoutKind.TERMINAL, terminal)));
        // Still waiting, and unmarked: the next start tries to give the row back again.
        assertTrue(store.statusRowWaiting());
        assertNull(file.get(DockLayoutStore.FORMAT_KEY));
        assertTrue(new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run).statusRowWaiting());
        // Home taking a status block back ends the wait and marks the lines.
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        List<DockRow> fewer = new ArrayList<>(home.rows().subList(1, home.rows().size()));
        assertNull(store.update(store.current().with(DockLayoutKind.HOME,
            DockLayoutDefaults.withStatusRow(home.withRows(fewer)))));
        assertFalse(store.statusRowWaiting());
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
    }

    @Test
    public void legacyHomeEditUnderTopKeepsStatusRow() {
        DockLayout edited = withSecondRow(DockLayoutDefaults.home(false, false, false));
        DockLayoutStore store = storeOverLegacyHome(edited);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        // The three status items come back as the first row, at their shipped cells.
        assertEquals(DockLayoutDefaults.statusRow(home.cells()), home.rows().get(0));
        assertEquals(StatusRow.topItems(home), com.termux.app.controlbar.dock.StatusPieces.expandAll(home.rows().get(0).itemsOf(0)));
        assertEquals(3, StatusRow.topItems(home).size());
        // Every row and button the user had stays, in order.
        assertEquals(edited.rows(), home.rows().subList(1, home.rows().size()));
        // Switching to the Dock shows them: the Dock holds the row, nothing is stripped.
        assertSame(home, StatusRow.forDock(DockLayoutKind.HOME, home, StatusPlacement.DOCK));
        assertEquals(DockLayoutDefaults.statusRow(home.cells()),
            StatusRow.forDock(DockLayoutKind.HOME, home, StatusPlacement.DOCK).rows().get(0));
        // The step is done once: the file carries the format and a new store changes nothing.
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        int before = writes;
        assertEquals(home, new DockLayoutStore(storage,
            () -> DockLayoutDefaults.shipped(false, false, false), Runnable::run)
            .current().of(DockLayoutKind.HOME));
        assertEquals(before, writes);
    }

    @Test
    public void aNewFormatEmptyStatusRowStaysEmpty() {
        DockLayoutStore store = store();
        DockLayout apps = DockLayoutDefaults.home(false, false, false);
        assertNull(store.update(store.current().with(DockLayoutKind.HOME, withSecondRow(apps))));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        DockLayoutStore again = new DockLayoutStore(storage,
            () -> DockLayoutDefaults.shipped(true, false, false), Runnable::run);
        assertFalse(holdsStatus(again.current().of(DockLayoutKind.HOME)));
        assertEquals(Collections.<DockItem>emptyList(), StatusRow.topItems(again.current().of(DockLayoutKind.HOME)));
    }

    @Test
    public void nothingStoredWritesNoFormatLine() {
        DockLayoutStore store = store();
        assertNull(store.update(store.current()));
        assertTrue(file.isEmpty());
        assertFalse(store.stored());
    }

    @Test
    public void nothingStoredReadsShippedAndIsNotStored() {
        DockLayoutStore store = store();
        assertEquals(DockLayoutDefaults.shipped(true, false, false), store.current());
        assertFalse(store.stored());
        assertTrue(store.problems().isEmpty());
        assertTrue(file.isEmpty());
    }

    @Test
    public void storingTerminalDoesNotFreezeHome() {
        DockLayoutStore store = store();
        DockLayouts changed = store.current().with(DockLayoutKind.TERMINAL,
            withSecondRow(store.current().of(DockLayoutKind.TERMINAL)));
        assertNull(store.update(changed));
        assertTrue(store.stored());
        assertTrue(store.isStored(DockLayoutKind.TERMINAL));
        assertFalse(store.isStored(DockLayoutKind.HOME));
        assertFalse(store.isStored(DockLayoutKind.LINUX_APPS));
        assertEquals(2, store.current().of(DockLayoutKind.TERMINAL).rows().size());
        // Linux apps follows the stored Terminal.
        assertTrue(store.current().isLinked());
        assertEquals(2, store.current().of(DockLayoutKind.LINUX_APPS).rows().size());
        for (String id : file.keySet()) if (!id.equals(DockLayoutStore.FORMAT_KEY)) assertTrue(id, id.startsWith("bar.terminal."));

        // Home keeps deriving from the settings until it is stored itself.
        statusInDock = false;
        store.refresh();
        assertEquals(DockLayoutDefaults.home(false, false, false), store.current().of(DockLayoutKind.HOME));
        assertEquals(2, store.current().of(DockLayoutKind.TERMINAL).rows().size());
    }

    @Test
    public void aStoredLayoutSurvivesANewStoreOverTheSameFile() {
        DockLayoutStore first = store();
        first.update(first.current().with(DockLayoutKind.HOME,
            withSecondRow(first.current().of(DockLayoutKind.HOME))));
        DockLayoutStore second = store();
        assertEquals(first.current(), second.current());
        assertTrue(second.isStored(DockLayoutKind.HOME));
    }

    @Test
    public void aLayoutSetBackToShippedIsNoLongerStored() {
        DockLayoutStore store = store();
        DockLayouts shipped = store.current();
        store.update(shipped.with(DockLayoutKind.TERMINAL, withSecondRow(shipped.of(DockLayoutKind.TERMINAL))));
        assertNull(store.update(shipped));
        assertFalse(store.stored());
        assertTrue(file.isEmpty());
    }

    @Test
    public void aRefusedUpdateSavesNothingAndSaysWhy() {
        DockLayoutStore store = store();
        DockLayout tooMany = DockTestKit.rowsOf(DockLimits.MAX_ROWS_KEYBOARD_DOWN + 1, DockRow.Show.KEYBOARD_DOWN);
        String refused = store.update(store.current().with(DockLayoutKind.TERMINAL, tooMany));
        assertNotNull(refused);
        assertFalse(refused.isEmpty());
        assertEquals(0, writes);
        assertFalse(store.stored());
        assertEquals(DockLayoutDefaults.shipped(true, false, false), store.current());
    }

    @Test
    public void resetDropsOneLayoutsLinesAndKeepsTheOthers() {
        DockLayoutStore store = store();
        DockLayouts now = store.current();
        store.update(now.with(DockLayoutKind.HOME, withSecondRow(now.of(DockLayoutKind.HOME)))
            .with(DockLayoutKind.TERMINAL, withSecondRow(now.of(DockLayoutKind.TERMINAL))));
        store.reset(DockLayoutKind.TERMINAL);
        assertFalse(store.isStored(DockLayoutKind.TERMINAL));
        assertTrue(store.isStored(DockLayoutKind.HOME));
        assertEquals(DockLayoutDefaults.terminal(), store.current().of(DockLayoutKind.TERMINAL));
        store.reset(DockLayoutKind.HOME);
        assertFalse(store.stored());
    }

    @Test
    public void linuxAppsCanBeItsOwnAndGoBackToFollowing() {
        DockLayoutStore store = store();
        DockLayouts split = store.current().split();
        store.update(split.with(DockLayoutKind.LINUX_APPS, withSecondRow(split.of(DockLayoutKind.LINUX_APPS))));
        assertFalse(store.current().isLinked());
        assertTrue(store.isStored(DockLayoutKind.LINUX_APPS));
        assertEquals(1, store.current().of(DockLayoutKind.TERMINAL).rows().size());
        store.reset(DockLayoutKind.LINUX_APPS);
        assertTrue(store.current().isLinked());
    }

    @Test
    public void namedButtonsAreStoredWithTheLayoutsThatUseThem() {
        DockLayoutStore store = store();
        DockButton gs = DockButton.of(DockAct.text("git status", true)).withName("gs");
        DockLayouts withButton = store.current().withButton(gs);
        DockLayout terminal = withButton.of(DockLayoutKind.TERMINAL);
        List<DockRow> rows = new ArrayList<>(terminal.rows());
        rows.add(DockTestKit.row(DockRow.Show.ALWAYS, false, DockItem.button(gs, 0)));
        assertNull(store.update(withButton.with(DockLayoutKind.TERMINAL, terminal.withRows(rows))));
        assertTrue(store.isButtonStored("gs"));
        assertEquals(gs, store.current().buttons().get("gs"));
        assertEquals(gs, store.current().of(DockLayoutKind.TERMINAL).itemsOf(1, 0).get(0).button());
    }

    @Test
    public void storedLinesThatNoLongerReadNeverBlankTheDock() {
        file.put("bar.terminal.cells", "10");
        file.put("bar.terminal.row.1", "chip*2 not-a-thing . . . . . . .");
        file.put("bar.terminal.row.9", "esc");
        DockLayoutStore store = store();
        assertEquals(DockLayoutDefaults.shipped(true, false, false), store.current());
        assertFalse(store.problems().isEmpty());
        assertTrue(store.stored());
    }

    @Test
    public void garbageInTheFileIsNotACrash() {
        file.put("something", "else");
        file.put("bar.home.cells", "banana");
        DockLayoutStore store = store();
        assertNotNull(store.current());
        assertEquals(DockLayoutDefaults.home(true, false, false), store.current().of(DockLayoutKind.HOME));
        assertFalse(store.problems().isEmpty());
    }

    @Test
    public void listenersAreToldOncePerChangeAndNotForAnUnchangedOne() {
        DockLayoutStore store = store();
        DockLayouts now = store.current();
        DockLayouts changed = now.with(DockLayoutKind.TERMINAL, withSecondRow(now.of(DockLayoutKind.TERMINAL)));
        store.update(changed);
        assertEquals(1, told.size());
        assertEquals(store.current(), told.get(0));
        store.update(changed);
        assertEquals(1, told.size());
        store.refresh();
        assertEquals(1, told.size());
        statusInDock = false;
        store.refresh();
        assertEquals(2, told.size());
        store.reset(DockLayoutKind.TERMINAL);
        assertEquals(3, told.size());
        store.reset(DockLayoutKind.TERMINAL);
        assertEquals(3, told.size());
    }

    @Test
    public void aListenerThatThrowsDoesNotStopTheOthers() {
        DockLayoutStore store = store();
        store.addListener(layouts -> { throw new IllegalStateException("boom"); });
        DockLayouts now = store.current();
        store.update(now.with(DockLayoutKind.TERMINAL, withSecondRow(now.of(DockLayoutKind.TERMINAL))));
        assertEquals(1, told.size());
    }

    @Test
    public void removedListenersAreNotTold() {
        DockLayoutStore store = store();
        List<DockLayouts> other = new ArrayList<>();
        DockLayoutStore.Listener listener = other::add;
        store.addListener(listener);
        store.removeListener(listener);
        DockLayouts now = store.current();
        store.update(now.with(DockLayoutKind.HOME, withSecondRow(now.of(DockLayoutKind.HOME))));
        assertEquals(1, told.size());
        assertTrue(other.isEmpty());
    }

    @Test
    public void failedWriteLeavesLayoutUnchanged() {
        final boolean[] fail = {true};
        DockLayoutStore failing = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
            @Override public void write(Map<String, String> lines) {
                if (fail[0]) throw new RuntimeException("disk full");
                file.clear();
                file.putAll(lines);
            }
        }, () -> DockLayoutDefaults.shipped(statusInDock, false, false), Runnable::run);
        failing.addListener(told::add);
        DockLayouts before = failing.current();
        DockLayouts changed = before.with(DockLayoutKind.TERMINAL,
            withSecondRow(before.of(DockLayoutKind.TERMINAL)));
        assertNotNull(failing.update(changed));
        assertEquals(before, failing.current());
        assertFalse(failing.stored());
        assertTrue(file.isEmpty());
        assertTrue(told.isEmpty());
        fail[0] = false;
        assertNull(failing.update(changed));
        assertEquals(changed, failing.current());
    }

    @Test
    public void prefsStorageNeverCommitsAndAThrowingStorageStillRefuses() {
        FakePrefs prefs = new FakePrefs();
        DockLayoutStore store = new DockLayoutStore(new DockLayoutStore.PrefsStorage(prefs),
            () -> DockLayoutDefaults.shipped(statusInDock, false, false), Runnable::run);
        DockLayouts before = store.current();
        DockLayouts changed = before.with(DockLayoutKind.TERMINAL,
            withSecondRow(before.of(DockLayoutKind.TERMINAL)));
        // The editor fails the test on commit(): a write blocks no thread, the main one included.
        assertNull(store.update(changed));
        assertEquals(changed, store.current());
        assertFalse(prefs.values.isEmpty());
        assertEquals(changed, new DockLayoutStore(new DockLayoutStore.PrefsStorage(prefs),
            () -> DockLayoutDefaults.shipped(statusInDock, false, false), Runnable::run).current());

        DockLayoutStore throwing = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(); }
            @Override public void write(Map<String, String> lines) { throw new IllegalStateException("disk full"); }
        }, () -> DockLayoutDefaults.shipped(statusInDock, false, false), Runnable::run);
        throwing.addListener(told::add);
        assertNotNull(throwing.update(changed));
        assertEquals(before, throwing.current());
        assertFalse(throwing.stored());
        assertTrue(told.isEmpty());
    }

    /** SharedPreferences in memory whose editor fails the test when {@code commit()} is called. */
    private static final class FakePrefs implements android.content.SharedPreferences {
        final Map<String, Object> values = new LinkedHashMap<>();

        @Override public Map<String, ?> getAll() { return new LinkedHashMap<>(values); }
        @Override public String getString(String key, String fallback) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : fallback;
        }
        @Override public java.util.Set<String> getStringSet(String key, java.util.Set<String> fallback) { return fallback; }
        @Override public int getInt(String key, int fallback) { return fallback; }
        @Override public long getLong(String key, long fallback) { return fallback; }
        @Override public float getFloat(String key, float fallback) { return fallback; }
        @Override public boolean getBoolean(String key, boolean fallback) { return fallback; }
        @Override public boolean contains(String key) { return values.containsKey(key); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { }

        @Override
        public Editor edit() {
            return new Editor() {
                final Map<String, Object> put = new LinkedHashMap<>();
                boolean clear;

                @Override public Editor putString(String key, String value) { put.put(key, value); return this; }
                @Override public Editor putStringSet(String key, java.util.Set<String> value) { put.put(key, value); return this; }
                @Override public Editor putInt(String key, int value) { put.put(key, value); return this; }
                @Override public Editor putLong(String key, long value) { put.put(key, value); return this; }
                @Override public Editor putFloat(String key, float value) { put.put(key, value); return this; }
                @Override public Editor putBoolean(String key, boolean value) { put.put(key, value); return this; }
                @Override public Editor remove(String key) { put.put(key, null); return this; }
                @Override public Editor clear() { clear = true; return this; }

                @Override
                public boolean commit() {
                    throw new AssertionError("commit() writes on the calling thread; the store uses apply()");
                }

                @Override
                public void apply() {
                    if (clear) values.clear();
                    for (Map.Entry<String, Object> entry : put.entrySet()) {
                        if (entry.getValue() == null) values.remove(entry.getKey());
                        else values.put(entry.getKey(), entry.getValue());
                    }
                }
            };
        }
    }
}
