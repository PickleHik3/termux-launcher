package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The deck's art feed holds no more rendered pixels than the art cache's budget (AGENTS.md, memory discipline). */
public class DeckArtFeedTest {

    /** Art stand-ins charged by their length, as the feed charges art by its bitmaps' bytes. */
    private static DeckArtFeed.Held<String> held() {
        return new DeckArtFeed.Held<>(String::length);
    }

    @Test
    public void moreTallDeckArtThanFitsStaysWithinTheBudget() {
        DeckArtFeed.Held<String> art = held();
        int apps = 40;
        int budget = 100;
        art.reset(apps, budget);
        int kept = 0;
        for (int i = 0; i < apps; i++) {
            // Grown art: each holds 4x the pixels of a one-line deck's.
            if (art.put(i, "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx".substring(0, 16))) kept++;
            assertTrue("held " + art.bytes(), art.bytes() <= budget);
        }
        assertEquals(6, kept);
        assertEquals("the first apps keep their art", "xxxxxxxxxxxxxxxx", art.get(0));
        assertNull("past the budget an app draws its plain icon", art.get(apps - 1));
    }

    @Test
    public void replacingAnAppsArtChargesOnlyTheNewOne() {
        DeckArtFeed.Held<String> art = held();
        art.reset(2, 10);
        assertTrue(art.put(0, "aaaaaaaa"));
        assertTrue(art.put(0, "bbbbbbbbbb"));
        assertEquals(10, art.bytes());
        assertFalse(art.put(1, "c"));
        assertFalse("out of range", art.put(2, "d"));
        art.reset(2, 10);
        assertEquals(0, art.bytes());
        assertNull(art.get(0));
    }
}
