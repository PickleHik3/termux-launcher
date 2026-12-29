package com.termux.app.terminal.inappkeyboard.voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/**
 * Debug builds only: a recording that stands in for what the microphone hears, so a dictation can
 * be driven on a device nobody is speaking to. With {@code cache/voice-debug/say.pcm} there (16 kHz
 * mono PCM16, little-endian; start it with half a second of silence, which the start tone's lead-in
 * takes), each frame the microphone delivers is replaced by the recording's next one, and by silence
 * once it has ended. The microphone still opens and sets the pace, so everything after it runs as
 * it does for a voice. The file is for one dictation: it is deleted as it is taken, so one left
 * behind never stands in for anybody's voice (a staging build is a debug build too).
 */
final class VoiceSpokenFile {
    static final String NAME = "say.pcm";

    private final short[] samples;
    private int at;

    private VoiceSpokenFile(@NonNull short[] samples) {
        this.samples = samples;
    }

    /** The recording in {@code dir}, which is deleted; {@code null} when there is none or it cannot be read. */
    @Nullable
    static VoiceSpokenFile take(@NonNull File dir) {
        File file = new File(dir, NAME);
        if (!file.isFile()) return null;
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (!file.delete()) return null;
            short[] samples = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
            return new VoiceSpokenFile(samples);
        } catch (IOException e) {
            return null;
        }
    }

    /** Replaces the first {@code count} samples of {@code frame} with the recording's next ones, then with silence. */
    void over(@NonNull short[] frame, int count) {
        int have = Math.max(0, Math.min(count, samples.length - at));
        System.arraycopy(samples, at, frame, 0, have);
        java.util.Arrays.fill(frame, have, count, (short) 0);
        at += have;
    }
}
