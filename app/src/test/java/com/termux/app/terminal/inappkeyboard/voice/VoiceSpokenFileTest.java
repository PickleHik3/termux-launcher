package com.termux.app.terminal.inappkeyboard.voice;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;

/** The recording that stands in for the microphone in debug builds: frame by frame, then silence. */
public class VoiceSpokenFileTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void withoutTheFileTheMicrophoneIsHeard() {
        assertNull(VoiceSpokenFile.take(folder.getRoot()));
    }

    @Test
    public void framesComeFromTheRecordingThenSilence() throws Exception {
        // 1, -2, 300 as little-endian PCM16.
        Files.write(new File(folder.getRoot(), VoiceSpokenFile.NAME).toPath(),
            new byte[] {1, 0, (byte) 0xFE, (byte) 0xFF, 0x2C, 0x01});
        VoiceSpokenFile spoken = VoiceSpokenFile.take(folder.getRoot());
        assertNotNull(spoken);
        assertNull("for one dictation: the next hears the microphone", VoiceSpokenFile.take(folder.getRoot()));
        short[] frame = {7, 7};
        spoken.over(frame, 2);
        assertArrayEquals(new short[] {1, -2}, frame);
        frame = new short[] {7, 7, 7};
        spoken.over(frame, 2);
        assertArrayEquals("the rest of the recording, silence after it, and nothing past what was read",
            new short[] {300, 0, 7}, frame);
        spoken.over(frame, 3);
        assertArrayEquals(new short[] {0, 0, 0}, frame);
    }
}
