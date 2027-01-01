package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * One on-device text-to-speech engine as {@link MultiBackendTaiRuntime} drives it:
 * {@link KittenTtsRuntime} or {@link PhononTtsRuntime}, of which one at a time holds a model. Like
 * {@link SttRuntime}, an engine serialises synthesis, warm and {@link #close} on its own monitor (so
 * an eviction waits for a sentence in progress and never interrupts it), registers itself with {@link TaiResidency} as
 * {@link TaiResidency.Kind#TTS} after a load and deregisters on close.
 *
 * <p>Synthesis streams: {@link #synthesize} hands audio to the {@link Sink} as soon as it exists, so
 * a player can start while the rest is computed: KittenTTS a sentence at a time, Phonon also in the
 * middle of one. Answers are {@code ok, model, voice, speed, sampleRate, sentences (what was said in
 * full; Phonon leaves it out when stopped), samples, audioSeconds, timings{loadMs, firstAudioMs,
 * synthMs}, _runtime}, or {@code ok: false} with an {@code error} and
 * {@code _statusCode}.
 */
interface TtsRuntime extends AutoCloseable {
    /** Both engines speak at 24 kHz. */
    int SAMPLE_RATE = 24_000;

    /** Receives the next piece of mono float PCM at {@link #SAMPLE_RATE}, counted from 0; return false to stop early. */
    interface Sink {
        boolean onAudio(@NonNull float[] samples, int count, int index);
    }

    /** Polled between sentences and between graphs; true stops synthesis at the next check. */
    interface Cancellation {
        boolean isCancelled();
    }

    /** Whether {@code modelId} is the model held right now. */
    boolean isLoaded(@NonNull String modelId);

    /** Loads the graphs, voices and pronunciation data without speaking, so the first sentence starts sooner. */
    @NonNull
    JSONObject warm(@NonNull TaiModelSpec spec) throws JSONException;

    /**
     * Speaks {@code text} with {@code voice} (one of the model's {@link TaiTtsVoices}) at
     * {@code speed} (already clamped) into {@code sink}.
     */
    @NonNull
    JSONObject synthesize(@NonNull TaiModelSpec spec, @NonNull String text, @NonNull String voice, float speed,
                          @NonNull Sink sink, @NonNull Cancellation cancellation) throws JSONException;

    /** Interrupts a graph that is running now, where the interpreter allows it; synthesis then ends with a cancellation. */
    void interrupt();

    /** Releases the model; waits for a sentence in progress. A no-op when nothing is loaded. */
    @Override
    void close();

    /** Why {@code spec} cannot be loaded from what is on the phone, or {@code null}: its file, or one of {@code beside} it, is gone. */
    @Nullable
    static JSONObject checkFiles(@NonNull TaiModelSpec spec, @NonNull String[] beside) throws JSONException {
        if (spec.localPath == null || spec.localPath.trim().isEmpty()) {
            return error(404, "model_file_missing", "Speech model file is missing.");
        }
        File model = new File(spec.localPath);
        if (!model.isFile() || !model.canRead()) {
            return error(404, "model_file_not_readable", "Speech model file is missing or unreadable.");
        }
        List<String> missing = missing(model, beside);
        if (missing.isEmpty()) return null;
        return error(409, "tts_files_missing", "The voice model is incomplete (missing " + String.join(", ", missing)
            + "); download it again in Settings > AI > Add a model.");
    }

    /** The names of {@code beside} that are not next to {@code model}, or empty there. */
    @NonNull
    static List<String> missing(@NonNull File model, @NonNull String[] beside) {
        List<String> missing = new ArrayList<>();
        for (String name : beside) {
            File file = new File(model.getParentFile(), name);
            if (!file.isFile() || !file.canRead() || file.length() == 0L) missing.add(name);
        }
        return missing;
    }

    @NonNull
    static String message(@NonNull Throwable t) {
        return t.getMessage() == null || t.getMessage().trim().isEmpty() ? t.getClass().getSimpleName() : t.getMessage();
    }

    @NonNull
    static JSONObject error(int status, @NonNull String code, @NonNull String message) throws JSONException {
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
}
