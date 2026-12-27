package com.termux.app.terminal;

import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

/**
 * The synonym, settings and guide rows: under the direct matches, only on a strong match, capped,
 * none of the last two for {@code >}, and a remembered pick first.
 */
public class CommandPaletteExtrasTest {

    private static final CommandPaletteExtras.Labels LABELS =
        new CommandPaletteExtras.Labels("Settings", "Edit mode", "Guide");
    private static final Map<String, CommandPaletteQueryMemory.Remembered> NO_MEMORY =
        Collections.emptyMap();

    private static CommandPaletteFilter.Entry action(String tool, String title) {
        return new CommandPaletteFilter.Entry(tool, title, "", "pane",
            Collections.<String>emptyList(), true, null, false, LauncherToolRegistry.ToolRisk.LOW);
    }

    private static final CommandPaletteFilter.Entry SPLIT = action("pane.split", "Split pane");
    private static final CommandPaletteFilter.Entry BIGGER =
        action("terminal.font_size_increase", "Increase font size");
    private static final List<CommandPaletteFilter.Entry> ACTIONS = Arrays.asList(SPLIT, BIGGER);

    private static CommandPaletteExtras.Setting setting(String title, String summary,
                                                        String... phrases) {
        return new CommandPaletteExtras.Setting(title, summary, Arrays.asList(phrases),
            "Workspace", title, false, title);
    }

    private static CommandPaletteExtras.Section section(String path, String... asked) {
        return new CommandPaletteExtras.Section(path.substring(path.lastIndexOf('›') + 1).trim(),
            path, path, Arrays.asList(asked));
    }

    private static CommandPaletteExtras.Index index() {
        Map<String, List<List<String>>> synonyms = new HashMap<>();
        synonyms.put("pane.split",
            CommandPalettePhrases.phrases(Arrays.asList("side by side", "two terminals")));
        synonyms.put("terminal.font_size_increase",
            CommandPalettePhrases.phrases(Arrays.asList("text too small")));
        return new CommandPaletteExtras.Index(synonyms, Arrays.asList(
            setting("Scrollback", "How many lines the terminal keeps", "I lose old output"),
            setting("Dock opacity", "How see-through the Dock is"),
            setting("Dock blur", "Blur behind the Dock"),
            setting("Dock layout", "Where the Dock sits"),
            setting("Dock hints", "Hints on the Dock")),
            Arrays.asList(
                section("The Dock", "how do I move my dock"),
                section("The Dock › Dock folders", "group apps in a folder"),
                section("The Dock › Dock sizes")),
            new com.termux.app.PaletteSearchSources()::titleRanks,
            query -> Collections.emptyList());
    }

    private static List<String> titles(List<CommandPaletteFilter.Entry> rows) {
        List<String> titles = new ArrayList<>();
        for (CommandPaletteFilter.Entry row : rows) titles.add(row.title);
        return titles;
    }

    private static List<String> search(String query, CommandPaletteFilter.Entry... direct) {
        return titles(CommandPaletteExtras.extend(Arrays.asList(direct), ACTIONS, index(), query,
            false, LABELS, NO_MEMORY));
    }

    @Test
    public void directMatchesStayOnTopInTheirOrder() {
        assertEquals(Arrays.asList("Docker", "Dock it", "Dock opacity", "Dock blur", "Dock layout",
            "The Dock", "Dock folders"),
            search("dock", action("a", "Docker"), action("b", "Dock it")));
    }

    @Test
    public void synonymsAndComplaintsFindTheirRows() {
        assertEquals(Collections.singletonList("Split pane"), search("two term"));
        assertEquals(Collections.singletonList("Scrollback"), search("lose old output"));
        assertEquals(Collections.singletonList("Dock folders"), search("group apps"));
    }

    @Test
    public void weakMatchesShowNothing() {
        // A common word from the middle of a phrase, one summary word, and too few letters.
        assertEquals(Collections.emptyList(), search("side"  + "s"));
        assertEquals(Collections.emptyList(), search("small"));
        assertEquals(Collections.emptyList(), search("lines"));
        assertEquals(Collections.emptyList(), search("two walls"));
        assertEquals(Collections.emptyList(), search("do"));
    }

    @Test
    public void editModesOwnRowStaysOutBesideItsAction() {
        CommandPaletteExtras.Index door = new CommandPaletteExtras.Index(Collections.emptyMap(),
            Collections.singletonList(new CommandPaletteExtras.Setting("Edit mode", "",
                Collections.emptyList(), "Edit mode", "Edit mode", true, "door")),
            Collections.emptyList(), new com.termux.app.PaletteSearchSources()::titleRanks,
            query -> Collections.emptyList());
        assertEquals(Collections.singletonList("Edit mode"), titles(CommandPaletteExtras.extend(
            Collections.singletonList(action("edit_mode.open", "Edit mode")), ACTIONS, door,
            "edit mode", false, LABELS, NO_MEMORY)));
    }

    /** Two words found somewhere in a long sentence, or apart in a summary, are not a match. */
    @Test
    public void wordsLostInALongSentenceMatchNothing() {
        CommandPaletteExtras.Index prose = new CommandPaletteExtras.Index(Collections.emptyMap(),
            Collections.singletonList(setting("One Linux app at a time",
                "Opens each app full size. You can still split or float it yourself.",
                "stop putting linux apps side by side")),
            Arrays.asList(
                section("Fitting characters",
                    "why are chinese characters bigger than the english text"),
                section("Runtime notes", "the AI is too slow on my device")),
            new com.termux.app.PaletteSearchSources()::titleRanks,
            query -> Collections.emptyList());
        for (String query : Arrays.asList("side by side", "bigger text", "too slow",
            "opens yourself")) {
            assertEquals(query, Collections.emptyList(), titles(CommandPaletteExtras.extend(
                Collections.emptyList(), ACTIONS, prose, query, false, LABELS, NO_MEMORY)));
        }
    }

    @Test
    public void anActionAlreadyListedIsNotListedAgain() {
        assertEquals(Collections.singletonList("Split pane"), search("two terminals", SPLIT));
    }

    @Test
    public void actionsOnlyGetsNoSettingsOrGuide() {
        assertEquals(Collections.emptyList(), titles(CommandPaletteExtras.extend(
            Collections.emptyList(), ACTIONS, index(), "dock", true, LABELS, NO_MEMORY)));
        assertEquals(Collections.singletonList("Split pane"), titles(CommandPaletteExtras.extend(
            Collections.emptyList(), ACTIONS, index(), "side by side", true, LABELS, NO_MEMORY)));
    }

    @Test
    public void rowsAlikeInTitleAndEndSayWhereTheyLead() {
        CommandPaletteExtras.Index twins = new CommandPaletteExtras.Index(
            Collections.emptyMap(), Arrays.asList(
                new CommandPaletteExtras.Setting("Tint", "", Collections.emptyList(),
                    "Edit mode › Dock", "a", true, "a"),
                new CommandPaletteExtras.Setting("Tint", "", Collections.emptyList(),
                    "Edit mode › Home", "b", true, "b")),
            Collections.emptyList(), new com.termux.app.PaletteSearchSources()::titleRanks,
            query -> Collections.emptyList());
        List<CommandPaletteFilter.Entry> rows = CommandPaletteExtras.extend(
            Collections.emptyList(), ACTIONS, twins, "tint", false, LABELS, NO_MEMORY);
        assertEquals("Edit mode · Dock", rows.get(0).hint);
        assertEquals("Edit mode · Home", rows.get(1).hint);
    }

    @Test
    public void aPickedExtraRowComesFirstUnlessTheDirectPickIsHeavier() {
        CommandPaletteFilter.Entry direct = action("a", "Docker");
        List<CommandPaletteFilter.Entry> plain = CommandPaletteExtras.extend(
            Collections.singletonList(direct), ACTIONS, index(), "dock", false, LABELS,
            NO_MEMORY);
        String blur = CommandPaletteActionStats.keyFor(plain.get(2));
        Map<String, CommandPaletteQueryMemory.Remembered> memory = new HashMap<>();
        memory.put(blur, new CommandPaletteQueryMemory.Remembered(2, 10));
        assertEquals("Dock blur", CommandPaletteExtras.extend(Collections.singletonList(direct),
            ACTIONS, index(), "dock", false, LABELS, memory).get(0).title);
        memory.put(CommandPaletteActionStats.keyFor(direct),
            new CommandPaletteQueryMemory.Remembered(3, 10));
        assertEquals("Docker", CommandPaletteExtras.extend(Collections.singletonList(direct),
            ACTIONS, index(), "dock", false, LABELS, memory).get(0).title);
    }
}
