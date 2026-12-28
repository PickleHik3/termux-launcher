package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

/** The sections of the guide a guided answer carries. */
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
    public void searchRanksHeadingsAndAskedLinesFirstAndSaysWhenNothingMatches() throws Exception {
        List<GuideSearch.Hit> hits = new GuideSearch(GuideIndex.parse(INDEX)).search("button", 5);
        assertEquals(1, hits.get(0).section);
        assertTrue(new GuideSearch(GuideIndex.parse(INDEX)).search("zebra", 5).isEmpty());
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
}
