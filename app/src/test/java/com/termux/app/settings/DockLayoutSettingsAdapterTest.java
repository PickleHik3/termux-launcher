package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.shared.termux.settings.registry.InMemorySettingStore;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;
import com.termux.shared.termux.settings.registry.TerlConf;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The Dock layouts through the registry and {@code terl.conf}: line by line, all or none. */
public class DockLayoutSettingsAdapterTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private final Map<String, String> file = new LinkedHashMap<>();
    private final DockLayoutStore store = new DockLayoutStore(new DockLayoutStore.Storage() {
        @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
        @Override public void write(Map<String, String> lines) {
            file.clear();
            file.putAll(lines);
        }
    }, () -> shipped(true), Runnable::run);
    private final DockLayoutSettingsAdapter adapter = new DockLayoutSettingsAdapter(store);
    private final SettingsRegistry registry = new SettingsRegistry(which -> new InMemorySettingStore(),
        Collections.<SettingDeclaration>emptyList(), Collections.<com.termux.shared.termux.settings.registry.SettingAdapter>singletonList(adapter));
    private final SettingsApplier applier = new SettingsApplier(new SettingsApplier.Host() {
        @Override public boolean isLauncherResumed() { return true; }
        @Override public void run(@NonNull SettingRefresh refresh) { }
    });
    private final TerlConf.Record record = new TerlConf.Record() {
        @Nullable String held;
        @Nullable @Override public String applied() { return held; }
        @Override public void remember(@NonNull String fingerprint) { held = fingerprint; }
    };

    private static final String BUTTON = "bar.button.gs = type \"git status\" enter, up: type \"git stash\" enter, label \"gs\"\n";
    private static final String ROW2 = "bar.terminal.row.2 = esc tab ctrl+c . left down up right . gs\n";

    private TerlConf.Outcome sync(String text) {
        return TerlConf.sync(text, record, registry, applier);
    }

    /** The Dock's own rows: every row but the top row. */
    /** The width of the first item of Dock row {@code row}: an old file counted cells, read onto units. */
    private static int firstWidth(com.termux.app.controlbar.dock.DockLayout layout, int row) {
        return dockRows(layout).get(row).itemsOf(0).get(0).width();
    }

    private static java.util.List<com.termux.app.controlbar.dock.DockRow> dockRows(com.termux.app.controlbar.dock.DockLayout layout) {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows = new java.util.ArrayList<>();
        for (com.termux.app.controlbar.dock.DockRow row : layout.rows()) if (!row.isTop()) rows.add(row);
        return rows;
    }

    /** The layouts as the store holds them: each with its top row. */
    private static DockLayouts held(DockLayouts layouts) {
        return com.termux.app.controlbar.dock.StatusItems.withTopRows(layouts);
    }

    /**
     * What these lines are written against: Home as shipped, over a one-row Terminal with free cells
     * (the place chip, New window and Mouse mode, Navigation and Search at the end), Linux apps linked.
     * The adapter is the subject here, not the shipped sets.
     */
    private static DockLayouts shipped(boolean statusInDock) {
        java.util.List<com.termux.app.controlbar.dock.DockItem> items = java.util.Arrays.asList(
            com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.PLACE, 0, 2 * C),
            tool("new_terminal", 2), tool("mouse_mode", 3), tool("navigation", 8), tool("search", 9));
        return DockLayouts.linked(DockLayoutDefaults.home(statusInDock, false, false),
            com.termux.app.controlbar.dock.DockLayout.of(Collections.singletonList(
                com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, true, items))));
    }

    private static com.termux.app.controlbar.dock.DockItem tool(String id, int first) {
        return com.termux.app.controlbar.dock.DockItem.button(DockButton.of(DockAct.action(id)), first * DockLayout.UNITS / 10, DockLayout.UNITS / 10);
    }

    @Test
    public void aFileWithAButtonARowCellsAndFollowAppliesAndReadsBackFromTheStore() {
        TerlConf.Outcome out = sync("# my dock\n" + BUTTON + "bar.terminal.cells = 12\n" + ROW2
            + "bar.terminal.row.2.show = keyboard down\nbar.linux_apps = follow\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        DockLayouts layouts = store.current();
        assertEquals(DockLayout.UNITS / 12, firstWidth(layouts.of(DockLayoutKind.TERMINAL), 1));
        assertEquals(2, dockRows(layouts.of(DockLayoutKind.TERMINAL)).size());
        DockButton gs = layouts.buttons().get("gs");
        assertNotNull(gs);
        assertEquals(DockAct.text("git status", true), gs.tap());
        assertEquals(DockAct.text("git stash", true), gs.up());
        assertEquals(gs, layouts.of(DockLayoutKind.TERMINAL).itemsOf(1, 0).get(7).button());
        assertTrue(layouts.isLinked());
        // Home was not part of the file, so it still follows the settings.
        assertTrue(store.isStored(DockLayoutKind.TERMINAL));
        assertFalse(store.isStored(DockLayoutKind.HOME));
        assertEquals("keyboard down", registry.get("bar.terminal.row.2.show"));
    }

    @Test
    public void aFullLayoutStillListsTheAzRowsNumberAsRemoved() {
        java.util.List<com.termux.app.controlbar.dock.DockRow> rows = new java.util.ArrayList<>();
        for (int i = 0; i < com.termux.app.controlbar.dock.DockLimits.MAX_ROWS_KEYBOARD_DOWN; i++) {
            rows.add(com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN,
                false, Collections.singletonList(com.termux.app.controlbar.dock.DockItem.button(
                    DockButton.of(DockAct.key("esc")), 0, C))));
        }
        for (int i = 0; i < com.termux.app.controlbar.dock.DockLimits.MAX_ROWS_TYPING; i++) {
            rows.add(com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.TYPING,
                false, Collections.singletonList(com.termux.app.controlbar.dock.DockItem.button(
                    DockButton.of(DockAct.key("esc")), 0, C))));
        }
        DockLayouts now = store.current();
        assertNull(store.update(now.with(DockLayoutKind.TERMINAL,
            now.of(DockLayoutKind.TERMINAL).withRows(rows))));
        SettingDeclaration eighth = null;
        for (SettingDeclaration d : adapter.declarations()) {
            assertFalse(d.id, d.id.equals("bar.terminal.row.9"));
            if (d.id.equals("bar.terminal.row.8")) eighth = d;
        }
        assertNotNull(eighth);
        assertTrue(adapter.removed(eighth));
    }

    @Test
    public void aRowThatCannotBeReadRefusesTheWholeFileAndNamesTheLine() {
        TerlConf.Outcome out = sync(BUTTON + "bar.terminal.cells = 12\nbar.terminal.row.2 = esc*20\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(1, out.errors.size());
        assertTrue(out.errors.get(0), out.errors.get(0).startsWith("line 3: "));
        assertFalse(store.stored());
        assertTrue(file.isEmpty());
    }

    @Test
    public void aRowMayUseAButtonDefinedFurtherDownTheFile() {
        TerlConf.Outcome out = sync("bar.terminal.cells = 12\n" + ROW2 + BUTTON);
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        assertNotNull(store.current().buttons().get("gs"));
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.TERMINAL)).size());
    }

    @Test
    public void aRowUsingAButtonNoLineDefinesIsRefusedAtItsLineAndNothingIsKept() {
        TerlConf.Outcome out = sync("bar.terminal.cells = 12\n" + ROW2);
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(1, out.errors.size());
        assertTrue(out.errors.get(0), out.errors.get(0).startsWith("line 2: "));
        assertTrue(out.errors.get(0), out.errors.get(0).contains("gs"));
        assertFalse(store.stored());
        assertEquals(held(shipped(true)), store.current());
    }

    @Test
    public void cellsMayComeBeforeOrAfterTheRowsThatUseThem() {
        String wide = ". . . . . . . . . . . esc";
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.cells = 12\nbar.terminal.row.2 = " + wide + "\n").kind);
        assertEquals(DockLayout.UNITS / 12, firstWidth(store.current().of(DockLayoutKind.TERMINAL), 1));
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.TERMINAL)).size());
        assertNull(store.resetAll());
        TerlConf.Outcome out = sync("bar.terminal.row.2 = " + wide + "\nbar.terminal.cells = 12\n# again\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        assertEquals(DockLayout.UNITS / 12, firstWidth(store.current().of(DockLayoutKind.TERMINAL), 1));
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.TERMINAL)).size());
    }

    @Test
    public void aFailureAfterAFollowPutsLinuxAppsOwnArrangementBack() {
        String own = "bar.linux_apps.row.1 = esc tab\nbar.linux_apps.cells = 8\n";
        TerlConf.Outcome first = sync(own);
        assertEquals(first.errors.toString(), TerlConf.Kind.APPLIED, first.kind);
        DockLayouts before = store.current();
        assertFalse(before.isLinked());
        TerlConf.Outcome out = sync(own + "bar.linux_apps = follow\nbar.terminal.row.9 = esc\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(before, store.current());
    }

    @Test
    public void anExportCarriesNothingForAnUntouchedDockAndAppliesBackToTheSameLayouts() {
        assertFalse(SettingsFile.export(registry).contains("bar."));
        sync(BUTTON + "bar.terminal.cells = 12\n" + ROW2 + "bar.terminal.row.2.show = keyboard down\n");
        String exported = SettingsFile.export(registry);
        assertFalse(exported.contains("bar.home."));
        assertTrue(exported.indexOf("bar.button.gs") < exported.indexOf("bar.terminal.row.2"));
        DockLayouts first = store.current();

        file.clear();
        DockLayoutStore fresh = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(); }
            @Override public void write(Map<String, String> lines) { }
        }, () -> shipped(true), Runnable::run);
        SettingsRegistry other = new SettingsRegistry(which -> new InMemorySettingStore(),
            Collections.<SettingDeclaration>emptyList(),
            Collections.<com.termux.shared.termux.settings.registry.SettingAdapter>singletonList(
                new DockLayoutSettingsAdapter(fresh)));
        SettingsFile.Applied applied = SettingsFile.apply(exported, other);
        assertTrue(applied.errors.toString(), applied.ok);
        assertEquals(first, fresh.current());
    }

    @Test
    public void defaultRemovesALineButNotOneThatWouldStrandARow() {
        assertEquals(TerlConf.Kind.APPLIED, sync(BUTTON + ROW2
            + "bar.terminal.row.3 = esc\n").kind);
        SettingsRegistry.Refusal strands = registry.set("bar.terminal.row.2", "default").refusal();
        assertNotNull(strands);
        assertTrue(strands.reason, strands.reason.contains("row 3"));
        assertNull(registry.set("bar.terminal.row.3", "default").refusal());
        assertNull(registry.set("bar.terminal.row.2", "default").refusal());
        assertEquals("", registry.get("bar.terminal.row.2"));
        // A button a row uses stays until the row is gone; then it can be removed.
        assertNull(registry.set("bar.button.gs", "default").refusal());
        assertEquals("", registry.get("bar.button.gs"));
    }

    @Test
    public void aButtonARowStillUsesCannotBeRemoved() {
        sync(BUTTON + ROW2);
        assertNotNull(registry.set("bar.button.gs", "default").refusal());
        assertNotNull(registry.get("bar.button.gs"));
        assertFalse(registry.get("bar.button.gs").isEmpty());
    }

    @Test
    public void aNumberGoesBackToItsDefaultAndTheLayoutStopsBeingStored() {
        sync("bar.terminal.cells = 12\n");
        assertTrue(store.isStored(DockLayoutKind.TERMINAL));
        assertNull(registry.set("bar.terminal.cells", "default").refusal());
        assertEquals("10", registry.get("bar.terminal.cells"));
        assertFalse(store.stored());
    }

    /** A steady Dock reads back from the file, and its default line makes it follow the keyboard again. */
    @Test
    public void theKeyboardLineReadsBackAndItsDefaultTakesItAway() {
        sync("bar.terminal.keyboard = steady\n");
        assertTrue(store.current().of(DockLayoutKind.TERMINAL).steady());
        assertEquals("steady", registry.get("bar.terminal.keyboard"));
        assertNull(registry.set("bar.terminal.keyboard", "default").refusal());
        assertFalse(store.current().of(DockLayoutKind.TERMINAL).steady());
        assertEquals("", registry.get("bar.terminal.keyboard"));
    }

    @Test
    public void linuxAppsFollowsOrHasItsOwnAndAFollowPutsItBack() {
        assertEquals("follow", registry.get("bar.linux_apps"));
        assertTrue(registry.canFollow("bar.linux_apps"));
        assertTrue(registry.follows("bar.linux_apps"));
        assertNull(registry.set("bar.linux_apps.cells", "12").refusal());
        assertEquals("own", registry.get("bar.linux_apps"));
        assertFalse(registry.follows("bar.linux_apps"));
        assertEquals("10", registry.get("bar.terminal.cells"));
        assertNull(registry.set("bar.linux_apps", "follow").refusal());
        assertTrue(store.current().isLinked());
        // Linking dropped the 12 cells for good: own starts from Terminal as it is now.
        assertNull(registry.set("bar.terminal.row.2", "esc tab").refusal());
        assertNull(registry.set("bar.linux_apps", "own").refusal());
        assertFalse(store.current().isLinked());
        assertEquals(store.current().of(DockLayoutKind.TERMINAL), store.current().of(DockLayoutKind.LINUX_APPS));
        assertNull(registry.set("bar.linux_apps", "follow terminal").refusal());
        assertTrue(store.current().isLinked());
        // The same through an adapter that never saw the own arrangement.
        assertNull(registry.set("bar.terminal.row.3", "f1 f2").refusal());
        DockLayoutSettingsAdapter fresh = new DockLayoutSettingsAdapter(store);
        assertNull(fresh.set(fresh.declaration("bar.linux_apps"), "own").refusal());
        assertFalse(store.current().isLinked());
        assertEquals(store.current().of(DockLayoutKind.TERMINAL), store.current().of(DockLayoutKind.LINUX_APPS));
        assertNotNull(registry.set("bar.linux_apps", "sideways").refusal());
    }

    @Test
    public void fileAddsPinnedAppsBeforeAz() {
        TerlConf.Outcome out = sync("bar.terminal.row.2 = apps*10\nbar.terminal.row.3 = az*10\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        assertEquals("apps*10", registry.get("bar.terminal.row.2"));
        assertEquals("az*10", registry.get("bar.terminal.row.3"));
        // The strip before the apps it needs reads the same: the whole layout is judged once.
        DockLayoutSettingsAdapterTest other = new DockLayoutSettingsAdapterTest();
        out = other.sync("bar.terminal.row.3 = az*10\nbar.terminal.row.2 = apps*10\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        assertEquals(store.current(), other.store.current());
        // A single line is a file of one line: a strip with no apps row is refused.
        DockLayoutSettingsAdapterTest single = new DockLayoutSettingsAdapterTest();
        assertNotNull(single.registry.set("bar.terminal.row.2", "az*10").refusal());
        assertFalse(single.store.stored());
    }

    @Test
    public void copiedKeyboardDownAzRoundTrips() {
        TerlConf.Outcome out = sync("bar.terminal.row.2 = apps*10\nbar.terminal.row.2.show = keyboard down\n"
            + "bar.terminal.row.3 = az*10\nbar.terminal.row.3.show = keyboard down\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        com.termux.app.controlbar.dock.DockLayout source = store.current().of(DockLayoutKind.TERMINAL);
        assertEquals(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN, source.rows().get(1).show());
        assertEquals(com.termux.app.controlbar.dock.DockRow.Show.KEYBOARD_DOWN, source.rows().get(2).show());

        String copied = com.termux.app.controlbar.dock.DockLayoutExport.lines(store.current(), DockLayoutKind.TERMINAL);
        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        out = fresh.sync(copied);
        assertEquals(out.errors + "\n" + copied, TerlConf.Kind.APPLIED, out.kind);
        assertEquals(source, fresh.store.current().of(DockLayoutKind.TERMINAL));

        String exported = SettingsFile.export(registry);
        DockLayoutSettingsAdapterTest whole = new DockLayoutSettingsAdapterTest();
        SettingsFile.Applied applied = SettingsFile.apply(exported, whole.registry);
        assertTrue(applied.errors + "\n" + exported, applied.ok);
        assertEquals(source, whole.store.current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void exportsReplaceSurplusPages() {
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.row.2 = esc tab\n").kind);
        com.termux.app.controlbar.dock.DockLayout source = store.current().of(DockLayoutKind.TERMINAL);
        String copied = com.termux.app.controlbar.dock.DockLayoutExport.lines(store.current(), DockLayoutKind.TERMINAL);
        String exported = SettingsFile.export(registry);
        String paged = "bar.terminal.row.1.page.2 = esc\nbar.terminal.row.2 = esc\n"
            + "bar.terminal.row.2.page.2 = f1 f2\nbar.terminal.row.2.page.3 = f3\n";

        DockLayoutSettingsAdapterTest byCopy = new DockLayoutSettingsAdapterTest();
        assertEquals(TerlConf.Kind.APPLIED, byCopy.sync(paged).kind);
        assertEquals(3, byCopy.store.current().of(DockLayoutKind.TERMINAL).rows().get(1).pages().size());
        TerlConf.Outcome out = byCopy.sync(copied);
        assertEquals(out.errors + "\n" + copied, TerlConf.Kind.APPLIED, out.kind);
        assertEquals(source, byCopy.store.current().of(DockLayoutKind.TERMINAL));

        DockLayoutSettingsAdapterTest byExport = new DockLayoutSettingsAdapterTest();
        assertEquals(TerlConf.Kind.APPLIED, byExport.sync(paged).kind);
        SettingsFile.Applied applied = SettingsFile.apply(exported, byExport.registry);
        assertTrue(applied.errors + "\n" + exported, applied.ok);
        assertEquals(source, byExport.store.current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void fileRowEditAfterConcurrentFollow() {
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.linux_apps.cells = 12\n").kind);
        assertFalse(store.current().isLinked());
        DockLayoutSettingsAdapter second = new DockLayoutSettingsAdapter(store);
        registry.beginFile();
        try {
            assertNull(registry.set("bar.linux_apps.row.2", "esc tab").refusal());
            assertNull(second.set(second.declaration("bar.linux_apps"), "follow").refusal());
            assertTrue(store.current().isLinked());
            assertNull(registry.finishFile(true));
        } finally {
            registry.endFile();
        }
        // As the same row edit does on a linked layout: Linux apps gets a copy of Terminal, then the row.
        assertFalse(store.current().isLinked());
        assertEquals("esc tab", registry.get("bar.linux_apps.row.2"));
        assertEquals("10", registry.get("bar.linux_apps.cells"));
    }

    @Test
    public void explicitStartingValueWinsConcurrentEdit() {
        String height = registry.get("bar.terminal.row_height");
        DockLayoutSettingsAdapter second = new DockLayoutSettingsAdapter(store);
        registry.beginFile();
        try {
            assertNull(registry.set("bar.terminal.row_height", height).refusal());
            assertNull(second.set(second.declaration("bar.terminal.row_height"), "40").refusal());
            assertEquals("40", second.get(second.declaration("bar.terminal.row_height")));
            assertNull(registry.finishFile(true));
        } finally {
            registry.endFile();
        }
        assertEquals(height, registry.get("bar.terminal.row_height"));
    }

    @Test
    public void copiedMaximumPageRoundTrips() {
        int most = com.termux.app.controlbar.dock.DockLayoutExport.MOST_LINE_NUMBER;
        StringBuilder file = new StringBuilder("bar.terminal.row.2 = esc\n");
        for (int page = 2; page <= most; page++) {
            file.append("bar.terminal.row.2.page.").append(page).append(" = f").append(page % 12 + 1).append('\n');
        }
        TerlConf.Outcome out = sync(file.toString());
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        com.termux.app.controlbar.dock.DockLayout source = store.current().of(DockLayoutKind.TERMINAL);
        assertEquals(most, source.rows().get(1).pages().size());
        String copied = com.termux.app.controlbar.dock.DockLayoutExport.lines(store.current(), DockLayoutKind.TERMINAL);
        assertFalse(copied.contains(".page." + (most + 1)));
        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        out = fresh.sync(copied);
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        assertEquals(source, fresh.store.current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void fileCommitPreservesConcurrentRowEdit() {
        DockLayoutSettingsAdapter second = new DockLayoutSettingsAdapter(store);
        registry.beginFile();
        try {
            assertNull(registry.set("bar.terminal.row_height", "40").refusal());
            assertNull(registry.set("bar.terminal.row.3", "f1").refusal());
            assertNull(second.set(second.declaration("bar.terminal.row.2"), "esc tab").refusal());
            assertNull(second.set(second.declaration("bar.terminal.row.3"), "f9").refusal());
            assertNull(registry.finishFile(true));
        } finally {
            registry.endFile();
        }
        // A different line survives; on the same line the file wins.
        assertEquals("40", registry.get("bar.terminal.row_height"));
        assertEquals("esc tab", registry.get("bar.terminal.row.2"));
        assertEquals("f1", registry.get("bar.terminal.row.3"));
    }

    @Test
    public void aRefusalIsThePlainSentenceAndSavesNothing() {
        SettingsRegistry.Refusal cells = registry.set("bar.terminal.cells", "99").refusal();
        assertNotNull(cells);
        assertFalse(cells.reason.isEmpty());
        assertNotNull(registry.set("bar.terminal.row_height", "nine").refusal());
        assertNotNull(registry.set("bar.terminal.row.1", "nothing_by_this_name").refusal());
        assertNotNull(registry.set("bar.terminal.row.5", "esc").refusal());
        assertNotNull(registry.check("bar.button.x y", "esc"));
        assertFalse(store.stored());
    }

    @Test
    public void onlyTheDockLayoutIdsAreClaimedAndNoRegisteredIdClashes() {
        for (String id : new String[] {"bar.terminal.cells", "bar.home.row_height", "bar.linux_apps",
            "bar.linux_apps.row.2.page.3", "bar.terminal.row.1.show", "bar.button.gs", "bar.button.a-b_1"}) {
            assertTrue(id, DockLayoutSettingsAdapter.claims(id));
        }
        for (String id : new String[] {"bar.margin", "bar.tools.home", "bar.home", "bar.terminal",
            "bar.terminal.row.0", "bar.terminal.row.01", "bar.terminal.row.1.page.1", "bar.terminal.row.1.page",
            "bar.terminal.cell", "bar.button.", "bar.button.Gs", "bar.button.apps", "bar.search.cells", "look.bar.opacity"}) {
            assertFalse(id, DockLayoutSettingsAdapter.claims(id));
        }
        for (SettingDeclaration declaration : SettingDeclarations.ALL) {
            assertFalse(declaration.id, DockLayoutSettingsAdapter.claims(declaration.id));
        }
    }

    @Test
    public void declarationsListTheLinesThatExistNow() {
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (SettingDeclaration each : adapter.declarations()) ids.add(each.id);
        assertTrue(ids.toString(), ids.contains("bar.home.cells"));
        assertTrue(ids.contains("bar.terminal.row.1"));
        assertFalse(ids.contains("bar.linux_apps"));
        sync(BUTTON);
        ids.clear();
        for (SettingDeclaration each : adapter.declarations()) ids.add(each.id);
        assertEquals("bar.button.gs", ids.get(0));
    }

    @Test
    public void failedFileRestoresRemovedRowWithPages() {
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.row.2 = esc tab ctrl+c\n"
            + "bar.terminal.row.2.show = keyboard down\nbar.terminal.row.2.page.2 = f1 f2 f3\n").kind);
        DockLayouts before = store.current();
        Map<String, String> lines = store.storedLines();
        TerlConf.Outcome out = sync("bar.terminal.row.2 = default\nbar.terminal.row.1 = nosuchbutton\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(before, store.current());
        assertEquals(lines, store.storedLines());
        assertEquals("keyboard down", registry.get("bar.terminal.row.2.show"));
        assertEquals("f1 f2 f3", registry.get("bar.terminal.row.2.page.2"));
    }

    @Test
    public void exportRoundTripsNarrowAndEmptyLayouts() {
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.row.1 = esc tab ctrl+c . left down up right\n"
            + "bar.terminal.row.2 = f1 f2 f3\nbar.terminal.row.2.show = typing\nbar.terminal.cells = 8\n").kind);
        assertEquals(DockLayout.UNITS / 8, firstWidth(store.current().of(DockLayoutKind.TERMINAL), 0));
        String narrow = com.termux.app.controlbar.dock.DockLayoutExport.lines(store.current(), DockLayoutKind.TERMINAL);
        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        TerlConf.Outcome out = fresh.sync(narrow);
        assertEquals(out.errors.toString() + "\n" + narrow, TerlConf.Kind.APPLIED, out.kind);
        assertEquals(store.current().of(DockLayoutKind.TERMINAL), fresh.store.current().of(DockLayoutKind.TERMINAL));

        DockLayoutSettingsAdapterTest empty = new DockLayoutSettingsAdapterTest();
        TerlConf.Outcome cleared = empty.sync("bar.terminal.row.8 = default\nbar.terminal.row.7 = default\n"
            + "bar.terminal.row.6 = default\nbar.terminal.row.5 = default\nbar.terminal.row.4 = default\n"
            + "bar.terminal.row.3 = default\nbar.terminal.row.2 = default\nbar.terminal.row.1 = default\n");
        assertEquals(cleared.errors.toString(), TerlConf.Kind.APPLIED, cleared.kind);
        assertTrue(dockRows(empty.store.current().of(DockLayoutKind.TERMINAL)).isEmpty());
        String none = com.termux.app.controlbar.dock.DockLayoutExport.lines(empty.store.current(), DockLayoutKind.TERMINAL);
        DockLayoutSettingsAdapterTest again = new DockLayoutSettingsAdapterTest();
        TerlConf.Outcome out2 = again.sync(none);
        assertEquals(out2.errors.toString() + "\n" + none, TerlConf.Kind.APPLIED, out2.kind);
        assertEquals(empty.store.current().of(DockLayoutKind.TERMINAL), again.store.current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void failedFileRestoresLinuxAppsFollowing() {
        assertTrue(store.current().isLinked());
        Map<String, String> lines = store.storedLines();
        TerlConf.Outcome out = sync("bar.linux_apps.cells = 12\nbar.terminal.row.1 = nosuchbutton\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertTrue(store.current().isLinked());
        assertEquals(lines, store.storedLines());
        assertEquals(held(shipped(true)), store.current());
        assertEquals("follow", registry.get("bar.linux_apps"));
    }

    @Test
    public void failedFileRestoresARowWhoseTextIsEmpty() {
        assertNull(registry.set("bar.terminal.row.2", "").refusal());
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.TERMINAL)).size());
        DockLayouts before = store.current();
        Map<String, String> lines = store.storedLines();
        TerlConf.Outcome out = sync("bar.terminal.row.2 = esc tab\nbar.terminal.row.1 = nosuchbutton\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(before, store.current());
        assertEquals(lines, store.storedLines());
        assertEquals("", registry.get("bar.terminal.row.2"));
        out = sync("bar.terminal.row.2 = default\nbar.terminal.row.1 = nosuchbutton\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(before, store.current());
        assertEquals(lines, store.storedLines());
    }

    @Test
    public void fullConfigExportRoundTripsNarrowAndEmptyLayouts() {
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.cells = 8\n"
            + "bar.terminal.row.1 = esc tab ctrl+c . left down up right\n"
            + "bar.terminal.row.2 = f1 f2 f3\nbar.terminal.row.2.show = typing\n"
            + "bar.home.row.2 = default\nbar.home.row.1 = default\n").kind);
        assertEquals(DockLayout.UNITS / 8, firstWidth(store.current().of(DockLayoutKind.TERMINAL), 0));
        assertTrue(dockRows(store.current().of(DockLayoutKind.HOME)).isEmpty());
        String exported = SettingsFile.export(registry);

        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        SettingsFile.Applied applied = SettingsFile.apply(exported, fresh.registry);
        assertTrue(applied.errors + "\n" + exported, applied.ok);
        assertEquals(store.current(), fresh.store.current());
        assertEquals(store.storedLines(), fresh.store.storedLines());

        // Onto a Dock with more rows than the file's layouts: the rows it lacks go.
        DockLayoutSettingsAdapterTest fuller = new DockLayoutSettingsAdapterTest();
        assertEquals(TerlConf.Kind.APPLIED, fuller.sync("bar.terminal.row.2 = esc\nbar.terminal.row.3 = tab\n").kind);
        applied = SettingsFile.apply(exported, fuller.registry);
        assertTrue(applied.errors + "\n" + exported, applied.ok);
        assertEquals(store.current(), fuller.store.current());
    }

    /** Home's top row has a line of its own, so the Dock's rows keep their numbers. */
    @Test
    public void theTopRowIsItsOwnLineBesideTheNumberedRows() {
        TerlConf.Outcome out = sync("bar.home.top = . . . . . . . clock*2 gpu\nbar.home.row.3 = esc\n");
        assertEquals(String.valueOf(out.errors), TerlConf.Kind.APPLIED, out.kind);
        com.termux.app.controlbar.dock.DockLayout home = store.current().of(DockLayoutKind.HOME);
        assertEquals(3, dockRows(home).size());
        java.util.List<com.termux.app.controlbar.dock.DockItem> top = com.termux.app.controlbar.dock.StatusItems.top(home);
        assertEquals(2, top.size());
        assertEquals(com.termux.app.controlbar.dock.DockBlock.CLOCK, top.get(0).block());
        assertEquals(7, top.get(0).first());
        assertEquals(". . . . . . . clock*2 gpu", registry.get("bar.home.top"));
        // An export carries it to another Dock, and a Dock without one takes it away there.
        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        assertTrue(SettingsFile.apply(SettingsFile.export(registry), fresh.registry).ok);
        assertEquals(store.current(), fresh.store.current());
        assertNull(registry.set("bar.home.top", "default").refusal());
        assertTrue(com.termux.app.controlbar.dock.StatusItems.top(store.current().of(DockLayoutKind.HOME)).isEmpty());
        assertTrue(SettingsFile.apply(SettingsFile.export(registry), fresh.registry).ok);
        assertTrue(com.termux.app.controlbar.dock.StatusItems.top(fresh.store.current().of(DockLayoutKind.HOME)).isEmpty());
        // A button is refused there, at that line; a Workspace has no such line.
        assertEquals(TerlConf.Kind.FAILED, sync("bar.home.top = esc\n").kind);
        assertFalse(DockLayoutSettingsAdapter.claims("bar.terminal.top"));
    }

    @Test
    public void emptyHomeExportRemovesBothShippedRows() {
        assertEquals(2, dockRows(store.current().of(DockLayoutKind.HOME)).size());
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.home.row.2 = default\nbar.home.row.1 = default\n").kind);
        assertTrue(dockRows(store.current().of(DockLayoutKind.HOME)).isEmpty());
        String copied = com.termux.app.controlbar.dock.DockLayoutExport.lines(store.current(), DockLayoutKind.HOME);
        DockLayoutSettingsAdapterTest fresh = new DockLayoutSettingsAdapterTest();
        TerlConf.Outcome out = fresh.sync(copied);
        assertEquals(out.errors + "\n" + copied, TerlConf.Kind.APPLIED, out.kind);
        assertTrue(dockRows(fresh.store.current().of(DockLayoutKind.HOME)).isEmpty());
        // Taken in the other order the result is the same.
        DockLayoutSettingsAdapterTest other = new DockLayoutSettingsAdapterTest();
        assertEquals(TerlConf.Kind.APPLIED, other.sync("bar.home.row.1 = default\nbar.home.row.2 = default\n").kind);
        assertTrue(dockRows(other.store.current().of(DockLayoutKind.HOME)).isEmpty());
    }

    @Test
    public void readReflectsChangedShippedSettingsWithoutDockWrite() {
        final boolean[] statusInDock = {true};
        final Runnable[] watcher = {null};
        DockLayoutStore watched = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(); }
            @Override public void write(Map<String, String> lines) { throw new AssertionError("nothing is stored"); }
        }, new com.termux.app.controlbar.dock.DockShippedLayouts.Source() {
            @NonNull @Override public DockLayouts layouts() {
                return shipped(statusInDock[0]);
            }
            @Override public void watch(@NonNull Runnable changed) { watcher[0] = changed; }
        }, Runnable::run);
        SettingsRegistry reg = new SettingsRegistry(which -> new InMemorySettingStore(),
            Collections.<SettingDeclaration>emptyList(),
            Collections.<com.termux.shared.termux.settings.registry.SettingAdapter>singletonList(
                new DockLayoutSettingsAdapter(watched)));
        String before = reg.get("bar.home.row.1");
        assertNotNull(watcher[0]);
        statusInDock[0] = false;
        watcher[0].run();
        String after = com.termux.app.controlbar.dock.DockLayoutText.format(
            shipped(false)).get("bar.home.row.1");
        assertFalse(after.equals(before));
        assertEquals(after, reg.get("bar.home.row.1"));
        assertEquals(held(shipped(false)), watched.current());
        assertFalse(watched.stored());
    }

    @Test
    public void failedLinuxAppsResetRefusesFile() {
        final boolean[] refuse = {false};
        Map<String, String> held = new LinkedHashMap<>();
        DockLayoutStore own = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(held); }
            @Override public void write(Map<String, String> lines) {
                if (refuse[0]) throw new IllegalStateException("disk full");
                held.clear();
                held.putAll(lines);
            }
        }, () -> shipped(true), Runnable::run);
        SettingsRegistry reg = new SettingsRegistry(which -> new InMemorySettingStore(),
            Collections.<SettingDeclaration>emptyList(),
            Collections.<com.termux.shared.termux.settings.registry.SettingAdapter>singletonList(
                new DockLayoutSettingsAdapter(own)));
        assertTrue(SettingsFile.apply("bar.linux_apps.cells = 12\n", reg).ok);
        DockLayouts before = own.current();
        assertFalse(before.isLinked());
        Map<String, String> lines = own.storedLines();
        refuse[0] = true;
        SettingsFile.Applied applied = SettingsFile.apply("bar.linux_apps = default\n", reg);
        assertFalse(applied.ok);
        assertFalse(applied.errors.isEmpty());
        assertEquals(before, own.current());
        assertEquals(lines, own.storedLines());
        // Storage also holds the layout format marker, which storedLines() leaves out.
        Map<String, String> heldLayout = new LinkedHashMap<>(held);
        heldLayout.remove("format");
        assertEquals(lines, heldLayout);
        assertNotNull(reg.set("bar.linux_apps", "default").refusal());
        assertNotNull(own.reset(DockLayoutKind.LINUX_APPS));
        assertEquals(before, own.current());
    }

    @Test
    public void editingTerminalAfterShippedHomeChangesKeepsHomeUnstored() {
        final boolean[] statusInDock = {true};
        Map<String, String> held = new LinkedHashMap<>();
        DockLayoutStore own = new DockLayoutStore(new DockLayoutStore.Storage() {
            @Override public Map<String, String> read() { return new LinkedHashMap<>(held); }
            @Override public void write(Map<String, String> lines) { held.clear(); held.putAll(lines); }
        }, () -> shipped(statusInDock[0]), Runnable::run);
        DockLayoutSettingsAdapter mine = new DockLayoutSettingsAdapter(own);
        SettingsRegistry reg = new SettingsRegistry(which -> new InMemorySettingStore(),
            Collections.<SettingDeclaration>emptyList(),
            Collections.<com.termux.shared.termux.settings.registry.SettingAdapter>singletonList(mine));
        statusInDock[0] = false;
        assertNull(reg.set("bar.terminal.row_height", "40").refusal());
        assertFalse(own.isStored(DockLayoutKind.HOME));
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(shipped(false).of(DockLayoutKind.HOME)),
            own.current().of(DockLayoutKind.HOME));
    }
}
