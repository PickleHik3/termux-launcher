package com.termux.ai;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The greedy TDT loop of the new Parakeet over fake graphs: pieces, moves, the carried state and the end. */
public class ParakeetReduxSttRuntimeTest {
    private static final LiteRtGraph.ElementType F32 = LiteRtGraph.ElementType.FLOAT32, I32 = LiteRtGraph.ElementType.INT32;
    private static final int BLANK = 8192, WINDOW = 160000, FRAMES = 6;
    private static final String KEY = "serving_default";
    private static final String TOKENIZER = "{\"model\":{\"type\":\"BPE\",\"vocab\":{"
        + "\"<unk>\":0,\"<pad>\":1,\"▁git\":4,\"▁status\":5,\"x\":6}},\"added_tokens\":["
        + "{\"id\":0,\"content\":\"<unk>\",\"special\":true},{\"id\":3,\"content\":\"<|endoftext|>\",\"special\":true}]}";

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** What the joint says at each frame, first with nothing written there yet, then after a piece. */
    private static FakeLiteRtGraph decoder(int[][] idAndMove) {
        FakeLiteRtGraph graph = new FakeLiteRtGraph();
        graph.input("predict", "token", I32, 1, 1).input("predict", "h", F32, 1, 2).input("predict", "c", F32, 1, 2)
            .output("predict", "dec_out", F32, 1, 4).output("predict", "h_out", F32, 1, 2).output("predict", "c_out", F32, 1, 2);
        graph.input("joint", "enc_frame", F32, 1, 4).input("joint", "dec_out", F32, 1, 4).output("joint", "logits", F32, 1, BLANK + 1 + 5);
        int[] calls = {0};
        return graph.script((signature, in, out) -> {
            if (signature.equals("predict")) {
                // The state counts the pieces written, so a state that is not carried shows.
                float written = in.get("h").floats[0] + 1;
                Arrays.fill(out.get("h_out").floats, written);
                Arrays.fill(out.get("c_out").floats, written);
                Arrays.fill(out.get("dec_out").floats, written);
                return;
            }
            int[] now = idAndMove[calls[0]++];
            assertEquals("frame of call " + calls[0], now[0], (int) in.get("enc_frame").floats[0]);
            assertEquals("pieces before call " + calls[0], now[1], (int) in.get("dec_out").floats[0] - 1);
            float[] logits = out.get("logits").floats;
            Arrays.fill(logits, 0f);
            logits[now[2]] = 5f;
            logits[BLANK + 1 + now[3]] = 5f;
        });
    }

    private JSONObject transcribe(FakeLiteRtGraph decoder, boolean complete) throws Exception {
        File dir = tmp.newFolder();
        File model = new File(dir, "encoder.tflite");
        Files.write(model.toPath(), new byte[] {1});
        for (String name : ParakeetReduxSttRuntime.SIDECARS) Files.write(new File(dir, name).toPath(), TOKENIZER.getBytes(StandardCharsets.UTF_8));
        if (!complete) assertTrue(new File(dir, ParakeetReduxSttRuntime.DECODER_FILE).delete());
        FakeLiteRtGraph mel = new FakeLiteRtGraph().input(KEY, "audio", F32, 1, WINDOW).input(KEY, "n_valid", I32, 1)
            .output(KEY, "features", F32, 1, 8).output(KEY, "mel_mask", F32, 1, 8).output(KEY, "frame_mask", F32, 1, FRAMES)
            .script((signature, in, out) -> Arrays.fill(out.get("frame_mask").floats, 0, FRAMES - 1, 1f));
        FakeLiteRtGraph encoder = new FakeLiteRtGraph().input(KEY, "features", F32, 1, 8).input(KEY, "mel_mask", F32, 1, 8)
            .output(KEY, "enc", F32, 1, FRAMES, 4)
            .script((signature, in, out) -> {
                for (int i = 0; i < FRAMES * 4; i++) out.get("enc").floats[i] = i / 4;
            });
        TaiResidency residency = new TaiResidency();
        ParakeetReduxSttRuntime runtime = new ParakeetReduxSttRuntime(residency, null,
            new SttGraphChooser(encoder.loader(), encoder.loader(), encoder.loader()),
            (file, threads) -> file.getName().equals(ParakeetReduxSttRuntime.MEL_FILE) ? mel : decoder, () -> SttAccelerator.AUTO);
        File audio = tmp.newFile();
        Files.write(audio.toPath(), WhisperMelTest.readBytes("whisper/git_status_16k.wav"));
        JSONObject result = runtime.transcribe(new TaiModelSpec("parakeet-redux", "Parakeet", "speech", "test", model.getAbsolutePath(),
            "CC-BY-4.0", 1L, new LinkedHashSet<>(Collections.singleton(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT)), false, null,
            TaiModelSpec.BACKEND_LITERT_LM, TaiModelSpec.FORMAT_LITERTLM, ParakeetReduxSttRuntime.ARCHITECTURE, "int4", 128, 0, null),
            audio, null, null);
        runtime.close();
        if (complete) assertEquals(1, mel.closes);
        assertTrue(residency.snapshot().isEmpty());
        return result;
    }

    @Test
    public void piecesAreWrittenAndFramesSkippedUntilTheSoundEnds() throws Exception {
        // {frame, pieces so far, id, move}: a piece that stays, one that moves on by two, blanks to the end.
        JSONObject result = transcribe(decoder(new int[][] {
            {0, 0, 4, 0}, {0, 1, 5, 2}, {2, 2, BLANK, 0}, {3, 2, BLANK, 4}}), true);
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals("git status", result.getString("text"));
        assertEquals(4, result.getJSONObject("timings").getInt("decodeSteps"));
    }

    @Test
    public void theEndOfTextPieceEndsIt() throws Exception {
        assertEquals("git", transcribe(decoder(new int[][] {{0, 0, 4, 1}, {1, 1, 3, 1}}), true).getString("text"));
    }

    @Test
    public void aMissingFileIsNamed() throws Exception {
        JSONObject result = transcribe(decoder(new int[0][]), false);
        assertFalse(result.getBoolean("ok"));
        assertTrue(result.toString(), result.getJSONObject("error").getString("message").contains(ParakeetReduxSttRuntime.DECODER_FILE));
    }
}
