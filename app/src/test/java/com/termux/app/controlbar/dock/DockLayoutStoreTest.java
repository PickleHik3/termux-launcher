package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.termux.app.controlbar.StatusPlacement;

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

    /** The layouts as the store holds them: Home with its top row, empty here, as its last row. */
    private static DockLayouts held(DockLayouts layouts) {
        return StatusItems.withTopRows(layouts);
    }

    /** The Dock's own rows of {@code layout}: every row but the top row, which stands over the page. */
    private static int dockRows(DockLayout layout) {
        int n = 0;
        for (DockRow row : layout.rows()) if (!row.isTop()) n++;
        return n;
    }

    private static DockLayout withSecondRow(DockLayout layout) {
        List<DockRow> rows = new ArrayList<>(layout.rows());
        // Below the Dock's rows, above the top row that stays last.
        int at = StatusItems.topIndex(layout);
        rows.add(at < 0 ? rows.size() : at, DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, false, DockTestKit.key("esc", 0),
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

    /** A source that owes the new sets until told they were adopted, as the device's does. */
    private final class Adopting implements DockShippedLayouts.Source {
        boolean due = true;
        int adopted;
        boolean dueThrows;

        @Override public DockLayouts layouts() { return DockLayoutDefaults.shipped(statusInDock, false, false); }
        @Override public boolean newSetsDue() {
            if (dueThrows) throw new IllegalStateException("prefs");
            return due;
        }
        @Override public void newSetsAdopted() {
            adopted++;
            due = false;
        }
    }

    @Test
    public void theNewSetsReplaceEverySavedDockOnceAndALaterEditStays() {
        DockLayoutStore before = store();
        before.update(before.current().with(DockLayoutKind.TERMINAL, withSecondRow(before.current().of(DockLayoutKind.TERMINAL))));
        assertTrue(before.isStored(DockLayoutKind.TERMINAL));
        Adopting source = new Adopting();
        DockLayoutStore adopted = new DockLayoutStore(storage, source, Runnable::run);
        assertEquals(1, source.adopted);
        assertFalse(adopted.isStored(DockLayoutKind.TERMINAL));
        assertEquals(held(source.layouts()), adopted.current());
        assertTrue(file.isEmpty());
        // An edit after it is the user's: the next start keeps it.
        adopted.update(adopted.current().with(DockLayoutKind.TERMINAL, withSecondRow(adopted.current().of(DockLayoutKind.TERMINAL))));
        DockLayoutStore next = new DockLayoutStore(storage, source, Runnable::run);
        assertEquals(1, source.adopted);
        assertTrue(next.isStored(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aFreshInstallAdoptsWithNothingToDrop() {
        Adopting source = new Adopting();
        new DockLayoutStore(storage, source, Runnable::run);
        assertEquals(1, source.adopted);
        assertEquals(0, writes);
    }

    @Test
    public void aFailedWriteLeavesTheStepOwedForTheNextStart() {
        DockLayoutStore before = store();
        before.update(before.current().with(DockLayoutKind.TERMINAL, withSecondRow(before.current().of(DockLayoutKind.TERMINAL))));
        final boolean[] fail = {true};
        DockLayoutStore.Storage failing = new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return storage.read(); }
            @Override public void write(Map<String, String> lines) {
                if (fail[0]) throw new IllegalStateException("disk full");
                storage.write(lines);
            }
        };
        Adopting source = new Adopting();
        new DockLayoutStore(failing, source, Runnable::run);
        assertEquals("not marked", 0, source.adopted);
        assertTrue(source.due);
        fail[0] = false;
        DockLayoutStore again = new DockLayoutStore(failing, source, Runnable::run);
        assertEquals(1, source.adopted);
        assertFalse(again.isStored(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aSourceThatCannotTellDropsNothing() {
        DockLayoutStore before = store();
        before.update(before.current().with(DockLayoutKind.TERMINAL, withSecondRow(before.current().of(DockLayoutKind.TERMINAL))));
        Adopting source = new Adopting();
        source.dueThrows = true;
        DockLayoutStore kept = new DockLayoutStore(storage, source, Runnable::run);
        assertEquals(0, source.adopted);
        assertTrue(kept.isStored(DockLayoutKind.TERMINAL));
    }

    @Test
    public void migratesSixCellHome() {
        DockLayout edited = sixCells(withSecondRow(DockLayoutDefaults.home(false, false, false)));
        assertEquals(6, edited.cells());
        DockLayoutStore store = storeOverLegacyHome(edited);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertFalse(DockLimits.check(store.current()).isProblem());
        // Status stood on top and the oldest lines held no row for it: the shipped items are its top row.
        assertEquals(DockLayoutDefaults.statusRow(6).itemsOf(0), StatusItems.top(home));
        assertTrue(home.rows().get(home.rows().size() - 1).isTop());
        assertEquals(edited.rows(), home.rows().subList(0, home.rows().size() - 1));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        DockLayout again = new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run)
            .current().of(DockLayoutKind.HOME);
        assertEquals(home, again);
    }

    /** A Home saved with the one-piece Status across its first row, over the apps row. */
    private static DockLayout olderHome() {
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, true, DockTestKit.block(DockBlock.STATUS, 0, 10)));
        rows.addAll(DockLayoutDefaults.home(false, false, false).rows());
        return DockLayoutDefaults.home(false, false, false).withRows(rows);
    }

    private static List<DockBlock> blocksOf(List<DockItem> items) {
        List<DockBlock> out = new ArrayList<>();
        for (DockItem item : items) out.add(item.block());
        return out;
    }

    private static final List<DockBlock> SHIPPED_ITEMS = java.util.Arrays.asList(DockBlock.PLACE, DockBlock.MARKS,
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER);
    /** An older saved status row's items: its Battery is the user's and stays, though Battery no longer ships. */
    private static final List<DockBlock> CARRIED_ITEMS = java.util.Arrays.asList(DockBlock.PLACE, DockBlock.MARKS,
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER, DockBlock.BATTERY);

    @Test
    public void anOlderStatusOnTopBecomesTheTopRowsItemsOnce() {
        DockLayoutStore store = storeOverLegacyHome(olderHome(), StatusPlacement.TOP);
        file.put(DockLayoutStore.FORMAT_KEY, "2");
        store = new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertEquals(CARRIED_ITEMS, blocksOf(StatusItems.top(home)));
        // The Dock keeps its apps row alone; the top row is held last.
        assertEquals(2, home.rows().size());
        assertTrue(home.rows().get(1).isTop());
        assertFalse(DockLimits.check(store.current()).isProblem());
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        int before = writes;
        assertEquals(home, new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run)
            .current().of(DockLayoutKind.HOME));
        assertEquals(before, writes);
    }

    @Test
    public void anOlderStatusInTheDockStaysThereAsItems() {
        DockLayoutStore store = storeOverLegacyHome(olderHome(), StatusPlacement.DOCK);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertEquals(CARRIED_ITEMS, blocksOf(home.rows().get(0).itemsOf(0)));
        assertEquals(Collections.<DockItem>emptyList(), StatusItems.top(home));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
        // Written as items: the older form is only read.
        assertEquals("chip*2 marks*4 cpu memory weather battery", file.get("bar.home.row.1"));
    }

    @Test
    public void anOlderHiddenStatusLeavesItsItemsOnTheTable() {
        DockLayoutStore store = storeOverLegacyHome(olderHome(), StatusPlacement.HIDDEN);
        DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertFalse(holdsStatus(home));
        // The next start reads the same: nothing comes back.
        assertFalse(holdsStatus(new DockLayoutStore(storage, placed(StatusPlacement.HIDDEN), Runnable::run)
            .current().of(DockLayoutKind.HOME)));
    }

    @Test
    public void aReadingSwitchedOffBeforeIsNotPlaced() {
        storeOverLegacyHome(olderHome(), StatusPlacement.DOCK);
        file.remove(DockLayoutStore.FORMAT_KEY);
        file.put("bar.home.row.1", "status*10");
        DockLayoutStore store = new DockLayoutStore(storage, new DockShippedLayouts.Source() {
            @Override public DockLayouts layouts() { return DockLayoutDefaults.shipped(false, false, false); }
            @Override public String statusPlace() { return StatusPlacement.DOCK; }
            @Override public List<DockBlock> readingsShown() {
                return java.util.Arrays.asList(DockBlock.MEMORY, DockBlock.WEATHER);
            }
        }, Runnable::run);
        assertEquals(java.util.Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.MEMORY, DockBlock.WEATHER),
            blocksOf(store.current().of(DockLayoutKind.HOME).rows().get(0).itemsOf(0)));
    }

    @Test
    public void withThePlaceUnknownNothingIsMarkedAndItIsTriedAgain() {
        DockLayoutStore store = storeOverLegacyHome(olderHome(), null);
        assertNull(file.get(DockLayoutStore.FORMAT_KEY));
        // Read as items meanwhile, in the Dock where the older row stood.
        assertEquals(CARRIED_ITEMS, blocksOf(store.current().of(DockLayoutKind.HOME).rows().get(0).itemsOf(0)));
        DockLayout later = new DockLayoutStore(storage, placed(StatusPlacement.TOP), Runnable::run)
            .current().of(DockLayoutKind.HOME);
        assertEquals(CARRIED_ITEMS, blocksOf(StatusItems.top(later)));
        assertEquals(DockLayoutStore.FORMAT, file.get(DockLayoutStore.FORMAT_KEY));
    }

    /** With nothing stored, the shipped Home follows the place status stood in and the readings left on. */
    @Test
    public void theShippedHomeFollowsWhereStatusStood() {
        file.clear();
        DockShippedLayouts.Source top = new DockShippedLayouts.Source() {
            @Override public DockLayouts layouts() {
                return DockShippedLayouts.derive(false, StatusPlacement.TOP, false, false);
            }
            @Override public String statusPlace() { return StatusPlacement.TOP; }
        };
        DockLayout home = new DockLayoutStore(storage, top, Runnable::run).current().of(DockLayoutKind.HOME);
        assertEquals(SHIPPED_ITEMS, blocksOf(StatusItems.top(home)));
        assertEquals(2, home.rows().size());
        assertTrue(file.isEmpty());
    }

    @Test
    public void statusRowValidatesAtEveryAllowedCellCount() {
        for (int cells = DockLayout.MIN_CELLS; cells <= DockLayout.MAX_CELLS; cells++) {
            DockLayout home = DockLayout.of(Collections.singletonList(DockLayoutDefaults.statusRow(cells)))
                .withCells(cells);
            assertFalse("cells " + cells, DockLimits.check(
                DockLayoutDefaults.shipped(false, false, false).with(DockLayoutKind.HOME, home)).isProblem());
            for (DockItem item : DockLayoutDefaults.statusRow(cells).itemsOf(0)) {
                assertTrue("cells " + cells + " " + item, item.width() >= item.block().minCells());
            }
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
    public void nothingStoredWritesNoFormatLine() {
        DockLayoutStore store = store();
        assertNull(store.update(store.current()));
        assertTrue(file.isEmpty());
        assertFalse(store.stored());
    }

    @Test
    public void nothingStoredReadsShippedAndIsNotStored() {
        DockLayoutStore store = store();
        assertEquals(held(DockLayoutDefaults.shipped(true, false, false)), store.current());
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
        // The status row, the Dock row and the second row.
        assertEquals(3, dockRows(store.current().of(DockLayoutKind.TERMINAL)));
        // Linux apps ships as its own layout, so the stored Terminal leaves it as it is.
        assertFalse(store.current().isLinked());
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.LINUX_APPS)));
        for (String id : file.keySet()) if (!id.equals(DockLayoutStore.FORMAT_KEY)) assertTrue(id, id.startsWith("bar.terminal."));

        // Home keeps deriving from the settings until it is stored itself.
        statusInDock = false;
        store.refresh();
        assertEquals(StatusItems.withTopRow(DockLayoutDefaults.home(false, false, false)), store.current().of(DockLayoutKind.HOME));
        assertEquals(3, dockRows(store.current().of(DockLayoutKind.TERMINAL)));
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
        assertEquals(held(DockLayoutDefaults.shipped(true, false, false)), store.current());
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
        assertEquals(held(DockLayoutDefaults.shipped(true, false, false)).of(DockLayoutKind.TERMINAL),
            store.current().of(DockLayoutKind.TERMINAL));
        store.reset(DockLayoutKind.HOME);
        assertFalse(store.stored());
    }

    @Test
    public void linuxAppsCanBeEditedOnItsOwnAndGoBackToShipped() {
        DockLayoutStore store = store();
        DockLayouts shipped = store.current();
        assertFalse(shipped.isLinked());
        store.update(shipped.with(DockLayoutKind.LINUX_APPS, withSecondRow(shipped.of(DockLayoutKind.LINUX_APPS))));
        assertFalse(store.current().isLinked());
        assertTrue(store.isStored(DockLayoutKind.LINUX_APPS));
        assertFalse(store.isStored(DockLayoutKind.TERMINAL));
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.TERMINAL)));
        store.reset(DockLayoutKind.LINUX_APPS);
        assertFalse(store.isStored(DockLayoutKind.LINUX_APPS));
        assertEquals(shipped.of(DockLayoutKind.LINUX_APPS), store.current().of(DockLayoutKind.LINUX_APPS));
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
        assertEquals(gs, store.current().of(DockLayoutKind.TERMINAL).itemsOf(2, 0).get(0).button());
    }

    @Test
    public void storedLinesThatNoLongerReadNeverBlankTheDock() {
        file.put("bar.terminal.cells", "10");
        file.put("bar.terminal.row.1", "chip*2 not-a-thing . . . . . . .");
        file.put("bar.terminal.row.9", "esc");
        DockLayoutStore store = store();
        assertEquals(held(DockLayoutDefaults.shipped(true, false, false)), store.current());
        assertFalse(store.problems().isEmpty());
        assertTrue(store.stored());
    }

    @Test
    public void garbageInTheFileIsNotACrash() {
        file.put("something", "else");
        file.put("bar.home.cells", "banana");
        DockLayoutStore store = store();
        assertNotNull(store.current());
        assertEquals(StatusItems.withTopRow(DockLayoutDefaults.home(true, false, false)), store.current().of(DockLayoutKind.HOME));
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
