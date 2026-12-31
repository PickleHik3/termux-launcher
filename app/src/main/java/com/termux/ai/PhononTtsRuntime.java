package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On-device speech with Phonon 31M ({@code gradium/phonon-31m-en}, Apache-2.0, English, 24 kHz) through
 * Gradium's own engine ({@link PhononNative}), on the CPU. The engine cuts the text into sentences and
 * reads out numbers, addresses and the like itself, and hands audio over while a sentence is still
 * being spoken, so the first sound comes after a few tenths of a second however long the sentence, and
 * a stop is heard at once rather than at the end of it.
 *
 * <p>A folder holds the q8 weights (the model file), {@code config.json}, {@code tokenizer.json} and one
 * file a voice ({@link TaiTtsVoices#PHONON}). The engine has one pace, so another speed is made from its
 * audio ({@link SpeechStretch}). Locking and residency follow {@link KittenTtsRuntime}.
 */
final class PhononTtsRuntime implements TtsRuntime {
    static final String RUNTIME_NAME = "phonon";
    /** The architecture the catalogue gives Phonon entries. */
    static final String ARCHITECTURE = "phonon";
    static final String WEIGHTS_FILE = "model.q8.gguf";
    static final String CONFIG_FILE = "config.json";
    static final String TOKENIZER_FILE = "tokenizer.json";
    /** Every file next to the weights that a load needs. */
    static final String[] SIDECAR_FILES = {CONFIG_FILE, TOKENIZER_FILE, voiceFile(TaiTtsVoices.EDWIN),
        voiceFile(TaiTtsVoices.FREYA), voiceFile(TaiTtsVoices.HARPER), voiceFile(TaiTtsVoices.MILES)};

    /**
     * How much is made before the first piece is handed over, and in every later one. The engine makes
     * 80 ms at a time: handing those on singly would start the sound with nothing in reserve, and write
     * a file each for the API.
     */
    private static final int FIRST_PIECE = SAMPLE_RATE * 32 / 100;
    private static final int PIECE = SAMPLE_RATE / 2;

    private static final Pattern PARAGRAPH = Pattern.compile("\\n\\s*\\n");
    private static final Pattern WHITE_SPACE = Pattern.compile("\\s+");
    private static final Pattern ENDED = Pattern.compile(".*[.!?…:;,][\"')\\]”’]*$");

    private final TaiResidency residency;
    @Nullable private final Context appContext;

    /** The engine's own, 0 when nothing is loaded; under this object's monitor like the rest. */
    private long handle;
    @Nullable private String loadedModelId;
    @Nullable private File loadedModel;
    private final Set<String> voices = new HashSet<>();
    /** Set by {@link #interrupt}, cleared when the next utterance starts; read as each piece arrives. */
    private volatile boolean interruptRequested;

    PhononTtsRuntime(@NonNull TaiResidency residency, @Nullable Context context) {
        this.residency = residency;
        this.appContext = context == null ? null : context.getApplicationContext();
    }

    @NonNull
    static String voiceFile(@NonNull String voice) {
        return "voice-" + voice.toLowerCase(java.util.Locale.ROOT) + ".safetensors";
    }

    @Override
    public synchronized boolean isLoaded(@NonNull String modelId) {
        return handle != 0L && modelId.equals(loadedModelId);
    }

    @NonNull
    @Override
    public synchronized JSONObject warm(@NonNull TaiModelSpec spec) throws JSONException {
        JSONObject refusal = TtsRuntime.checkFiles(spec, SIDECAR_FILES);
        if (refusal != null) return refusal;
        long started = System.currentTimeMillis();
        boolean wasLoaded = isLoaded(spec.id);
        try {
            ensureLoaded(spec);
        } catch (RuntimeException e) {
            return TtsRuntime.error(500, "tts_load_failed", "Speech model failed to load: " + TtsRuntime.message(e));
        }
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("model", spec.id);
        response.put("loaded", true);
        response.put("alreadyLoaded", wasLoaded);
        response.put("loadMs", System.currentTimeMillis() - started);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    @NonNull
    @Override
    public synchronized JSONObject synthesize(@NonNull TaiModelSpec spec, @NonNull String text, @NonNull String voice,
                                              float speed, @NonNull Sink sink, @NonNull Cancellation requested)
            throws JSONException {
        interruptRequested = false;
        JSONObject refusal = TtsRuntime.checkFiles(spec, SIDECAR_FILES);
        if (refusal != null) return refusal;
        long started = System.currentTimeMillis();
        try {
            ensureLoaded(spec);
            if (voices.add(voice)) {
                try {
                    PhononNative.addVoice(handle, voice, new File(loadedModel.getParentFile(), voiceFile(voice)).getPath());
                } catch (RuntimeException e) {
                    voices.remove(voice);
                    throw e;
                }
            }
        } catch (RuntimeException e) {
            return TtsRuntime.error(500, "tts_load_failed", "Speech model failed to load: " + TtsRuntime.message(e));
        }
        long loadMs = System.currentTimeMillis() - started;
        Pieces pieces = new Pieces(speed, sink, () -> requested.isCancelled() || interruptRequested);
        String prose = prose(text);
        residency.setBusy(TaiResidency.Kind.TTS, spec.id, true);
        try {
            // Nothing to pronounce (punctuation only) is an utterance of no sound, not a failure.
            if (!prose.isEmpty()) PhononNative.speak(handle, prose, voice, pieces);
            pieces.finish();
        } catch (RuntimeException e) {
            if (!pieces.stopped) {
                return TtsRuntime.error(500, "tts_inference_failed", "Speech synthesis failed: " + TtsRuntime.message(e));
            }
        } finally {
            residency.setBusy(TaiResidency.Kind.TTS, spec.id, false);
        }
        JSONObject timings = new JSONObject();
        timings.put("loadMs", loadMs);
        timings.put("firstAudioMs", pieces.firstAtMs < 0 ? -1L : pieces.firstAtMs - started);
        timings.put("synthMs", System.currentTimeMillis() - started - loadMs);
        JSONObject response = new JSONObject();
        response.put("ok", true);
        response.put("model", spec.id);
        response.put("voice", voice);
        response.put("speed", speed);
        response.put("sampleRate", SAMPLE_RATE);
        // Where in the text a stop fell is not known, so only a text said in full is counted.
        if (!pieces.stopped) response.put("sentences", TaiTtsChunker.spans(text).size());
        response.put("samples", pieces.samples);
        response.put("audioSeconds", pieces.samples / (double) SAMPLE_RATE);
        response.put("cancelled", pieces.stopped);
        response.put("timings", timings);
        response.put("_runtime", RUNTIME_NAME);
        return response;
    }

    /**
     * {@code text} as running prose. A line break is a space, since a terminal selection wraps in the
     * middle of a sentence; a blank line ends one, which the engine would not hear without a full stop.
     */
    @NonNull
    @VisibleForTesting
    static String prose(@NonNull String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (String paragraph : PARAGRAPH.split(text.replace("\r\n", "\n"))) {
            String line = WHITE_SPACE.matcher(paragraph).replaceAll(" ").trim();
            if (line.codePoints().noneMatch(Character::isLetterOrDigit)) continue;
            if (out.length() > 0) {
                Matcher ended = ENDED.matcher(out);
                out.append(ended.matches() ? " " : ". ");
            }
            out.append(line);
        }
        return out.toString();
    }

    /** The engine's 80 ms pieces on their way to the sink: brought to the speed asked for and put together. */
    @VisibleForTesting
    static final class Pieces implements PhononNative.Sink {
        private final SpeechStretch stretch;
        private final Sink sink;
        private final Cancellation cancellation;
        private float[] waiting = new float[2 * PIECE];
        private int count;
        private int index;
        long samples;
        long firstAtMs = -1L;
        boolean stopped;

        Pieces(float speed, @NonNull Sink sink, @NonNull Cancellation cancellation) {
            stretch = new SpeechStretch(SAMPLE_RATE, speed);
            this.sink = sink;
            this.cancellation = cancellation;
        }

        @Override
        public boolean onAudio(@NonNull float[] audio) {
            add(stretch.feed(audio));
            return count < (index == 0 ? FIRST_PIECE : PIECE) ? !cancelled() : handOver();
        }

        void finish() {
            if (cancelled()) return;
            add(stretch.finish());
            if (count > 0) handOver();
        }

        private void add(@NonNull float[] audio) {
            if (count + audio.length > waiting.length) waiting = Arrays.copyOf(waiting, 2 * (count + audio.length));
            System.arraycopy(audio, 0, waiting, count, audio.length);
            count += audio.length;
        }

        private boolean handOver() {
            if (cancelled()) return false;
            if (firstAtMs < 0) firstAtMs = System.currentTimeMillis();
            float[] piece = Arrays.copyOf(waiting, count);
            samples += count;
            count = 0;
            if (!sink.onAudio(piece, piece.length, index++)) stopped = true;
            return !stopped;
        }

        private boolean cancelled() {
            if (cancellation.isCancelled()) stopped = true;
            return stopped;
        }
    }

    private void ensureLoaded(@NonNull TaiModelSpec spec) {
        File model = new File(spec.localPath);
        if (handle != 0L && model.equals(loadedModel)) return;
        close();
        PhononNative.ensureLibrary();
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        TaiLoadMeter meter = TaiLoadMeter.start(appContext);
        long measured;
        try {
            handle = PhononNative.open(model.getParent(), model.getName(), threads);
        } finally {
            measured = meter.stop();
        }
        loadedModelId = spec.id;
        loadedModel = model;
        residency.register(TaiResidency.Entry.tts(spec).withMeasured(measured >= 0L ? measured : null));
    }

    @Override
    public void interrupt() {
        interruptRequested = true;
    }

    @Override
    public synchronized void close() {
        if (handle != 0L) PhononNative.close(handle);
        handle = 0L;
        voices.clear();
        if (loadedModelId != null) residency.deregister(TaiResidency.Kind.TTS, loadedModelId);
        loadedModelId = null;
        loadedModel = null;
    }
}
