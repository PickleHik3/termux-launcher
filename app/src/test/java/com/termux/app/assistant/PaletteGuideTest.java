package com.termux.app.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** The guide's markdown as the help page can draw it, and a section with what is under it. */
public class PaletteGuideTest {

    @Test
    public void aSectionCarriesItsSubsectionsAndNotItsNeighbour() throws Exception {
        GuideIndex index = GuideIndex.parse("{\"version\":1,\"sections\":["
            + "{\"page\":\"Dock.md\",\"path\":[\"Dock\"],\"anchor\":\"dock\",\"text\":\"Top.\"},"
            + "{\"page\":\"Dock.md\",\"path\":[\"Dock\",\"Items\"],\"anchor\":\"items\",\"text\":\"A.\"},"
            + "{\"page\":\"Dock.md\",\"path\":[\"Dock\",\"Items\",\"Sizes\"],\"anchor\":\"sizes\",\"text\":\"B.\"},"
            + "{\"page\":\"Dock.md\",\"path\":[\"Dock\",\"Other\"],\"anchor\":\"other\",\"text\":\"C.\"}]}");
        PaletteGuide.Page page = PaletteGuide.page(index, "Dock.md#items");
        assertEquals("Items", page.heading);
        assertEquals("Dock", page.above);
        assertEquals("A.\n\n## Sizes\n\nB.", page.markdown);
    }

    @Test
    public void tablesWrappedItemsAndPageLinksReadAsText() {
        assertEquals("- **`pane.new`** · New pane\n\n- Tap [the site](https://x.y) or see Keyboard, "
                + "then go on.\n```\n| kept |\n```",
            PaletteGuide.readable("| Id | Title |\n|---|---|\n| `pane.new` | New pane |\n\n"
                + "- Tap [the site](https://x.y) or see [Keyboard](Keyboard.md#a),\n  then go on.\n"
                + "```\n| kept |\n```"));
    }
}
