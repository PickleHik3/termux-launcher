package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * On-device speech-to-text on TinyASR as converted for LiteRT ({@code litert-community/TinyASR}): a
 * pack of one to twelve languages in a directory of its own, made of the encoder (the model file:
 * {@code encode_5s}, {@code encode_10s} and {@code encode_20s} over one set of weights), a small
 * {@code decoder.tflite} and {@code joiner.tflite}, {@code config.json} and {@code tokens.json}. The
 * front end is {@link TinyAsrFeatures}, the search {@link TinyAsrSearch}, the text {@link TinyAsrPack}.
 *
 * <p>The model writes punctuation and capitals itself. It does not find the language: the caller's
 * language, else its hint, picks one of the pack's, and a pack that hears neither uses its first.
 * There is no prompt, so {@code biasText} is accepted and ignored.
 *
 * <p>The encoder runs on LiteRT's CompiledModel on the accelerator {@link SttAccelerator#requested()}
 * names, with the same proof and per-model memory as the other speech runtimes
 * ({@link SttGraphChooser}); the two small graphs always run on one CPU thread, where a call costs less
 * than a trip to the GPU. Locking and residency follow {@link WhisperSttRuntime}.
 */
final class TinyAsrSttRuntime implements SttRuntime {
    static final String RUNTIME_NAME = "tinyasr";
    /** The architecture the catalog gives TinyASR packs; the router picks this runtime by it. */
    static final String ARCHITECTURE = "tinyasr";
    static final String DECODER_FILE = "decoder.tflite";
    static final String JOINER_FILE = "joiner.tflite";
    /** What must stand beside the encoder. */
    static final String[] SIDECARS = {DECODER_FILE, JOINER_FILE, TinyAsrPack.CONFIG_FILE, TinyAsrPack.TOKENS_FILE};
    static final int WINDOW_SECONDS = 20;
    /** The last word comes out only after some silence. */
    private static final int TAIL_SAMPLES = 12800;
    /** The longest sound the 20 s window holds with that silence. */
    private static final int MAX_SAMPLES = 19 * TinyAsrFeatures.SAMPLE_RATE;
    private static final int LANGUAGE_SLOTS = 16;
    private static final int WIDTH = 512;

    private final TaiResidency residency;
    @Nullable private final Context appContext;
    private final SttGraphChooser chooser;
    private final LiteRtGraph.Loader smallGraphs;
    private final Supplier<SttAccelerator> accelerators;
    private final Function<TaiModelSpec, SttGraphChooser.Memory> memories;
    private final TinyAsrFeatures features = new TinyAsrFeatures();

    @Nullable private LiteRtGraph encoder;
    @Nullable private LiteRtGraph decoder;
    @Nullable private LiteRtGraph joiner;
    @Nullable private TinyAsrPack pack;
    /** Shortest first. */
    @NonNull private Window[] windows = new Window[0];
    @Nullable private GraphCall decoderCall;
    @Nullable private Joiner joinerOne, joinerFour;
    @Nullable private SttAccelerator loadedRequest;
    private String loadedAccelerator = "";
    private String loadedFallback = "";
    @Nullable private String loadedModelId;
    @Nullable private String loadedModelPath;

    TinyAsrSttRuntime(@NonNull TaiResidency residency, @Nullable Context context) {
        this(residency, context, SttGraphChooser.standard(), InterpreterGraph.LOADER, SttAccelerator::requested);
    }

    TinyAsrSttRuntime(@NonNull TaiResidency residency, @Nullable Context context, @NonNull SttGraphChooser chooser,
                      @NonNull LiteRtGraph.Loader smallGraphs, @NonNull Supplier<SttAccelerator> accelerators) {
        this.residency = residency;
        this.appContext = context == null ? null : context.getApplicationContext();
        this.chooser = chooser;
        this.smallGraphs = smallGraphs;
        this.accelerators = accelerators;
        Context app = appContext;
        this.memories = app == null ? spec -> SttGraphChooser.NO_MEMORY
            : spec -> new SttGpuMemory(app, spec, TaiDeviceCapabilities.detect(app));
    }

    synchronized boolean isLoaded(@NonNull String modelId) {
        return encoder != null && modelId.equals(loadedModelId);
    }

    @NonNull
    @Override
    public synchronized JSONObject warm(@NonNull TaiModelSpec spec) throws JSONException {
        JSONObject refusal = checkFiles(spec);
        if (refusal != null) return refusal;
        long started = System.currentTimeMillis();
        boolean wasLoaded = isLoaded(spec.id);
        try {
            ensureLoaded(spec);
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
        return transcribe(spec, audioFile, language, null, biasText);
    }

    @NonNull
    @Override
    public synchronized JSONObject transcribe(@NonNull TaiModelSpec spec, @NonNull File audioFile,
                                              @Nullable String language, @Nullable String languageHint,
                                              @Nullable String biasText) throws JSONException {
        JSONObject refusal = checkFiles(spec);
        if (refusal != null) return refusal;
        float[] audio;
        try {
            audio = WhisperAudio.read(audioFile);
        } catch (Exception e) {
            return error(400, "stt_audio_unreadable", "Audio could not be read: " + message(e));
        }
        long loadStarted = System.currentTimeMillis();
        try {
            ensureLoaded(spec);
        } catch (Throwable t) {
            return error(500, "stt_load_failed", "TinyASR failed to load: " + message(t));
        }
        long loadMs = System.currentTimeMillis() - loadStarted;
        TinyAsrPack pack = this.pack;
        if (pack == null) return error(500, "stt_load_failed", "TinyASR is not loaded.");
        int asked = pack.languageIndex(language);
        int hinted = asked >= 0 ? asked : pack.languageIndex(languageHint);
        int spoken = Math.max(0, hinted);
        StringBuilder text = new StringBuilder();
        JSONArray segments = new JSONArray();
        Timings times = new Timings();
        List<int[]> pieces = WhisperSegmenter.splitPoints(audio, MAX_SAMPLES);
        residency.setBusy(TaiResidency.Kind.STT, spec.id, true);
        try {
            for (int[] bounds : pieces) {
                if (bounds[1] <= bounds[0]) continue;
                String heard = pack.text(hear(Arrays.copyOfRange(audio, bounds[0], bounds[1]), spoken, TinyAsrSearch.BEAM, times));
                if (heard.isEmpty()) continue;
                if (text.length() > 0) text.append(' ');
                text.append(heard);
                JSONObject segment = new JSONObject();
                segment.put("text", heard);
                segment.put("start", bounds[0] / (double) TinyAsrFeatures.SAMPLE_RATE);
                segment.put("end", bounds[1] / (double) TinyAsrFeatures.SAMPLE_RATE);
                segments.put(segment);
            }
        } catch (Throwable t) {
            return error(500, "stt_inference_failed", "TinyASR failed: " + message(t));
        } finally {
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
        response.put("language", pack.languages[spoken]);
        response.put("languageSource", asked >= 0 ? "request" : hinted >= 0 ? "hint" : "pack");
        response.put("duration", audio.length / (double) TinyAsrFeatures.SAMPLE_RATE);
        response.put("segments", segments);
        response.put("windowSeconds", WINDOW_SECONDS);
        response.put("biased", false);
        response.put("timings", timings);
        putAccelerator(response);
        response.put("_backend", TaiModelSpec.BACKEND_LITERT_LM);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    private static final class Timings {
        long mel, encode, search;
        int joins;
    }

    /** The pieces heard in one sound of at most {@link #MAX_SAMPLES}. */
    @NonNull
    private List<TinyAsrSearch.Piece> hear(@NonNull float[] sound, int language, int beam, @NonNull Timings times) {
        TinyAsrPack pack = this.pack;
        GraphCall decoderCall = this.decoderCall;
        Joiner joinerOne = this.joinerOne, joinerFour = this.joinerFour;
        if (pack == null || decoderCall == null || joinerOne == null || joinerFour == null) throw new IllegalStateException("STT runtime is not loaded.");
        int frames = frames(sound.length);
        int used = Math.max(0, (frames - 7) / 2);
        Window window = null;
        for (Window candidate : windows) {
            if (candidate.steps >= used) {
                window = candidate;
                break;
            }
        }
        if (window == null) throw new IllegalArgumentException("The sound is too long.");
        long t0 = System.nanoTime();
        features.write(sound, frames, window.features);
        Arrays.fill(window.features, frames * TinyAsrFeatures.BINS, window.features.length, TinyAsrFeatures.SILENCE);
        long t1 = System.nanoTime();
        float[] encoded = window.run(used, language);
        long t2 = System.nanoTime();
        SmallGraphs graphs = new SmallGraphs(encoded, language, decoderCall, joinerOne, joinerFour);
        List<TinyAsrSearch.Piece> found = TinyAsrSearch.search(graphs, used / 2,
            pack.allowed(language, joinerOne.scored()), pack.context, beam);
        long t3 = System.nanoTime();
        times.mel += t1 - t0;
        times.encode += t2 - t1;
        times.search += t3 - t2;
        times.joins += graphs.joins;
        return found;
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

    @Nullable
    private JSONObject checkFiles(@NonNull TaiModelSpec spec) throws JSONException {
        if (spec.localPath == null || spec.localPath.trim().isEmpty()) {
            return error(404, "model_file_missing", "Speech model file is missing.");
        }
        File modelFile = new File(spec.localPath);
        if (!modelFile.isFile() || !modelFile.canRead()) {
            return error(404, "model_file_not_readable", "Speech model file is missing or unreadable.");
        }
        for (String name : SIDECARS) {
            File file = new File(modelFile.getParentFile(), name);
            if (!file.isFile() || !file.canRead()) {
                return error(409, "stt_pack_incomplete", "TinyASR requires " + name + " next to the encoder; re-download the speech model.");
            }
        }
        return null;
    }

    private void ensureLoaded(@NonNull TaiModelSpec spec) throws Exception {
        File modelFile = new File(spec.localPath);
        String modelPath = modelFile.getAbsolutePath();
        SttAccelerator requested = accelerators.get();
        if (encoder != null && modelPath.equals(loadedModelPath) && requested == loadedRequest) return;
        close();
        File dir = modelFile.getParentFile();
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        TaiLoadMeter meter = TaiLoadMeter.start(appContext);
        long measured;
        SttGraphChooser.Opened opened;
        try {
            pack = TinyAsrPack.fromDirectory(dir);
            decoder = smallGraphs.load(new File(dir, DECODER_FILE), 1);
            decoderCall = new GraphCall(decoder, "serving_default");
            joiner = smallGraphs.load(new File(dir, JOINER_FILE), 1);
            joinerOne = new Joiner(joiner, "serving_default");
            joinerFour = new Joiner(joiner, "four");
            opened = chooser.open(modelFile, threads, requested, memories.apply(spec), (loaded, verify) -> {
                encoder = loaded;
                String[] keys = loaded.signatureKeys();
                Window[] bound = new Window[keys.length];
                for (int i = 0; i < keys.length; i++) bound[i] = new Window(loaded, keys[i]);
                Arrays.sort(bound, (a, b) -> Integer.compare(a.steps, b.steps));
                windows = bound;
                if (verify) verifySane(bound[0]);
            });
        } catch (Throwable t) {
            // The chooser has closed every graph it opened; the small ones are ours to close.
            encoder = null;
            close();
            throw t;
        } finally {
            measured = meter.stop();
        }
        encoder = opened.graph;
        loadedRequest = requested;
        loadedAccelerator = opened.accelerator;
        loadedFallback = opened.fallbackReason;
        loadedModelId = spec.id;
        loadedModelPath = modelPath;
        residency.register(TaiResidency.Entry.stt(spec, WINDOW_SECONDS).withMeasured(measured >= 0L ? measured : null));
        if (measured >= 0L && appContext != null) {
            TaiRuntimeHistory.recordMeasuredLoad(appContext, spec, TaiDeviceCapabilities.detect(appContext),
                TaiModelSpec.BACKEND_LITERT_LM, "gpu".equals(loadedAccelerator) ? "gpu" : "cpu", 0, measured);
        }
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
        response.put("accelerator", loadedAccelerator);
        if (!loadedFallback.isEmpty()) response.put("acceleratorFallback", loadedFallback);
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
        for (LiteRtGraph graph : new LiteRtGraph[] {encoder, decoder, joiner}) {
            if (graph != null) graph.close();
        }
        encoder = decoder = joiner = null;
        pack = null;
        windows = new Window[0];
        decoderCall = null;
        joinerOne = joinerFour = null;
        if (loadedModelId != null) residency.deregister(TaiResidency.Kind.STT, loadedModelId);
        loadedModelId = null;
        loadedModelPath = null;
        loadedRequest = null;
        loadedAccelerator = loadedFallback = "";
    }
}
