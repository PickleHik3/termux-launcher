package com.termux.app.sound;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** A Linux seek reaches only the track it was validated against. */
public class MediaBridgeTest {

    private static PlayerState track(String trackId) {
        return new PlayerState("org.mpris.MediaPlayer2.mpv", 0, PlayerState.Status.PLAYING, "t",
            null, null, null, trackId, 100_000, 0, 1f, true, true, true, true, true);
    }

    @Test public void seekDropsQueuedTrackChange() {
        String validated = MediaBridge.mediaId(track("/track/1"));
        assertNull(MediaBridge.seekCommand(track("/track/2"), validated, 5_000));
    }

    @Test public void seekOnUnchangedTrackCarriesThePosition() {
        PlayerState shown = track("/track/1");
        List<String> argv = MediaBridge.seekCommand(shown, MediaBridge.mediaId(shown), 5_000);
        assertNotNull(argv);
        assertTrue(argv.contains("objpath:/track/1"));
        assertTrue(argv.contains("int64:5000000"));
    }

    @Test public void seekWithoutAnIdStillWorksForPlainSeeks() {
        assertNotNull(MediaBridge.seekCommand(track("/track/1"), null, 0));
    }
}
