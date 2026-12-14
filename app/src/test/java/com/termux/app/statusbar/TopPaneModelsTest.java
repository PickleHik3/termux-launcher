package com.termux.app.statusbar;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TopPaneModelsTest {

    private static PinnedNotification pin(String key, String sender, String app, String body) {
        return new PinnedNotification(key, "com.whatsapp", sender, app, body, "rule", false, 1L);
    }

    @Test
    public void pinnedTitleCollapsesMissingHalves() {
        assertEquals("Amma · WhatsApp", pin("k", "Amma", "WhatsApp", "hi").title());
        assertEquals("WhatsApp", pin("k", null, "WhatsApp", "hi").title());
        assertEquals("Amma", pin("k", "Amma", null, "hi").title());
        assertEquals("WhatsApp", pin("k", "WhatsApp", "WhatsApp", "hi").title());
        assertEquals("Amma", pin("k", "Amma", "WhatsApp", "hi").senderOrApp());
        assertEquals("WhatsApp", pin("k", "", "WhatsApp", "hi").senderOrApp());
    }

    @Test
    public void pinnedContentComparisonDrivesRedraws() {
        assertTrue(pin("k", "Amma", "WhatsApp", "hi").sameContentAs(pin("k", "Amma", "WhatsApp", "hi")));
        assertFalse(pin("k", "Amma", "WhatsApp", "hi").sameContentAs(pin("k", "Amma", "WhatsApp", "bye")));
        assertFalse(pin("k", "Amma", "WhatsApp", "hi").sameContentAs(pin("j", "Amma", "WhatsApp", "hi")));
        assertFalse(pin("k", "Amma", "WhatsApp", "hi").sameContentAs(null));
    }

    @Test
    public void mediaLabelsCollapseMissingHalves() {
        TopPaneMediaState full = new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30_000L, 100_000L, true);
        assertEquals("Marconi Union · YouTube Music", full.subtitle());
        assertEquals("Weightless — Marconi Union", full.stripLabel());

        TopPaneMediaState noArtist = new TopPaneMediaState("com.music", "Weightless", null,
            "YouTube Music", null, 0L, 0L, false);
        assertEquals("YouTube Music", noArtist.subtitle());
        assertEquals("Weightless", noArtist.stripLabel());
    }

    @Test
    public void mediaProgressStaysInRangeWithoutADuration() {
        assertEquals(0f, new TopPaneMediaState("p", "t", "a", "l", null, 5L, 0L, true).progress(), 0f);
        assertEquals(.3f, new TopPaneMediaState("p", "t", "a", "l", null, 30L, 100L, true).progress(), .001f);
        assertEquals(1f, new TopPaneMediaState("p", "t", "a", "l", null, 500L, 100L, true).progress(), 0f);
        assertEquals(0f, new TopPaneMediaState("p", "t", "a", "l", null, -5L, 100L, true).progress(), 0f);
    }

    @Test
    public void optimisticPlayFlipKeepsEverythingElse() {
        TopPaneMediaState playing = new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true);
        TopPaneMediaState paused = playing.withPlaying(false);
        assertFalse(paused.playing);
        assertEquals(playing.title, paused.title);
        assertEquals(playing.positionMs, paused.positionMs);
    }

    @Test
    public void mediaStatesReadingTheSameAreEqual() {
        TopPaneMediaState a = new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 5L);
        TopPaneMediaState b = new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 5L);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        // Missing text normalises to empty, so null and "" are the same reading.
        assertEquals(new TopPaneMediaState("p", null, null, null, null, 0L, 0L, false),
            new TopPaneMediaState("p", "", "", "", null, 0L, 0L, false));
    }

    @Test
    public void anyPlaybackChangeMakesMediaStatesDiffer() {
        TopPaneMediaState base = new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 5L);
        assertFalse(base.equals(base.withPlaying(false)));
        assertFalse(base.equals(new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 31L, 100L, true, 5L)));
        assertFalse(base.equals(new TopPaneMediaState("com.music", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 6L)));
        assertFalse(base.equals(new TopPaneMediaState("com.music", "Other",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 5L)));
        assertFalse(base.equals(new TopPaneMediaState("com.other", "Weightless",
            "Marconi Union", "YouTube Music", null, 30L, 100L, true, 5L)));
        assertFalse(base.equals(null));
    }

    @Test
    public void theMediaRowStandsOnTheDigitsLineWithinTheAir() {
        // Slot 96 tall at density 1, row 44 tall: anchored on a digit line at 40 it starts at 18.
        assertEquals(18, TopPaneSlotBudget.anchoredTop(96, 44, 40f, 1f));
        // A line too high for the air pins the row to the air (5), too low to the foot (96-5-44).
        assertEquals(5, TopPaneSlotBudget.anchoredTop(96, 44, 10f, 1f));
        assertEquals(47, TopPaneSlotBudget.anchoredTop(96, 44, 90f, 1f));
        // No line (a compact face): the slot's centre, as before.
        assertEquals(26, TopPaneSlotBudget.anchoredTop(96, 44, -1f, 1f));
    }

    @Test
    public void seekRejectsTrackChangedBeforeCallback() {
        TopPaneMediaState drawn = new TopPaneMediaState("com.music", "A", "Band", "Music", null, 0L, 100_000L,
            true, 0L, 7, "id-a", true);
        // The same session and track still current: the seek is sent.
        assertTrue(TopPaneMediaState.stillOn(drawn, "com.music", 7, "A", "Band", 100_000L, "id-a"));
        // The track changed, the session changed, or the player changed: nothing is sent.
        assertFalse(TopPaneMediaState.stillOn(drawn, "com.music", 7, "B", "Band", 100_000L, "id-b"));
        assertFalse(TopPaneMediaState.stillOn(drawn, "com.music", 8, "A", "Band", 100_000L, "id-a"));
        assertFalse(TopPaneMediaState.stillOn(drawn, "com.other", 7, "A", "Band", 100_000L, "id-a"));
        assertFalse(TopPaneMediaState.stillOn(null, "com.music", 7, "A", "Band", 100_000L, "id-a"));
        // One Linux bridge session: another player or track under the same session key sends nothing,
        // and a track named on one side only is not the same track.
        assertFalse(TopPaneMediaState.stillOn(drawn, "com.music", 7, "A", "Band", 100_000L, "other#id-a"));
        assertFalse(TopPaneMediaState.stillOn(drawn, "com.music", 7, "A", "Band", 100_000L, null));
        // Without ids it falls back to the text and the length.
        TopPaneMediaState plain = new TopPaneMediaState("com.music", "A", "Band", "Music", null, 0L, 100_000L,
            true, 0L, 7, null, true);
        assertTrue(TopPaneMediaState.stillOn(plain, "com.music", 7, "A", "Band", 100_000L, null));
        assertFalse(TopPaneMediaState.stillOn(plain, "com.music", 7, "A", "Band", 99_000L, null));
    }
}
