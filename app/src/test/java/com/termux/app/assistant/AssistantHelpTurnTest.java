package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

/** The guide tools a cloud model calls, and the sections an on-device answer carries. */
public class AssistantHelpTurnTest {
    /** s0 Dock, s1 Dock > Items, s2 Dock > Items > Sizes, s3 Wallpaper. */
    static final String INDEX = "{\"version\":1,\"sections\":["
        + "{\"page\":\"Dock.md\",\"title\":\"Dock\",\"path\":[\"The Dock\"],\"anchor\":\"the-dock\","
        + "\"asked\":[\"where are my apps\"],\"text\":\"The Dock stands at the bottom of every place. It holds apps.\"},"
        + "{\"page\":\"Dock.md\",\"title\":\"Dock\",\"path\":[\"The Dock\",\"Items\"],\"anchor\":\"items\","
        + "\"asked\":[\"put a Ctrl+C button on the dock\"],\"text\":\"Hold the Dock for edit mode, then tap + to add a button.\"},"
        + "{\"page\":\"Dock.md\",\"title\":\"Dock\",\"path\":[\"The Dock\",\"Items\",\"Sizes\"],\"anchor\":\"sizes\","
        + "\"asked\":[],\"text\":\"\"},"
        + "{\"page\":\"Wallpaper.md\",\"title\":\"Wallpaper\",\"path\":[\"Wallpaper\"],\"anchor\":\"wallpaper\","
        + "\"asked\":[\"change my background\"],\"text\":\"Pick a photo or a moving wallpaper. A video can play behind Home.\"}"
        + "]}";

    /** The tiny guide's relevance floor: it scores far below the real one. */
    static final double FLOOR = 1.0;

    private AssistantHelpTurn help;

    @Before
    public void setUp() throws Exception {
        help = new AssistantHelpTurn(GuideIndex.parse(INDEX), FLOOR);
    }

    @Test
    public void searchFindsASectionByTheWayItIsAsked() {
        String result = help.run(AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"change background\"}");
        assertTrue(result, result.startsWith("s3 | Wallpaper | Pick a photo"));
    }

    @Test
    public void searchRanksHeadingsAndAskedLinesFirstAndSaysWhenNothingMatches() throws Exception {
        List<GuideSearch.Hit> hits = new GuideSearch(GuideIndex.parse(INDEX)).search("button", 5);
        assertEquals(1, hits.get(0).section);
        assertEquals("No sections found.", help.run(AssistantHelpTurn.TOOL_SEARCH, "{\"query\":\"zebra\"}"));
    }

    @Test
    public void readGivesTheWholeSectionUnderItsHeadings() {
        assertEquals("The Dock > Items\nHold the Dock for edit mode, then tap + to add a button.",
            help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"s1\"}"));
        assertEquals(help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"s1\"}"),
            help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"1\"}"));
        assertTrue(help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"s2\"}").contains("list_sections"));
        assertEquals("No section with that id.", help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"s9\"}"));
        assertEquals("No section with that id.", help.run(AssistantHelpTurn.TOOL_READ, "not json"));
    }

    @Test
    public void pagesAndTheirSectionsAreListedByAnyNameOfThePage() {
        assertEquals("Dock: The Dock stands at the bottom of every place.\n"
                + "Wallpaper: Pick a photo or a moving wallpaper.",
            help.run(AssistantHelpTurn.TOOL_LIST_GUIDES, "{}"));
        String sections = "s0 | The Dock\ns1 | The Dock > Items\ns2 | The Dock > Items > Sizes";
        assertEquals(sections, help.run(AssistantHelpTurn.TOOL_LIST_SECTIONS, "{\"page\":\"Dock\"}"));
        assertEquals(sections, help.run(AssistantHelpTurn.TOOL_LIST_SECTIONS, "{\"page\":\"dock.md\"}"));
        assertEquals("No such page.", help.run(AssistantHelpTurn.TOOL_LIST_SECTIONS, "{\"page\":\"Nope\"}"));
    }

    @Test
    public void theToolsAreTheFourTheTurnAnswers() throws Exception {
        JSONArray tools = AssistantHelpTurn.tools();
        assertEquals(4, tools.length());
        for (int i = 0; i < tools.length(); i++) {
            String name = tools.getJSONObject(i).getJSONObject("function").getString("name");
            assertTrue(name, AssistantHelpTurn.isGuideTool(name));
            assertFalse(help.run(name, "{}").equals("Unknown tool."));
        }
        assertFalse(AssistantHelpTurn.isGuideTool("set_settings"));
        assertTrue(AssistantHelpTurn.namesGuideTool("{\"name\":\"read_section\",\"arguments\":"));
        assertFalse(AssistantHelpTurn.namesGuideTool("set_settings({\"changes\":[]})"));
        assertFalse(AssistantHelpTurn.namesGuideTool(null));
    }

    @Test
    public void excerptsCarryTheBestSectionsThatFitAndNothingWithoutAMatch() {
        String excerpts = help.excerpts("how do I add a button to the dock", 1000);
        assertTrue(excerpts, excerpts.startsWith(AssistantHelpTurn.LOCAL_EXCERPTS_LEAD));
        assertTrue(excerpts, excerpts.contains("The Dock > Items\nHold the Dock for edit mode"));
        assertFalse("a heading without text is left out", excerpts.contains("Sizes"));
        assertNull(help.excerpts("zebra", 1000));
        assertNull("only common words: not about the launcher", help.excerpts("what is the time", 1000));
        assertNull("below the floor", new AssistantHelpTurn(help.index(), 100.0)
            .excerpts("how do I add a button to the dock", 1000));
        assertNull("nothing fits a tiny budget", help.excerpts("dock button", 10));
    }

    @Test
    public void anAnsweringRequestCarriesWhatWasReadFirstThenTheBestForTheQuestion() {
        help.run(AssistantHelpTurn.TOOL_READ, "{\"id\":\"s3\"}");
        String excerpts = help.answerExcerpts("add a button to the dock",
            AssistantHelpTurn.ANSWER_BUDGET_TOKENS);
        int wallpaper = excerpts.indexOf("Wallpaper\nPick a photo");
        int items = excerpts.indexOf("The Dock > Items\nHold the Dock");
        assertTrue(excerpts, wallpaper > 0 && items > wallpaper);
    }

    @Test
    public void theAnsweringBudgetHoldsEverySectionAtItsLongest() {
        int longest = AssistantHelpTurn.ANSWER_SECTIONS
            * ("\n\n".length() + 120 + AssistantHelpTurn.ANSWER_SECTION_CHARS + " …".length());
        assertTrue(longest + AssistantHelpTurn.EXCERPTS_LEAD.length()
            <= AssistantHelpTurn.ANSWER_BUDGET_TOKENS * 3);
    }
}
