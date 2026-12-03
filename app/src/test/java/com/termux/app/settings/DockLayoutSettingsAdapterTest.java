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

    private final Map<String, String> file = new LinkedHashMap<>();
    private final DockLayoutStore store = new DockLayoutStore(new DockLayoutStore.Storage() {
        @Override public Map<String, String> read() { return new LinkedHashMap<>(file); }
        @Override public void write(Map<String, String> lines) {
            file.clear();
            file.putAll(lines);
        }
    }, () -> DockLayoutDefaults.shipped(true, false, false), Runnable::run);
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

    @Test
    public void aFileWithAButtonARowCellsAndFollowAppliesAndReadsBackFromTheStore() {
        TerlConf.Outcome out = sync("# my dock\n" + BUTTON + "bar.terminal.cells = 12\n" + ROW2
            + "bar.terminal.row.2.show = keyboard down\nbar.linux_apps = follow\n");
        assertEquals(out.errors.toString(), TerlConf.Kind.APPLIED, out.kind);
        DockLayouts layouts = store.current();
        assertEquals(12, layouts.of(DockLayoutKind.TERMINAL).cells());
        assertEquals(2, layouts.of(DockLayoutKind.TERMINAL).rows().size());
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
    public void aRowThatCannotBeReadRefusesTheWholeFileAndNamesTheLine() {
        TerlConf.Outcome out = sync(BUTTON + "bar.terminal.cells = 12\nbar.terminal.row.2 = esc*20\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(1, out.errors.size());
        assertTrue(out.errors.get(0), out.errors.get(0).startsWith("line 3: "));
        assertFalse(store.stored());
        assertTrue(file.isEmpty());
    }

    @Test
    public void aRowThatUsesAButtonBeforeItIsDefinedPassesTheCheckButIsRefusedWhenSavedAndRollsBack() {
        TerlConf.Outcome out = sync("bar.terminal.cells = 12\n" + ROW2 + BUTTON);
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertEquals(1, out.errors.size());
        assertTrue(out.errors.get(0), out.errors.get(0).startsWith("line 2: "));
        assertTrue(out.errors.get(0), out.errors.get(0).contains("gs"));
        // Rolled back: the first line is undone too, and nothing is kept as the user's own.
        assertFalse(store.stored());
        assertEquals(DockLayoutDefaults.shipped(true, false, false), store.current());
    }

    @Test
    public void widenedCellsComeBeforeTheRowsThatUseThem() {
        String wide = ". . . . . . . . . . . esc";
        assertEquals(TerlConf.Kind.APPLIED, sync("bar.terminal.cells = 12\nbar.terminal.row.2 = " + wide + "\n").kind);
        assertEquals(12, store.current().of(DockLayoutKind.TERMINAL).cells());
        assertEquals(2, store.current().of(DockLayoutKind.TERMINAL).rows().size());
        store.resetAll();
        TerlConf.Outcome out = sync("bar.terminal.row.2 = " + wide + "\nbar.terminal.cells = 12\n# again\n");
        assertEquals(TerlConf.Kind.FAILED, out.kind);
        assertTrue(out.errors.get(0), out.errors.get(0).startsWith("line 1: "));
        assertFalse(store.stored());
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
        }, () -> DockLayoutDefaults.shipped(true, false, false), Runnable::run);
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
        assertNull(registry.set("bar.linux_apps", "own").refusal());
        assertNull(registry.set("bar.linux_apps", "follow terminal").refusal());
        assertTrue(store.current().isLinked());
        assertNull(registry.set("bar.linux_apps", "own").refusal());
        assertFalse(store.current().isLinked());
        assertNotNull(registry.set("bar.linux_apps", "sideways").refusal());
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
}
