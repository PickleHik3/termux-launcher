package com.termux.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Several language packs over fake graphs: all at once while memory has room, else one after another. */
public class TinyAsrSttRuntimeTest {
    private static final LiteRtGraph.ElementType F32 = LiteRtGraph.ElementType.FLOAT32, I32 = LiteRtGraph.ElementType.INT32;
    private static final String ONE = "serving_default";
    private static final int STEPS = 248, PIECES = 13;

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private final TaiResidency residency = new TaiResidency();
    /** The encoders opened and closed, in order: {@code +fr-de}, {@code -fr-de}. */
    private final List<String> packs = new ArrayList<>();
    private int open, mostOpen;
    private boolean room = true;
    private String fails = "";

    private LiteRtGraph encoder(File file, int threads) {
        String pack = file.getName().substring(0, file.getName().indexOf('.'));
        if (pack.equals(fails)) throw new IllegalStateException("no memory");
        packs.add("+" + pack);
        mostOpen = Math.max(mostOpen, ++open);
        FakeLiteRtGraph graph = new FakeLiteRtGraph().input("encode_5s", "args_0", F32, 1, 503, 80).input("encode_5s", "args_1", F32, 1, STEPS)
            .input("encode_5s", "args_2", F32, 1, 16).output("encode_5s", "output_0", F32, 1, STEPS / 2, 512);
        graph.onClose = () -> {
            packs.add("-" + pack);
            open--;
        };
        return graph;
    }

    private static LiteRtGraph small(File file, int threads) {
        FakeLiteRtGraph graph = new FakeLiteRtGraph();
        if (file.getName().endsWith(TinyAsrSttRuntime.DECODER_FILE)) {
            return graph.input(ONE, "args_0", I32, 1, 2).input(ONE, "args_1", F32, 1, 16).output(ONE, "output_0", F32, 1, 512);
        }
        for (int rows : new int[] {1, 4}) {
            String key = rows == 1 ? ONE : "four";
            graph.input(key, "args_0", F32, rows, 512).input(key, "args_1", F32, rows, 512).output(key, "output_0", F32, rows, PIECES);
        }
        return graph;
    }

    private TaiModelSpec model(String... packs) throws Exception {
        File dir = tmp.newFolder();
        for (String pack : packs) {
            JSONObject config = new JSONObject()
                .put("runtime_config", new JSONObject().put("context", 2).put("shared", PIECES).put("lang_size", 0).put("n_langs", 2))
                .put("text_config", new JSONObject().put("lang.0", pack.split("-")[0]).put("lang.1", pack.split("-")[1]));
            String[] pieces = new String[PIECES];
            Arrays.fill(pieces, "");
            for (String file : TinyAsrPacks.FILES) {
                String text = file.equals(TinyAsrPack.CONFIG_FILE) ? config.toString() : new JSONArray(Arrays.asList(pieces)).toString();
                Files.write(new File(dir, pack + "." + file).toPath(), text.getBytes(StandardCharsets.UTF_8));
            }
        }
        return new TaiModelSpec("tinyasr", "TinyASR", "speech", "test", new File(dir, packs[0] + "." + TinyAsrPacks.FILES[0]).getPath(),
            "Apache-2.0", 1L, new LinkedHashSet<>(Collections.singleton(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT)), false, null,
            TaiModelSpec.BACKEND_LITERT_LM, TaiModelSpec.FORMAT_LITERTLM, TinyAsrSttRuntime.ARCHITECTURE, "int4", 128, 0, null);
    }

    private TinyAsrSttRuntime runtime() {
        return new TinyAsrSttRuntime(residency, null, new SttGraphChooser(this::encoder, this::encoder, this::encoder),
            TinyAsrSttRuntimeTest::small, () -> SttAccelerator.AUTO, () -> room);
    }

    private static SttAsk ask(String... voices) {
        SttAsk ask = new SttAsk(null, null, null);
        for (String voice : voices) ask.voices.add(TinyAsrPacks.Voice.parse(voice));
        return ask;
    }

    private File sound() throws Exception {
        File audio = tmp.newFile();
        Files.write(audio.toPath(), WhisperMelTest.readBytes("whisper/git_status_16k.wav"));
        return audio;
    }

    @Test
    public void withRoomEveryLanguagesPackStaysLoaded() throws Exception {
        TinyAsrSttRuntime runtime = runtime();
        TaiModelSpec model = model("en-ru-uk", "fr-de");
        SttAsk both = ask("en-ru-uk:en", "fr-de:de");
        assertTrue(runtime.warm(model, both).getBoolean("ok"));
        assertTrue(runtime.transcribe(model, sound(), both).getBoolean("ok"));
        runtime.transcribe(model, sound(), ask("fr-de:de"));
        assertEquals("a draft in one language closes nothing", Arrays.asList("+en-ru-uk", "+fr-de"), packs);
        runtime.close();
        assertEquals(0, open);
    }

    @Test
    public void withoutRoomThePacksTakeTurns() throws Exception {
        room = false;
        TinyAsrSttRuntime runtime = runtime();
        TaiModelSpec model = model("en-ru-uk", "fr-de");
        SttAsk all = ask("en-ru-uk:en", "fr-de:de", "en-ru-uk:ru");
        assertTrue(runtime.warm(model, all).getBoolean("ok"));
        assertEquals("the first is loaded whatever the room", Collections.singletonList("+en-ru-uk"), packs);
        assertTrue(runtime.transcribe(model, sound(), all).getBoolean("ok"));
        assertEquals("one swap for three languages of two packs", Arrays.asList("+en-ru-uk", "-en-ru-uk", "+fr-de"), packs);
        assertTrue(residency.isResident(TaiResidency.Kind.STT, "tinyasr"));
        assertTrue(runtime.transcribe(model, sound(), all).getBoolean("ok"));
        assertEquals("the pack at hand is heard first", Arrays.asList("+en-ru-uk", "-en-ru-uk", "+fr-de", "-fr-de", "+en-ru-uk"), packs);
        assertEquals(1, mostOpen);
        runtime.close();
        assertEquals(0, open);
        assertTrue(residency.snapshot().isEmpty());
    }

    @Test
    public void aPackThatFailsToLoadInItsTurnLeavesNothingBehind() throws Exception {
        room = false;
        fails = "fr-de";
        TinyAsrSttRuntime runtime = runtime();
        JSONObject answer = runtime.transcribe(model("en-ru-uk", "fr-de"), sound(), ask("en-ru-uk:en", "fr-de:de"));
        assertFalse(answer.getBoolean("ok"));
        assertEquals(0, open);
        assertTrue(residency.snapshot().isEmpty());
    }
}
