package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * On-device speech-to-text on TinyASR as converted for LiteRT ({@code litert-community/TinyASR}): packs of
 * one to seven languages ({@link TinyAsrPacks}), each made of the encoder ({@code encode_5s},
 * {@code encode_10s} and {@code encode_20s} over one set of weights), a small decoder and joiner, a config
 * and the text pieces. The front end is {@link TinyAsrFeatures}, the search {@link TinyAsrSearch}, the text
 * {@link TinyAsrPack}.
 *
 * <p>The model writes punctuation and capitals itself, but has to be told the language. Asked to listen for
 * several ({@link SttAsk#voices}), it hears the sound in each and keeps the likeliest text
 * ({@link #likeliest}); asked for none it takes the model file's own pack, in the caller's language, its
 * hint or the pack's first. It leans towards {@link SttAsk#words}. There is no prompt.
 *
 * <p>The packs a request names stay loaded together while memory has room for them; past that they take turns, the one
 * heard longest ago making way for the next. The encoder runs on
 * LiteRT's CompiledModel on the accelerator {@link SttAccelerator#requested()} names, with the same proof
 * and per-model memory as the other speech runtimes ({@link SttGraphChooser}); the two small graphs always
 * run on one CPU thread, where a call costs less than a trip to the GPU. Locking and residency follow
 * {@link WhisperSttRuntime}.
 */
final class TinyAsrSttRuntime implements SttRuntime {
    static final String RUNTIME_NAME = "tinyasr";
    /** The architecture the catalog gives TinyASR packs; the router picks this runtime by it. */
    static final String ARCHITECTURE = "tinyasr";
    static final String DECODER_FILE = "decoder.tflite";
    static final String JOINER_FILE = "joiner.tflite";
    /**
     * How a text heard in one language is weighed against another's: its log chance is lower the longer it
     * is, so each letter gives some back, twice for a sign that is a syllable or a word. The language of the
     * phrase before gets a little more. With these, 6 of 1320 choices between two of eight languages were
     * wrong on whole sentences, and 53 on their first two seconds (FLEURS, 12-31).
     */
    private static final float LETTER = 0.3f, SAME_AGAIN = 1f;
    static final int WINDOW_SECONDS = 20;
    /** The last word comes out only after some silence. */
    private static final int TAIL_SAMPLES = 12800;
    /** The longest sound the 20 s window holds with that silence. */
    private static final int MAX_SAMPLES = 19 * TinyAsrFeatures.SAMPLE_RATE;
    /**
     * What one more pack takes of the phone's free memory: 245 MB was measured on the HTC (12-31), half of it the
     * encoder's working space for its longest window.
     */
    static final long PACK_BYTES = 245L << 20;
    /** What the first pack takes in a process that has loaded nothing yet: 306 MB on the HTC (12-31). */
    static final long FIRST_PACK_BYTES = 306L << 20;
    private static final int LANGUAGE_SLOTS = 16;
    private static final int WIDTH = 512;

    private final TaiResidency residency;
    @Nullable private final Context appContext;
    private final SttGraphChooser chooser;
    private final LiteRtGraph.Loader smallGraphs;
    private final Supplier<SttAccelerator> accelerators;
    private final Function<TaiModelSpec, SttGraphChooser.Memory> memories;
    /** Whether free memory has room for one more pack. */
    private final BooleanSupplier room;
    private final TinyAsrFeatures features = new TinyAsrFeatures();

    /** The packs loaded, by their encoder's path, the one heard longest ago first. */
    private final Map<String, Loaded> packs = new LinkedHashMap<>();
    /** The languages and pieces of every pack asked for since the model was opened, by the same path. */
    private final Map<String, TinyAsrPack> texts = new HashMap<>();
    @Nullable private SttAccelerator loadedRequest;
    @Nullable private String loadedModelId;
    private boolean hearing;

    TinyAsrSttRuntime(@NonNull TaiResidency residency, @Nullable Context context) {
        this(residency, context, SttGraphChooser.sharedWeights(), InterpreterGraph.LOADER, SttAccelerator::requested,
            () -> roomForAPack(context));
    }

    TinyAsrSttRuntime(@NonNull TaiResidency residency, @Nullable Context context, @NonNull SttGraphChooser chooser,
                      @NonNull LiteRtGraph.Loader smallGraphs, @NonNull Supplier<SttAccelerator> accelerators,
                      @NonNull BooleanSupplier room) {
        this.residency = residency;
        this.appContext = context == null ? null : context.getApplicationContext();
        this.chooser = chooser;
        this.smallGraphs = smallGraphs;
        this.accelerators = accelerators;
        this.room = room;
        Context app = appContext;
        this.memories = app == null ? spec -> SttGraphChooser.NO_MEMORY
            : spec -> new SttGpuMemory(app, spec, TaiDeviceCapabilities.detect(app));
    }

    /** The budget the first pack passed ({@link TaiSpeech}), asked for one more. */
    private static boolean roomForAPack(@Nullable Context context) {
        if (context == null) return true;
        return TaiLoadBudget.planFixed(TaiLoadBudget.Estimate.ratio(PACK_BYTES, 0L), "cpu",
            TaiDeviceCapabilities.detect(context).physicalMemoryBytes, TaiMemInfo.read(context).availBytes,
            Collections.emptyList(), TaiMemInfo.conditions(context)).fits;
    }

    synchronized boolean isLoaded(@NonNull String modelId) {
        return !packs.isEmpty() && modelId.equals(loadedModelId);
    }

    @NonNull
    @Override
    public JSONObject warm(@NonNull TaiModelSpec spec) throws JSONException {
        return warm(spec, new SttAsk(null, null, null));
    }

    @NonNull
    @Override
    public synchronized JSONObject warm(@NonNull TaiModelSpec spec, @NonNull SttAsk ask) throws JSONException {
        JSONObject refusal = checkFiles(spec, ask);
        if (refusal != null) return refusal;
        long started = System.currentTimeMillis();
        boolean wasLoaded = isLoaded(spec.id);
        try {
            ensureLoaded(spec, ask);
        } catch (Throwable t) {
            return error(500, "stt_load_failed", "TinyASR failed to load: " + message(t));
        }
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("model", spec.id);
        response.put("loaded", true);
        response.put("alreadyLoaded", wasLoaded);
        response.put("windowSeconds", WINDOW_SECONDS);
        response.put("loadMs", System.currentTimeMillis() - started);
        putAccelerator(response);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    @NonNull
    @Override
    public JSONObject transcribe(@NonNull TaiModelSpec spec, @NonNull File audioFile,
                                 @Nullable String language, @Nullable String biasText) throws JSONException {
        return transcribe(spec, audioFile, new SttAsk(language, null, biasText));
    }

    @NonNull
    @Override
    public synchronized JSONObject transcribe(@NonNull TaiModelSpec spec, @NonNull File audioFile,
                                              @NonNull SttAsk ask) throws JSONException {
        JSONObject refusal = checkFiles(spec, ask);
        if (refusal != null) return refusal;
        float[] audio;
        try {
            audio = WhisperAudio.read(audioFile);
        } catch (Exception e) {
            return error(400, "stt_audio_unreadable", "Audio could not be read: " + message(e));
        }
        long loadStarted = System.currentTimeMillis();
        try {
            ensureLoaded(spec, ask);
        } catch (Throwable t) {
            return error(500, "stt_load_failed", "TinyASR failed to load: " + message(t));
        }
        long loadMs = System.currentTimeMillis() - loadStarted;
        List<Listener> listeners;
        try {
            listeners = listeners(spec, ask);
        } catch (IOException | JSONException e) {
            return error(500, "stt_load_failed", "TinyASR failed to load: " + message(e));
        }
        Listener last = null;
        for (Listener listener : listeners) if (listener.is(ask.after)) last = listener;
        StringBuilder text = new StringBuilder();
        JSONArray segments = new JSONArray();
        Timings times = new Timings();
        List<int[]> pieces = WhisperSegmenter.splitPoints(audio, MAX_SAMPLES);
        hearing = true;
        residency.setBusy(TaiResidency.Kind.STT, spec.id, true);
        try {
            for (int[] bounds : pieces) {
                if (bounds[1] <= bounds[0]) continue;
                float[] sound = Arrays.copyOfRange(audio, bounds[0], bounds[1]);
                List<Heard> all = new ArrayList<>();
                for (Listener listener : loadedFirst(listeners)) {
                    long asked = System.currentTimeMillis();
                    Loaded pack = pack(spec, listener.encoder);
                    loadMs += System.currentTimeMillis() - asked;
                    all.add(hear(sound, listener, pack, ask.words, times));
                }
                Heard best = likeliest(all, last);
                String heard = best.text;
                if (heard.isEmpty()) continue;
                last = best.by;
                if (text.length() > 0) text.append(' ');
                text.append(heard);
                JSONObject segment = new JSONObject();
                segment.put("text", heard);
                segment.put("start", bounds[0] / (double) TinyAsrFeatures.SAMPLE_RATE);
                segment.put("end", bounds[1] / (double) TinyAsrFeatures.SAMPLE_RATE);
                segments.put(segment);
            }
        } catch (Throwable t) {
            // A pack that made way for one that then failed to load leaves nothing behind.
            if (packs.isEmpty()) close();
            return error(500, "stt_inference_failed", "TinyASR failed: " + message(t));
        } finally {
            hearing = false;
            residency.setBusy(TaiResidency.Kind.STT, spec.id, false);
        }
        JSONObject timings = new JSONObject();
        timings.put("loadMs", loadMs);
        timings.put("melMs", times.mel / 1_000_000L);
        timings.put("encodeMs", times.encode / 1_000_000L);
        timings.put("decodeMs", times.search / 1_000_000L);
        timings.put("decodeSteps", times.joins);
        timings.put("pieces", pieces.size());
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("text", text.toString());
        response.put("model", spec.id);
        Listener spoken = last == null ? listeners.get(0) : last;
        String code = spoken.text.languages[spoken.language], tag = TinyAsrPacks.tagOf(code);
        response.put("language", tag == null ? code : tag);
        response.put("languageSource", listeners.size() > 1 ? "heard" : ask.voices.isEmpty() ? "pack" : "chosen");
        if (last != null && last.voice != null) response.put(SttAsk.RESPONSE_VOICE, last.voice.toString());
        response.put("duration", audio.length / (double) TinyAsrFeatures.SAMPLE_RATE);
        response.put("segments", segments);
        response.put("windowSeconds", WINDOW_SECONDS);
        response.put("biased", !ask.words.isEmpty());
        response.put("timings", timings);
        putAccelerator(response);
        response.put("_backend", TaiModelSpec.BACKEND_LITERT_LM);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    private static final class Timings {
        long mel, encode, search;
        int joins;
        /** The sound last heard and its features: the same for every language. */
        @Nullable float[] sound;
        float[] features;
    }

    /** A pack's graphs, bound. */
    private static final class Loaded {
        @Nullable LiteRtGraph encoder;
        @Nullable LiteRtGraph decoder;
        @Nullable LiteRtGraph joiner;
        /** Shortest first. */
        Window[] windows;
        GraphCall decode;
        Joiner joinOne, joinFour;
        String accelerator = "", fallback = "";
        /** What loading it took, or below zero when that could not be measured. */
        long bytes = -1L;

        void close() {
            for (LiteRtGraph graph : new LiteRtGraph[] {encoder, decoder, joiner}) if (graph != null) graph.close();
        }
    }

    /** One language of one pack, loaded or not. */
    static final class Listener {
        @Nullable final TinyAsrPacks.Voice voice;
        final File encoder;
        final TinyAsrPack text;
        final int language;

        Listener(@Nullable TinyAsrPacks.Voice voice, File encoder, TinyAsrPack text, int language) {
            this.voice = voice;
            this.encoder = encoder;
            this.text = text;
            this.language = language;
        }

        boolean is(@Nullable TinyAsrPacks.Voice other) {
            return voice != null && other != null && voice.toString().equals(other.toString());
        }
    }

    /** What one listener made of a sound. */
    static final class Heard {
        final Listener by;
        @NonNull final String text;
        final float score;

        Heard(Listener by, @NonNull String text, float score) {
            this.by = by;
            this.text = text;
            this.score = score;
        }
    }

    /**
     * The likeliest of the texts several languages made of one sound ({@link #LETTER}). One that heard
     * nothing never wins over one that heard words.
     */
    @NonNull
    static Heard likeliest(@NonNull List<Heard> all, @Nullable Listener last) {
        Heard best = null;
        float bestScore = 0f;
        for (Heard heard : all) {
            float letters = 0f;
            for (int at = 0; at < heard.text.length(); at += Character.charCount(heard.text.codePointAt(at))) {
                int c = heard.text.codePointAt(at);
                if (Character.isWhitespace(c)) continue;
                Character.UnicodeScript script = Character.UnicodeScript.of(c);
                letters += script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL ? 2f : 1f;
            }
            float score = heard.score + LETTER * letters + (heard.by == last ? SAME_AGAIN : 0f);
            boolean words = letters > 0f;
            boolean better = best == null || (words == !best.text.isEmpty() ? score > bestScore : words);
            if (better) {
                best = heard;
                bestScore = score;
            }
        }
        return best;
    }

    /** What the request listens for; one voice when it names none that its pack has. */
    @NonNull
    private List<Listener> listeners(@NonNull TaiModelSpec spec, @NonNull SttAsk ask) throws IOException, JSONException {
        List<Listener> out = new ArrayList<>();
        for (TinyAsrPacks.Voice voice : ask.voices) {
            File encoder = encoder(spec, voice);
            int language = text(encoder).languageIndex(voice.code);
            if (language >= 0) out.add(new Listener(voice, encoder, text(encoder), language));
        }
        if (out.isEmpty()) {
            File encoder = encoders(spec, ask).iterator().next();
            TinyAsrPack text = text(encoder);
            int asked = text.languageIndex(ask.language);
            out.add(new Listener(null, encoder, text, Math.max(0, asked >= 0 ? asked : text.languageIndex(ask.languageHint))));
        }
        return out;
    }

    /** The same listeners, pack by pack, those of the packs already loaded first: as few loads as can be. */
    @NonNull
    private List<Listener> loadedFirst(@NonNull List<Listener> listeners) {
        Set<String> order = new LinkedHashSet<>(packs.keySet());
        for (Listener listener : listeners) order.add(listener.encoder.getPath());
        List<Listener> out = new ArrayList<>();
        for (String path : order) {
            for (Listener listener : listeners) if (listener.encoder.getPath().equals(path)) out.add(listener);
        }
        return out;
    }

    @NonNull
    private TinyAsrPack text(@NonNull File encoder) throws IOException, JSONException {
        TinyAsrPack text = texts.get(encoder.getPath());
        if (text == null) texts.put(encoder.getPath(), text = TinyAsrPack.fromDirectory(encoder.getParentFile(), prefix(encoder)));
        return text;
    }

    /** What {@code by} makes of a sound of at most {@link #MAX_SAMPLES}. */
    @NonNull
    private Heard hear(@NonNull float[] sound, @NonNull Listener by, @NonNull Loaded pack, @NonNull List<String> words,
                       @NonNull Timings times) {
        int frames = frames(sound.length);
        int used = Math.max(0, (frames - 7) / 2);
        Window window = null;
        for (Window candidate : pack.windows) {
            if (candidate.steps >= used) {
                window = candidate;
                break;
            }
        }
        if (window == null) throw new IllegalArgumentException("The sound is too long.");
        long t0 = System.nanoTime();
        if (times.sound != sound) {
            times.sound = sound;
            times.features = new float[frames * TinyAsrFeatures.BINS];
            features.write(sound, frames, times.features);
        }
        System.arraycopy(times.features, 0, window.features, 0, times.features.length);
        Arrays.fill(window.features, times.features.length, window.features.length, TinyAsrFeatures.SILENCE);
        long t1 = System.nanoTime();
        float[] encoded = window.run(used, by.language);
        long t2 = System.nanoTime();
        SmallGraphs graphs = new SmallGraphs(encoded, by.language, pack.decode, pack.joinOne, pack.joinFour);
        int scored = pack.joinOne.scored();
        TinyAsrSearch.Result found = TinyAsrSearch.search(graphs, used / 2, by.text.allowed(by.language, scored),
            by.text.context, TinyAsrSearch.BEAM, by.text.words(words, by.language, scored));
        long t3 = System.nanoTime();
        times.mel += t1 - t0;
        times.encode += t2 - t1;
        times.search += t3 - t2;
        times.joins += graphs.joins;
        return new Heard(by, by.text.text(found.pieces), found.score);
    }

    /** Log-mel frames for this much sound and the silence after it, in whole steps of 160 ms. */
    static int frames(int samples) {
        return Math.max(0, (samples + TAIL_SAMPLES + 80 - 1120 + 2559) / 2560) * 16 + 7;
    }

    /** One of the encoder's window lengths, with its tensors. */
    private static final class Window {
        /** 20 ms steps the window takes. */
        final int steps;
        final float[] features;
        private final float[] mask;
        private final float[] encoded;
        private final GraphCall call;

        Window(@NonNull LiteRtGraph graph, @NonNull String key) {
            call = new GraphCall(graph, key);
            if (call.in.length != 3 || call.out.length != 1) throw new IllegalStateException(key + ": unexpected arity");
            int[] shape = call.inputShape(call.in[0]);
            if (shape.length != 3 || shape[2] != TinyAsrFeatures.BINS) throw new IllegalStateException(key + ": unexpected input " + Arrays.toString(shape));
            features = new float[shape[1] * shape[2]];
            steps = call.inputSize(call.in[1]);
            mask = new float[steps];
            encoded = new float[call.outputSize(call.out[0])];
        }

        @NonNull
        float[] run(int used, int language) {
            Arrays.fill(mask, 0f);
            Arrays.fill(mask, 0, used, 1f);
            call.input(call.in[0]).writeFloats(features, features.length);
            call.input(call.in[1]).writeFloats(mask, mask.length);
            call.input(call.in[2]).writeFloats(oneHot(language), LANGUAGE_SLOTS);
            call.run();
            call.read(call.out[0], encoded);
            return encoded;
        }
    }

    /** The joiner for one text or four: its larger output scores pieces, the other (not in every pack) moves. */
    private static final class Joiner {
        final GraphCall call;
        final String pieces;
        @Nullable final String moves;

        Joiner(@NonNull LiteRtGraph graph, @NonNull String key) {
            call = new GraphCall(graph, key);
            boolean second = call.out.length > 1 && call.outputSize(call.out[1]) > call.outputSize(call.out[0]);
            pieces = call.out[second ? 1 : 0];
            moves = call.out.length > 1 ? call.out[second ? 0 : 1] : null;
        }

        int scored() {
            return call.outputSize(pieces);
        }
    }

    /** {@link TinyAsrSearch.Graph} over the two small graphs and one encoded sound. */
    private static final class SmallGraphs implements TinyAsrSearch.Graph {
        private final float[] encoded;
        private final int language;
        private final GraphCall decoder;
        private final Joiner one, four;
        private final float[] frame = new float[TinyAsrSearch.BEAM * WIDTH];
        private final float[] texts = new float[TinyAsrSearch.BEAM * WIDTH];
        private final int pieces, moves;
        private final float[] pieceScores, moveScores;
        int joins;

        SmallGraphs(@NonNull float[] encoded, int language, @NonNull GraphCall decoder, @NonNull Joiner one, @NonNull Joiner four) {
            this.encoded = encoded;
            this.language = language;
            this.decoder = decoder;
            this.one = one;
            this.four = four;
            pieces = one.scored();
            moves = one.moves == null ? 0 : one.call.outputSize(one.moves);
            pieceScores = new float[TinyAsrSearch.BEAM * pieces];
            moveScores = new float[TinyAsrSearch.BEAM * moves];
        }

        @NonNull
        @Override
        public float[][] state(@NonNull int[] lastPieces, @Nullable float[][] before) {
            decoder.input(decoder.in[0]).writeInts(lastPieces, lastPieces.length);
            decoder.input(decoder.in[1]).writeFloats(oneHot(language), LANGUAGE_SLOTS);
            for (int i = 2; i < decoder.in.length; i++) {
                LiteRtGraph.Tensor memory = decoder.input(decoder.in[i]);
                if (before == null) memory.zero();
                else memory.writeFloats(before[i - 1], decoder.inputSize(decoder.in[i]));
            }
            decoder.run();
            float[][] state = new float[decoder.out.length][];
            for (int i = 0; i < state.length; i++) state[i] = decoder.read(decoder.out[i]);
            return state;
        }

        @Override
        public void join(int step, @NonNull float[][] states) {
            Joiner joiner = states.length > 1 ? four : one;
            int rows = states.length > 1 ? TinyAsrSearch.BEAM : 1;
            for (int r = 0; r < rows; r++) {
                System.arraycopy(encoded, step * WIDTH, frame, r * WIDTH, WIDTH);
                System.arraycopy(states[Math.min(r, states.length - 1)], 0, texts, r * WIDTH, WIDTH);
            }
            joiner.call.input(joiner.call.in[0]).writeFloats(frame, rows * WIDTH);
            joiner.call.input(joiner.call.in[1]).writeFloats(texts, rows * WIDTH);
            joiner.call.run();
            joiner.call.read(joiner.pieces, pieceScores);
            if (joiner.moves != null) joiner.call.read(joiner.moves, moveScores);
            joins++;
        }

        @Override
        public float piece(int row, int id) {
            return pieceScores[row * pieces + id];
        }

        @Override
        public float move(int row, int steps) {
            return moveScores[row * moves + steps];
        }

        @Override
        public int moves() {
            return moves;
        }
    }

    @NonNull
    private static float[] oneHot(int language) {
        float[] out = new float[LANGUAGE_SLOTS];
        out[language] = 1f;
        return out;
    }

    /** The encoder of the pack that has {@code voice}, beside the model file. */
    @NonNull
    private static File encoder(@NonNull TaiModelSpec spec, @NonNull TinyAsrPacks.Voice voice) {
        return new File(new File(spec.localPath).getAbsoluteFile().getParentFile(), voice.pack + "." + TinyAsrPacks.FILES[0]);
    }

    /** The encoders of the packs a request needs: its voices', else the model file. */
    @NonNull
    private static Set<File> encoders(@NonNull TaiModelSpec spec, @NonNull SttAsk ask) {
        Set<File> out = new LinkedHashSet<>();
        for (TinyAsrPacks.Voice voice : ask.voices) out.add(encoder(spec, voice));
        if (out.isEmpty()) out.add(new File(spec.localPath).getAbsoluteFile());
        return out;
    }

    /** What the names of a pack's files begin with: {@code fr-de.}, or nothing for a pack in a folder of its own. */
    @NonNull
    private static String prefix(@NonNull File encoder) {
        String name = encoder.getName();
        return name.endsWith("." + TinyAsrPacks.FILES[0]) ? name.substring(0, name.length() - TinyAsrPacks.FILES[0].length()) : "";
    }

    @Nullable
    private JSONObject checkFiles(@NonNull TaiModelSpec spec, @NonNull SttAsk ask) throws JSONException {
        if (spec.localPath == null || spec.localPath.trim().isEmpty()) {
            return error(404, "model_file_missing", "Speech model file is missing.");
        }
        for (File encoder : encoders(spec, ask)) {
            if (!encoder.isFile() || !encoder.canRead()) {
                return error(404, "model_file_not_readable", "Speech model file is missing or unreadable.");
            }
            for (int i = 1; i < TinyAsrPacks.FILES.length; i++) {
                File file = new File(encoder.getParentFile(), prefix(encoder) + TinyAsrPacks.FILES[i]);
                if (!file.isFile() || !file.canRead()) {
                    return error(409, "stt_pack_incomplete", "TinyASR requires " + file.getName() + " next to the encoder; re-download the speech model.");
                }
            }
        }
        return null;
    }

    /** Loads what the request needs, as far as memory has room; the rest waits for its turn in {@link #pack}. */
    private void ensureLoaded(@NonNull TaiModelSpec spec, @NonNull SttAsk ask) throws Exception {
        SttAccelerator requested = accelerators.get();
        if (!packs.isEmpty() && (requested != loadedRequest || !spec.id.equals(loadedModelId))) close();
        loadedRequest = requested;
        loadedModelId = spec.id;
        Set<File> needed = encoders(spec, ask);
        boolean all = true, any = false;
        for (File encoder : needed) {
            boolean loaded = packs.containsKey(encoder.getPath());
            all &= loaded;
            any |= loaded;
        }
        if (all) return;
        // Only a request that needs a new pack closes the others: a phrase's later drafts listen for one language.
        for (Iterator<Map.Entry<String, Loaded>> each = packs.entrySet().iterator(); each.hasNext(); ) {
            Map.Entry<String, Loaded> pack = each.next();
            if (needed.contains(new File(pack.getKey()))) continue;
            pack.getValue().close();
            each.remove();
        }
        try {
            for (File encoder : needed) {
                if (packs.containsKey(encoder.getPath())) continue;
                if (any && !room.getAsBoolean()) break;
                pack(spec, encoder);
                any = true;
            }
        } catch (Throwable t) {
            close();
            throw t;
        }
    }

    /** The pack of {@code encoder}, loaded now if it is not; without room for it, others are closed first. */
    @NonNull
    private Loaded pack(@NonNull TaiModelSpec spec, @NonNull File encoder) throws Exception {
        Loaded pack = packs.remove(encoder.getPath());
        if (pack == null) {
            while (!packs.isEmpty() && !room.getAsBoolean()) {
                Iterator<Loaded> oldest = packs.values().iterator();
                oldest.next().close();
                oldest.remove();
            }
            pack = load(spec, encoder, loadedRequest == null ? SttAccelerator.AUTO : loadedRequest);
            packs.put(encoder.getPath(), pack);
            register(spec, pack.bytes);
        } else {
            packs.put(encoder.getPath(), pack);
        }
        return pack;
    }

    /** Tells the residency what the packs hold now, and the history what the one just loaded took. */
    private void register(@NonNull TaiModelSpec spec, long loadedBytes) {
        long measured = 0L;
        for (Loaded pack : packs.values()) measured = pack.bytes < 0L || measured < 0L ? -1L : measured + pack.bytes;
        residency.register(TaiResidency.Entry.stt(spec, WINDOW_SECONDS).withMeasured(measured >= 0L ? measured : null));
        residency.setBusy(TaiResidency.Kind.STT, spec.id, hearing);
        if (loadedBytes >= 0L && appContext != null) {
            TaiRuntimeHistory.recordMeasuredLoad(appContext, spec, TaiDeviceCapabilities.detect(appContext),
                TaiModelSpec.BACKEND_LITERT_LM, "gpu".equals(accelerator()) ? "gpu" : "cpu", 0, loadedBytes);
        }
    }

    @NonNull
    private Loaded load(@NonNull TaiModelSpec spec, @NonNull File model, @NonNull SttAccelerator requested) throws Exception {
        File dir = model.getParentFile();
        String prefix = prefix(model);
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        TaiLoadMeter meter = TaiLoadMeter.start(appContext);
        Loaded pack = new Loaded();
        try {
            pack.decoder = smallGraphs.load(new File(dir, prefix + DECODER_FILE), 1);
            pack.decode = new GraphCall(pack.decoder, "serving_default");
            pack.joiner = smallGraphs.load(new File(dir, prefix + JOINER_FILE), 1);
            pack.joinOne = new Joiner(pack.joiner, "serving_default");
            pack.joinFour = new Joiner(pack.joiner, "four");
            SttGraphChooser.Opened opened = chooser.open(model, threads, requested, memories.apply(spec), (loaded, verify) -> {
                String[] keys = loaded.signatureKeys();
                Window[] bound = new Window[keys.length];
                for (int i = 0; i < keys.length; i++) bound[i] = new Window(loaded, keys[i]);
                Arrays.sort(bound, (a, b) -> Integer.compare(a.steps, b.steps));
                pack.windows = bound;
                if (verify) verifySane(bound[0]);
            });
            pack.encoder = opened.graph;
            pack.accelerator = opened.accelerator;
            pack.fallback = opened.fallbackReason;
        } catch (Throwable t) {
            // The chooser has closed every graph it opened; the small ones are ours to close.
            pack.close();
            throw t;
        } finally {
            pack.bytes = meter.stop();
        }
        return pack;
    }

    /** Proves a GPU encoder sane before it is kept: a fixed tone must come out finite and not flat. */
    private void verifySane(@NonNull Window window) {
        float[] tone = new float[TinyAsrFeatures.SAMPLE_RATE];
        for (int i = 0; i < tone.length; i++) tone[i] = (float) (0.2 * Math.sin(2 * Math.PI * 220 * i / TinyAsrFeatures.SAMPLE_RATE));
        int frames = frames(tone.length);
        features.write(tone, frames, window.features);
        Arrays.fill(window.features, frames * TinyAsrFeatures.BINS, window.features.length, TinyAsrFeatures.SILENCE);
        WhisperSttRuntime.requireSane(Arrays.copyOf(window.run((frames - 7) / 2, 0), (frames - 7) / 4 * WIDTH), "encoder output");
    }

    private void putAccelerator(@NonNull JSONObject response) throws JSONException {
        response.put("accelerator", accelerator());
        for (Loaded pack : packs.values()) {
            if (!pack.fallback.isEmpty()) response.put("acceleratorFallback", pack.fallback);
        }
    }

    /** What the encoders run on: the CPU as soon as one of them does. */
    @NonNull
    private String accelerator() {
        String all = "";
        for (Loaded pack : packs.values()) all = all.isEmpty() || !"gpu".equals(pack.accelerator) ? pack.accelerator : all;
        return all;
    }

    @NonNull
    private static String message(@NonNull Throwable t) {
        return t.getMessage() == null || t.getMessage().trim().isEmpty() ? t.getClass().getSimpleName() : t.getMessage();
    }

    @NonNull
    private static JSONObject error(int status, @NonNull String code, @NonNull String message) throws JSONException {
        JSONObject error = new JSONObject();
        error.put("message", message);
        error.put("type", status >= 500 ? "server_error" : "invalid_request_error");
        error.put("code", code);
        JSONObject response = new JSONObject();
        response.put("ok", false);
        response.put("error", error);
        response.put("_statusCode", status);
        return response;
    }

    @Override
    public synchronized void close() {
        for (Loaded pack : packs.values()) pack.close();
        packs.clear();
        texts.clear();
        if (loadedModelId != null) residency.deregister(TaiResidency.Kind.STT, loadedModelId);
        loadedModelId = null;
        loadedRequest = null;
    }
}
