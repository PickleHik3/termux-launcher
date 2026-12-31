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
 * On-device speech-to-text on Parakeet Redux ({@code litert-community/parakeet-redux}, Moondream's
 * ternary-encoder version of NVIDIA's Parakeet TDT 0.6B v3): the same 25 languages and the same
 * tokenizer as {@link ParakeetSttRuntime}'s graph, in little over half the download, hearing 10 s at
 * once instead of 5. The encoder is the model file; beside it are {@code mel.tflite} (the front end:
 * sound in, log-mel frames and masks out), {@code decoder.tflite} ({@code predict} and
 * {@code joint}) and {@code tokenizer.json}.
 *
 * <p>The graphs take the sound's real length, so a short phrase is masked and not padded with noise.
 * The model finds the language itself; {@code language} and {@code biasText} are accepted and
 * ignored. Accelerator choice, locking and residency are those of the other speech runtimes.
 */
final class ParakeetReduxSttRuntime implements SttRuntime {
    static final String RUNTIME_NAME = "parakeet-redux";
    /** The architecture the catalog gives it; the router picks this runtime by it. */
    static final String ARCHITECTURE = "parakeet-redux";
    static final String MEL_FILE = "mel.tflite";
    static final String DECODER_FILE = "decoder.tflite";
    static final String TOKENIZER_FILE = "tokenizer.json";
    static final String[] SIDECARS = {MEL_FILE, DECODER_FILE, TOKENIZER_FILE};
    private static final int SAMPLE_RATE = 16000;
    private static final int BLANK = 8192;
    private static final int END_OF_TEXT = 3;
    private static final int PIECES = BLANK + 1;
    private static final int DURATIONS = 5;
    /** Pieces written at one frame, at most. */
    private static final int MOST_AT_ONE_FRAME = 10;

    private final TaiResidency residency;
    @Nullable private final Context appContext;
    private final SttGraphChooser chooser;
    private final LiteRtGraph.Loader smallGraphs;
    private final Supplier<SttAccelerator> accelerators;
    private final Function<TaiModelSpec, SttGraphChooser.Memory> memories;

    @Nullable private LiteRtGraph encoder, front, decoder;
    @Nullable private GraphCall mel, encode, predict, joint;
    @Nullable private ParakeetTokenizer tokenizer;
    private int windowSamples;
    private int width;
    @Nullable private SttAccelerator loadedRequest;
    private String loadedAccelerator = "";
    private String loadedFallback = "";
    @Nullable private String loadedModelId;
    @Nullable private String loadedModelPath;

    ParakeetReduxSttRuntime(@NonNull TaiResidency residency, @Nullable Context context) {
        this(residency, context, SttGraphChooser.standard(), InterpreterGraph.LOADER, SttAccelerator::requested);
    }

    ParakeetReduxSttRuntime(@NonNull TaiResidency residency, @Nullable Context context, @NonNull SttGraphChooser chooser,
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
            return error(500, "stt_load_failed", "Parakeet model failed to load: " + message(t));
        }
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("model", spec.id);
        response.put("loaded", true);
        response.put("alreadyLoaded", wasLoaded);
        response.put("windowSeconds", windowSamples / SAMPLE_RATE);
        response.put("loadMs", System.currentTimeMillis() - started);
        putAccelerator(response);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    @NonNull
    @Override
    public synchronized JSONObject transcribe(@NonNull TaiModelSpec spec, @NonNull File audioFile,
                                              @Nullable String language, @Nullable String biasText) throws JSONException {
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
            return error(500, "stt_load_failed", "Parakeet model failed to load: " + message(t));
        }
        long loadMs = System.currentTimeMillis() - loadStarted;
        ParakeetTokenizer vocabulary = tokenizer;
        if (vocabulary == null) return error(500, "stt_load_failed", "Parakeet is not loaded.");
        StringBuilder text = new StringBuilder();
        JSONArray segments = new JSONArray();
        Timings times = new Timings();
        List<int[]> pieces = WhisperSegmenter.splitPoints(audio, windowSamples);
        residency.setBusy(TaiResidency.Kind.STT, spec.id, true);
        try {
            for (int[] bounds : pieces) {
                if (bounds[1] <= bounds[0]) continue;
                String heard = vocabulary.decode(hear(Arrays.copyOfRange(audio, bounds[0], bounds[1]), times));
                if (heard.isEmpty()) continue;
                if (text.length() > 0) text.append(' ');
                text.append(heard);
                JSONObject segment = new JSONObject();
                segment.put("text", heard);
                segment.put("start", bounds[0] / (double) SAMPLE_RATE);
                segment.put("end", bounds[1] / (double) SAMPLE_RATE);
                segments.put(segment);
            }
        } catch (Throwable t) {
            return error(500, "stt_inference_failed", "Parakeet inference failed: " + message(t));
        } finally {
            residency.setBusy(TaiResidency.Kind.STT, spec.id, false);
        }
        JSONObject timings = new JSONObject();
        timings.put("loadMs", loadMs);
        timings.put("melMs", times.mel / 1_000_000L);
        timings.put("encodeMs", times.encode / 1_000_000L);
        timings.put("decodeMs", times.decode / 1_000_000L);
        timings.put("decodeSteps", times.steps);
        timings.put("pieces", pieces.size());
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("text", text.toString());
        response.put("model", spec.id);
        response.put("language", language == null || language.trim().isEmpty() ? "auto" : language.trim());
        response.put("duration", audio.length / (double) SAMPLE_RATE);
        response.put("segments", segments);
        response.put("windowSeconds", windowSamples / SAMPLE_RATE);
        response.put("biased", false);
        response.put("timings", timings);
        putAccelerator(response);
        response.put("_backend", TaiModelSpec.BACKEND_LITERT_LM);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    private static final class Timings {
        long mel, encode, decode;
        int steps;
    }

    /** The token ids heard in one sound of at most one window: greedy TDT decoding. */
    @NonNull
    private int[] hear(@NonNull float[] sound, @NonNull Timings times) {
        GraphCall mel = this.mel, encode = this.encode, predict = this.predict, joint = this.joint;
        if (mel == null || encode == null || predict == null || joint == null) throw new IllegalStateException("STT runtime is not loaded.");
        long t0 = System.nanoTime();
        mel.input("audio").writeFloats(Arrays.copyOf(sound, windowSamples), windowSamples);
        mel.input("n_valid").writeInts(new int[] {Math.min(sound.length, windowSamples)}, 1);
        mel.run();
        float[] features = mel.read("features"), melMask = mel.read("mel_mask"), frameMask = mel.read("frame_mask");
        long t1 = System.nanoTime();
        encode.input("features").writeFloats(features, features.length);
        encode.input("mel_mask").writeFloats(melMask, melMask.length);
        encode.run();
        float[] encoded = encode.read("enc");
        long t2 = System.nanoTime();
        int frames = 0;
        for (float valid : frameMask) if (valid > 0.5f) frames++;

        LiteRtGraph.Tensor h = predict.input("h"), c = predict.input("c"), token = predict.input("token");
        h.zero();
        c.zero();
        token.writeInts(new int[] {BLANK}, 1);
        predict.run();
        float[] text = predict.read("dec_out");
        float[] frame = new float[width];
        float[] logits = new float[PIECES + DURATIONS];
        int[] ids = new int[frames * MOST_AT_ONE_FRAME];
        int found = 0, here = 0, t = 0;
        while (t < frames && found < ids.length) {
            System.arraycopy(encoded, t * width, frame, 0, width);
            joint.input("enc_frame").writeFloats(frame, width);
            joint.input("dec_out").writeFloats(text, width);
            joint.run();
            joint.read("logits", logits);
            times.steps++;
            int id = argmax(logits, 0, PIECES), move = argmax(logits, PIECES, DURATIONS);
            if (id == END_OF_TEXT) break;
            if (id == BLANK) {
                move = Math.max(1, move);
            } else {
                ids[found++] = id;
                float[] nextH = predict.read("h_out"), nextC = predict.read("c_out");
                token.writeInts(new int[] {id}, 1);
                h.writeFloats(nextH, nextH.length);
                c.writeFloats(nextC, nextC.length);
                predict.run();
                predict.read("dec_out", text);
                if (++here >= MOST_AT_ONE_FRAME) move = Math.max(1, move);
            }
            if (move > 0) here = 0;
            t += move;
        }
        long t3 = System.nanoTime();
        times.mel += t1 - t0;
        times.encode += t2 - t1;
        times.decode += t3 - t2;
        return Arrays.copyOf(ids, found);
    }

    /** The place, counted from {@code from}, of the largest of {@code count} values. */
    private static int argmax(@NonNull float[] values, int from, int count) {
        int best = 0;
        for (int i = 1; i < count; i++) if (values[from + i] > values[from + best]) best = i;
        return best;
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
                return error(409, "stt_pack_incomplete", "Parakeet requires " + name + " next to the encoder; re-download the speech model.");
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
            tokenizer = ParakeetTokenizer.fromFile(new File(dir, TOKENIZER_FILE));
            front = smallGraphs.load(new File(dir, MEL_FILE), 1);
            mel = new GraphCall(front, "serving_default");
            windowSamples = mel.inputSize("audio");
            decoder = smallGraphs.load(new File(dir, DECODER_FILE), 1);
            predict = new GraphCall(decoder, "predict");
            joint = new GraphCall(decoder, "joint");
            width = joint.inputSize("enc_frame");
            opened = chooser.open(modelFile, threads, requested, memories.apply(spec), (loaded, verify) -> {
                encoder = loaded;
                encode = new GraphCall(loaded, "serving_default");
                if (verify) verifySane(encode);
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
        residency.register(TaiResidency.Entry.stt(spec, windowSamples / SAMPLE_RATE).withMeasured(measured >= 0L ? measured : null));
        if (measured >= 0L && appContext != null) {
            TaiRuntimeHistory.recordMeasuredLoad(appContext, spec, TaiDeviceCapabilities.detect(appContext),
                TaiModelSpec.BACKEND_LITERT_LM, "gpu".equals(loadedAccelerator) ? "gpu" : "cpu", 0, measured);
        }
    }

    /** Proves a GPU encoder sane before it is kept: a fixed pattern must come out finite and not flat. */
    private static void verifySane(@NonNull GraphCall encode) {
        float[] pattern = new float[encode.inputSize("features")];
        for (int i = 0; i < pattern.length; i++) pattern[i] = (float) Math.sin(i * 0.37);
        float[] mask = new float[encode.inputSize("mel_mask")];
        Arrays.fill(mask, 1f);
        encode.input("features").writeFloats(pattern, pattern.length);
        encode.input("mel_mask").writeFloats(mask, mask.length);
        encode.run();
        WhisperSttRuntime.requireSane(encode.read("enc"), "encoder output");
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
        for (LiteRtGraph graph : new LiteRtGraph[] {encoder, front, decoder}) {
            if (graph != null) graph.close();
        }
        encoder = front = decoder = null;
        mel = encode = predict = joint = null;
        tokenizer = null;
        if (loadedModelId != null) residency.deregister(TaiResidency.Kind.STT, loadedModelId);
        loadedModelId = null;
        loadedModelPath = null;
        loadedRequest = null;
        loadedAccelerator = loadedFallback = "";
    }
}
