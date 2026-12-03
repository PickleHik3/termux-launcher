package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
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
        for (String id : file.keySet()) assertTrue(id, id.startsWith("bar.terminal."));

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
}
