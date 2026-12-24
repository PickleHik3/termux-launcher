package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.launcher.AppOpen;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.x11.X11Apps;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rows the palette leads with from the Trmx control bar's search (#435, Trmx decisions
 * 2026-11-28): the sections, their order and the filter (moved from the retired bar search), the
 * words at a row's end, and the rows the Trmx host runs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CommandPaletteTrmxSetTest {

    private static final int NO_LIMIT = Integer.MAX_VALUE;

    private static LauncherAppEntry android(String label) {
        return new LauncherAppEntry(new AppRef("com.example." + label.toLowerCase(), "Main"), label, null);
    }

    private static LauncherAppEntry linux(String label) {
        return new LauncherAppEntry(X11Apps.ref(label.toLowerCase() + ".desktop"), label, null);
    }

    private static LauncherAppEntry terminal() {
        return new LauncherAppEntry(LauncherEntries.terminal(), "Terminal", null);
    }

    private static LauncherAppEntry display() {
        return new LauncherAppEntry(LauncherEntries.display(), "Display", null);
    }

    private static LauncherAppEntry assistant() {
        return new LauncherAppEntry(LauncherEntries.assistant(), "Assistant", null);
    }

    private static final Map<String, Double> NO_USAGE = Collections.emptyMap();
    private static final Map<String, CommandPaletteQueryMemory.Remembered> NO_MEMORY =
        Collections.emptyMap();
    private static final CommandPaletteTrmxSet.WindowOpen NONE_OPEN = (target, entry) -> false;

    private static CommandPaletteFilter.Entry action(String tool, String title) {
        return new CommandPaletteFilter.Entry(tool, title, "", "pane",
            Collections.<String>emptyList(), true, null, false, LauncherToolRegistry.ToolRisk.LOW);
    }

    private static CommandPaletteFilter.Entry contact(String name) {
        return new CommandPaletteFilter.Entry(LauncherToolRegistry.TOOL_CONTACT_OPEN, name, "",
            TerminalCommandPalette.CATEGORY_CONTACTS, Collections.<String>emptyList(), true, null,
            false, LauncherToolRegistry.ToolRisk.LOW, null);
    }

    private static List<CommandPaletteRanking.Candidate> others(String query,
                                                                CommandPaletteFilter.Entry... entries) {
        List<CommandPaletteRanking.Candidate> out = new ArrayList<>();
        for (CommandPaletteFilter.Entry entry : entries) {
            out.add(new CommandPaletteRanking.Candidate(entry,
                TerminalCommandPalette.CATEGORY_CONTACTS.equals(entry.category)
                    ? CommandPaletteRanking.Source.CONTACT : CommandPaletteRanking.Source.ACTION,
                CommandPaletteFilter.score(entry, query)));
        }
        return out;
    }

    private static List<CommandPaletteFilter.Entry> found(List<LauncherAppEntry> apps, String query,
                                                          boolean editLook,
                                                          List<CommandPaletteRanking.Candidate> others,
                                                          Map<String, Double> appUsage,
                                                          Map<String, Double> rowUsage, int limit) {
        return CommandPaletteTrmxSet.rankSearch(RuntimeEnvironment.getApplication(), apps, query,
            editLook, others, appUsage, rowUsage, NO_MEMORY, NONE_OPEN,
            Collections.<String, String>emptyMap(), limit, new HashMap<String, LauncherAppEntry>());
    }

    private static List<String> search(List<LauncherAppEntry> apps, String query, boolean editLook,
                                       List<CommandPaletteRanking.Candidate> others,
                                       Map<String, Double> appUsage, Map<String, Double> rowUsage,
                                       int limit) {
        List<String> out = new ArrayList<>();
        for (CommandPaletteFilter.Entry entry
            : found(apps, query, editLook, others, appUsage, rowUsage, limit)) out.add(entry.title);
        return out;
    }

    @Test
    public void aTypedQueryIsOneListOfAppsActionsAndContactsWithNoHeaders() {
        List<LauncherAppEntry> catalogue = Arrays.asList(android("Maps"), linux("Mapper"), terminal());
        List<CommandPaletteFilter.Entry> rows = found(catalogue, "map", false,
            others("map", action("pane.map", "Map pane"), contact("Mapleton")),
            NO_USAGE, NO_USAGE, NO_LIMIT);
        List<String> titles = new ArrayList<>();
        for (CommandPaletteFilter.Entry entry : rows) {
            assertNotNull("a row, never a header", entry.toolName);
            titles.add(entry.title);
        }
        assertTrue(titles.containsAll(Arrays.asList("Maps", "Mapper", "Map pane", "Mapleton")));
        assertFalse("only matches are listed", titles.contains("Terminal"));
    }

    @Test
    public void matchLevelThenUsageAndAMoreUsedWeakerMatchNeverJumpsAStrongerOne() {
        LauncherAppEntry maps = android("Maps");
        LauncherAppEntry atlasMapper = android("Atlas Mapper");
        LauncherAppEntry geoMaps = android("Geo Maps");
        List<LauncherAppEntry> catalogue = Arrays.asList(atlasMapper, geoMaps, maps);
        assertEquals("Maps", search(catalogue, "maps", false, new ArrayList<>(), NO_USAGE, NO_USAGE,
            NO_LIMIT).get(0));
        // Heavy use of the weaker matches does not lift them above the exact one.
        Map<String, Double> appUsage = new HashMap<>();
        appUsage.put(geoMaps.appRef.stableId(), 50.0);
        appUsage.put(atlasMapper.appRef.stableId(), 90.0);
        assertEquals("Maps", search(catalogue, "maps", false, new ArrayList<>(), appUsage, NO_USAGE,
            NO_LIMIT).get(0));
        // Within one level the more used app leads.
        LauncherAppEntry mapsOne = android("Maps One");
        LauncherAppEntry mapsTwo = android("Maps Two");
        Map<String, Double> used = Collections.singletonMap(mapsTwo.appRef.stableId(), 4.0);
        assertEquals("Maps Two", search(Arrays.asList(mapsOne, mapsTwo), "maps", false,
            new ArrayList<>(), used, NO_USAGE, NO_LIMIT).get(0));
        // An action's palette runs count the same way against an equal match; row 0 is what
        // Enter runs.
        CommandPaletteFilter.Entry pane = action("pane.maps", "Maps pane");
        List<CommandPaletteFilter.Entry> mixed = found(Collections.singletonList(android("Maps Go")),
            "maps", false, others("maps", pane), NO_USAGE,
            Collections.singletonMap(CommandPaletteActionStats.keyFor(pane), 3.0), NO_LIMIT);
        assertEquals("Maps pane", mixed.get(0).title);
    }

    @Test
    public void theTotalCapHoldsAcrossKindsAndAppearanceLeadsWithinIt() {
        List<LauncherAppEntry> catalogue = Arrays.asList(android("Edit1"), android("Edit2"),
            linux("Edit3"), android("Edit4"));
        assertEquals(3, search(catalogue, "edit", false,
            others("edit", action("a.edit", "Edit action")), NO_USAGE, NO_USAGE, 3).size());
        List<CommandPaletteFilter.Entry> withLook = found(catalogue, "edit", true,
            new ArrayList<>(), NO_USAGE, NO_USAGE, 3);
        assertEquals(3, withLook.size());
        assertEquals(CommandPaletteTrmxSet.TOOL_EDIT_LOOK, withLook.get(0).toolName);
    }

    /** The palette is the launcher: its own Android entry is never offered, its Terminal is. */
    @Test
    public void theLauncherItselfIsNeverARowButItsTerminalIs() {
        Context context = RuntimeEnvironment.getApplication();
        LauncherAppEntry itself = new LauncherAppEntry(
            new AppRef(context.getPackageName(), "Launcher"), "Termux:Launcher", null);
        List<String> rows = search(Arrays.asList(itself, terminal(), android("Termius")), "ter",
            false, new ArrayList<>(), NO_USAGE, NO_USAGE, NO_LIMIT);
        assertEquals(new java.util.HashSet<>(Arrays.asList("Terminal", "Termius")), new java.util.HashSet<>(rows));
        assertTrue(CommandPaletteTrmxSet.isLauncherItself(context, itself));
        assertFalse(CommandPaletteTrmxSet.isLauncherItself(context, terminal()));
    }

    @Test
    public void nothingMatchingListsNothingAndAppearanceIsOfferedOnlyWhenAsked() {
        List<LauncherAppEntry> catalogue = Arrays.asList(android("Maps"), terminal());
        assertTrue(search(catalogue, "zzzz", true, new ArrayList<>(), NO_USAGE, NO_USAGE, NO_LIMIT)
            .isEmpty());
        assertEquals(2, search(Collections.singletonList(android("Editor")), "edit", true,
            new ArrayList<>(), NO_USAGE, NO_USAGE, NO_LIMIT).size());
        assertEquals(1, search(Collections.singletonList(android("Editor")), "edit", false,
            new ArrayList<>(), NO_USAGE, NO_USAGE, NO_LIMIT).size());
        assertFalse(CommandPaletteTrmxSet.offersEditLook("e"));
        assertFalse(CommandPaletteTrmxSet.offersEditLook("editor"));
        assertFalse(CommandPaletteTrmxSet.offersEditLook("maps"));
    }

    /** The right-side words: Open the drawer, New window, Open; a plain launch says nothing. */
    @Test
    public void aRowsEndSaysWhatItsTapDoes() {
        Context context = RuntimeEnvironment.getApplication();
        CommandPaletteTrmxSet.WindowOpen open = (target, entry) -> !"Gimp".equals(entry.label);
        assertEquals("Open the drawer", text(context, row(CommandPaletteTrmxSet.Section.ALL_APPS, null), open));
        assertEquals("Open", text(context, row(CommandPaletteTrmxSet.Section.TERMINAL, terminal()), open));
        assertEquals("New window", text(context, row(CommandPaletteTrmxSet.Section.TERMINAL, terminal()),
            (target, entry) -> false));
        assertEquals("Open", text(context, row(CommandPaletteTrmxSet.Section.LINUX, linux("Firefox")), open));
        assertEquals("", text(context, row(CommandPaletteTrmxSet.Section.LINUX, linux("Gimp")), open));
        assertEquals("", text(context, row(CommandPaletteTrmxSet.Section.ANDROID, android("Maps")), open));
        assertEquals("", text(context, row(CommandPaletteTrmxSet.Section.TERMINAL, assistant()), open));
    }

    @Test
    public void anAppRowIsAnAppRowEndingInItsHint() {
        Context context = RuntimeEnvironment.getApplication();
        CommandPaletteFilter.Entry gimp = CommandPaletteTrmxSet.entryFor(context,
            row(CommandPaletteTrmxSet.Section.LINUX, linux("Gimp")), "", Collections.emptyMap());
        assertTrue(gimp.isAppRow());
        assertTrue("held to bind a key, as every app row", TerminalCommandPalette.isBindable(gimp));
        assertEquals(LauncherToolRegistry.TOOL_APP_LAUNCH, gimp.toolName);
        assertEquals("a plain launch shows no ledger marker", "", gimp.shortcutLabel());
        CommandPaletteFilter.Entry term = CommandPaletteTrmxSet.entryFor(context,
            row(CommandPaletteTrmxSet.Section.TERMINAL, terminal()), "Open",
            Collections.singletonMap(LauncherEntries.terminal().stableId(), "ctrl+alt+t"));
        assertEquals("the words win over the chord", "Open", term.shortcutLabel());
        assertEquals(CommandPaletteTrmxSet.CATEGORY_TERMINAL, term.category);
        assertTrue(term.isAppRow());
        assertEquals("Android apps", TerminalCommandPalette.categoryLabel(context,
            CommandPaletteTrmxSet.CATEGORY_ANDROID_APPS));
        assertEquals("v1's app rows keep their marker", "app",
            TerminalCommandPalette.appEntry(context, android("Maps"), Collections.emptyMap()).shortcutLabel());
    }

    @Test
    public void theTrmxHostRunsEditLookAllAppsAndEveryAppRow() {
        Context context = RuntimeEnvironment.getApplication();
        RecordingHost host = new RecordingHost();
        LauncherAppEntry firefox = linux("Firefox");
        CommandPaletteTrmxSet.AppLookup apps =
            id -> firefox.appRef.stableId().equals(id) ? firefox : null;

        assertTrue(CommandPaletteTrmxSet.runHostRow(CommandPaletteTrmxSet.entryFor(context,
            row(CommandPaletteTrmxSet.Section.EDIT_LOOK, null), "", Collections.emptyMap()), host, apps));
        assertTrue(CommandPaletteTrmxSet.runHostRow(CommandPaletteTrmxSet.entryFor(context,
            row(CommandPaletteTrmxSet.Section.ALL_APPS, null), "", Collections.emptyMap()), host, apps));
        assertTrue(CommandPaletteTrmxSet.runHostRow(CommandPaletteTrmxSet.entryFor(context,
            row(CommandPaletteTrmxSet.Section.LINUX, firefox), "", Collections.emptyMap()), host, apps));
        // The strip's app chips are v1 app rows; they open the same way.
        assertTrue(CommandPaletteTrmxSet.runHostRow(
            TerminalCommandPalette.appEntry(context, firefox, Collections.emptyMap()), host, apps));
        assertEquals(Arrays.asList("edit", "drawer", "open Firefox", "open Firefox"), host.calls);

        assertFalse("an app gone from the catalogue goes to the dispatcher",
            CommandPaletteTrmxSet.runHostRow(TerminalCommandPalette.appEntry(context, android("Maps"),
                Collections.emptyMap()), host, apps));
        assertTrue(CommandPaletteShape.dismissesInPlace(CommandPaletteTrmxSet.TOOL_ALL_APPS));
    }

    @Test
    public void offTheDesktopAnAppRowGoesToTheDispatchersLaunch() {
        Context context = RuntimeEnvironment.getApplication();
        RecordingHost host = new RecordingHost();
        host.desktop = false;
        LauncherAppEntry firefox = linux("Firefox");
        CommandPaletteTrmxSet.AppLookup apps =
            id -> firefox.appRef.stableId().equals(id) ? firefox : null;

        assertFalse("v1 launches through app.launch, as before", CommandPaletteTrmxSet.runHostRow(
            TerminalCommandPalette.appEntry(context, firefox, Collections.emptyMap()), host, apps));
        assertTrue(host.calls.isEmpty());
    }

    private static CommandPaletteTrmxSet.Row row(CommandPaletteTrmxSet.Section section, LauncherAppEntry entry) {
        return new CommandPaletteTrmxSet.Row(section, entry);
    }

    private static String text(Context context, CommandPaletteTrmxSet.Row row,
                               CommandPaletteTrmxSet.WindowOpen open) {
        return CommandPaletteTrmxSet.hintText(context, CommandPaletteTrmxSet.hintOf(row, open));
    }

    private static final class RecordingHost implements CommandPaletteTrmxHost {
        final List<String> calls = new ArrayList<>();
        boolean desktop = true;

        @Override public boolean desktopOn() { return desktop; }

        @Override public void open(@NonNull LauncherAppEntry entry) { calls.add("open " + entry.label); }

        @Override public void openEditMode() { calls.add("edit"); }

        @Override public void openDrawer() { calls.add("drawer"); }

        @Override public boolean windowOpen(@NonNull AppOpen.Target target, @NonNull LauncherAppEntry entry) {
            assertNotNull(target);
            return false;
        }
    }

    private static List<CommandPaletteRanking.Candidate> windowRows(String query, int count,
                                                                    String namedAt3) {
        final List<CommandPalettePlaceHost.Window> windows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int workspace = i % 5 + 1;
            String title = i == 2 && namedAt3 != null ? namedAt3 : "Terminal \u00b7 Workspace " + workspace;
            windows.add(new CommandPalettePlaceHost.Window(100 + i, title, workspace, i == 0));
        }
        CommandPaletteTrmxHost host = new CommandPaletteTrmxHost() {
            @Override public List<CommandPalettePlaceHost.Window> windows() {
                return windows;
            }
        };
        List<CommandPaletteRanking.Candidate> out = CommandPaletteRanking.actionCandidates(
            CommandPalettePlaceRows.rows(RuntimeEnvironment.getApplication(), host), query);
        CommandPaletteRanking.markWindows(out);
        return out;
    }

    @Test
    public void manyWindowsNeverFloodASearchAndTheAppAndActionComeFirst() {
        List<CommandPaletteRanking.Candidate> others = windowRows("ter", 18, null);
        CommandPaletteFilter.Entry terminalAction = action("pane.terminal", "Terminal settings");
        others.addAll(others("ter", terminalAction));
        List<CommandPaletteFilter.Entry> rows = found(Collections.singletonList(terminal()), "ter",
            false, others, NO_USAGE, NO_USAGE, 20);
        assertEquals("Terminal", rows.get(0).title);
        assertEquals("Terminal settings", rows.get(1).title);
        int windows = 0;
        java.util.Set<String> subtitles = new java.util.HashSet<>();
        for (CommandPaletteFilter.Entry entry : rows) {
            if (!CommandPalettePlaceRows.CATEGORY_WINDOWS.equals(entry.category)) continue;
            windows++;
            assertTrue(subtitles.add(entry.title));
        }
        assertEquals(CommandPaletteTrmxSet.MAX_WINDOW_ROWS, windows);
    }

    /** Review P2: window usage never lifts a window over an app or action it ties with. */
    @Test
    public void windowUsageDoesNotBeatAnEqualAppOrActionAndTheFrontWindowSurvivesTheCap() {
        List<CommandPaletteRanking.Candidate> others = windowRows("ter", 18, null);
        CommandPaletteFilter.Entry front = others.get(0).entry;
        java.util.Map<String, Double> rowUsage = new java.util.HashMap<>();
        for (int i = 1; i < others.size(); i++)
            rowUsage.put(CommandPaletteActionStats.keyFor(others.get(i).entry), 50.0);
        CommandPaletteFilter.Entry terminalAction = action("pane.terminal", "Terminal settings");
        others.addAll(others("ter", terminalAction));
        List<CommandPaletteFilter.Entry> rows = found(Collections.singletonList(terminal()), "ter",
            false, others, NO_USAGE, rowUsage, 20);
        assertEquals("Terminal", rows.get(0).title);
        assertEquals("Terminal settings", rows.get(1).title);
        assertSame("the window in front leads the windows", front, rows.get(2));
    }

    /** Night 2026-12-04 (L669): a window's prefix match never lifts it over "Go to Terminal". */
    @Test
    public void aLooserActionMatchStillComesBeforeEveryWindowRow() {
        List<CommandPaletteRanking.Candidate> others = windowRows("ter", 18, null);
        CommandPaletteFilter.Entry front = others.get(0).entry;
        others.addAll(others("ter", action("pane.terminal", "Go to Terminal")));
        List<CommandPaletteFilter.Entry> rows = found(Collections.singletonList(terminal()), "ter",
            false, others, NO_USAGE, NO_USAGE, 20);
        assertEquals("Terminal", rows.get(0).title);
        assertEquals("Go to Terminal", rows.get(1).title);
        assertSame("the window in front leads the windows", front, rows.get(2));
        assertEquals(2 + CommandPaletteTrmxSet.MAX_WINDOW_ROWS, rows.size());
    }

    /** A remembered window never jumps ahead of matching apps and actions; the exact one survives the cap. */
    @Test
    public void aRememberedWindowStaysAfterMatchesAndAnExactWindowSurvivesTheCap() {
        List<CommandPaletteRanking.Candidate> others = windowRows("ter", 18, null);
        CommandPaletteFilter.Entry picked = others.get(7).entry;
        others.addAll(others("ter", action("pane.terminal", "Go to Terminal")));
        Map<String, CommandPaletteQueryMemory.Remembered> memory = new HashMap<>();
        memory.put(CommandPaletteActionStats.keyFor(picked),
            new CommandPaletteQueryMemory.Remembered(5.0, 1000L));
        List<CommandPaletteFilter.Entry> rows = CommandPaletteTrmxSet.rankSearch(
            RuntimeEnvironment.getApplication(), Collections.singletonList(terminal()), "ter", false,
            others, NO_USAGE, NO_USAGE, memory, NONE_OPEN, Collections.<String, String>emptyMap(), 20,
            new HashMap<String, LauncherAppEntry>());
        assertEquals("Terminal", rows.get(0).title);
        assertEquals("Go to Terminal", rows.get(1).title);
        assertSame("the remembered window leads the windows only", picked, rows.get(2));
        // An exact name behind three partial matches is not cut by the cap.
        List<CommandPaletteFilter.Entry> exact = found(Collections.<LauncherAppEntry>emptyList(),
            "build box", false, windowRows("build box", 18, "Build box"), NO_USAGE, NO_USAGE, 20);
        assertEquals("Build box", exact.get(0).title);
    }

    @Test
    public void aWorkspaceNumberFindsItsWindowAndANamedWindowItsName() {
        List<CommandPaletteFilter.Entry> byWorkspace = found(Collections.<LauncherAppEntry>emptyList(),
            "workspace 4", false, windowRows("workspace 4", 18, null), NO_USAGE, NO_USAGE, 20);
        assertFalse(byWorkspace.isEmpty());
        for (CommandPaletteFilter.Entry entry : byWorkspace)
            assertTrue(entry.title.endsWith("Workspace 4"));
        List<CommandPaletteFilter.Entry> byName = found(Collections.<LauncherAppEntry>emptyList(),
            "build box", false, windowRows("build box", 18, "Build box"), NO_USAGE, NO_USAGE, 20);
        assertEquals(1, byName.size());
        assertEquals("Build box", byName.get(0).title);
    }

    @Test
    public void thePhonesSettingsAreNamedApartFromTrmxs() {
        Context context = RuntimeEnvironment.getApplication();
        org.robolectric.util.ReflectionHelpers.setStaticField(CommandPaletteTrmxSet.class,
            "sAndroidSettings", java.util.Optional.of(
                new android.content.ComponentName("com.android.settings", "Main")));
        try {
            LauncherAppEntry settings =
                new LauncherAppEntry(new AppRef("com.android.settings", "Main"), "Settings", null);
            for (String typed : new String[] {"settings", "android set"}) {
                List<String> titles = new ArrayList<>();
                for (CommandPaletteFilter.Entry entry : CommandPaletteTrmxSet.rankSearch(context,
                    Arrays.asList(android("Notes"), settings), typed, false,
                    CommandPaletteRanking.actionCandidates(Collections.singletonList(
                        action("app.open_settings", "Trmx settings")), typed),
                    NO_USAGE, NO_USAGE, NO_MEMORY, NONE_OPEN, Collections.emptyMap(), NO_LIMIT,
                    new HashMap<>())) titles.add(entry.title);
                assertEquals(typed, "Android Settings", titles.get(0));
                if (typed.equals("settings")) assertTrue(titles.contains("Trmx settings"));
            }
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(CommandPaletteTrmxSet.class,
                "sAndroidSettings", null);
        }
    }
}
