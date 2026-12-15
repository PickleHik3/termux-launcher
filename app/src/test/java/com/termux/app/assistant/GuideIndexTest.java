package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONException;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Reading the guide index the build writes. */
public class GuideIndexTest {

    @Test
    public void aSectionKeepsItsPagePathAnchorLinesAndText() throws Exception {
        GuideIndex index = GuideIndex.parse("{\"version\":1,\"sections\":[{\"page\":\"Dock.md\",\"title\":\"Dock\","
            + "\"path\":[\"Dock\",\"Items\"],\"anchor\":\"items\",\"asked\":[\"add a button\",\"\",\"the Dock is full\"],"
            + "\"text\":\"Hold an item to move it.\"},{\"page\":\"Home.md\",\"title\":\"Home\"}]}");
        assertEquals(2, index.sections.size());
        GuideIndex.Section dock = index.sections.get(0);
        assertEquals("Dock.md", dock.page);
        assertEquals("Dock > Items", dock.label());
        assertEquals("items", dock.anchor);
        assertEquals(Arrays.asList("add a button", "the Dock is full"), dock.asked);
        assertEquals("Hold an item to move it.", dock.text);
        GuideIndex.Section bare = index.sections.get(1);
        assertEquals(Collections.emptyList(), bare.asked);
        assertTrue(bare.text.isEmpty());
    }

    @Test
    public void anotherVersionIsRefused() {
        try {
            GuideIndex.parse("{\"version\":2,\"sections\":[]}");
            fail();
        } catch (JSONException expected) {
            assertTrue(expected.getMessage().contains("version"));
        }
    }
}
