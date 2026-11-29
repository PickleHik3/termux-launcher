package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Tap-to-choose's taps, in the runtime process: the SAM 2.1 Tiny mask decoder on the CPU (a
 * report from the developer warns that one conversion gave wrong half-float GPU results on a
 * Pixel 8a, so the GPU is not used), fed the photo's saved features ({@link SamEmbedding}) and the
 * tap as a prompt ({@link SamMath#sparsePrompt}). The decoder's best mask (by its own score) is
 * written as a 256 x 256 grey PNG over the whole photo.
 *
 * <p>One instance lives for the runtime process. The first tap on a photo loads the decoder and
 * decodes the features straight into the decoder's input buffers; later taps on the same files
 * only write the prompt and run ({@link TapWarmth}). What stays loaded is let go by
 * {@link #release} (the making screen closed), {@link TapWarmth#IDLE_MS} after the last tap, or
 * after a tap that ran short of memory. Held while warm: {@link TapWarmth#heldBytes} (about
 * 17.5 MB) beside the decoder graph itself. Each tap runs under the same memory guard as the
 * subject run.</p>
 *
 * <p>The decoder's signature, read from the file: inputs {@code [1,256,64,64]},
 * {@code [1,2,256]}, {@code [1,64,128,128]}, {@code [1,32,256,256]} (float32), outputs
 * {@code [1,3,256,256]} mask logits and {@code [1,3]} scores. Inputs are matched by shape.</p>
 */
public final class SubjectTapper {
    /** The tap found nothing to choose at that point. */
    public static final String CODE_NOTHING_FOUND = "nothing_found";
    /** The photo's saved features are missing or unreadable. */
    public static final String CODE_NO_FEATURES = "no_features";
    /** The side of the decoder's masks. */
    public static final int MASK_SIDE = 256;
    /** An object smaller than this many of the mask's pixels is taken as nothing found. */
    static final int MIN_OBJECT_PIXELS = 16;

    /** The loaded decoder and features, and the buffers a tap reuses. */
    private static final class Warm {
        final TapWarmth.Key key;
        final Interpreter interpreter;
        final Object[] inputs;
        final ByteBuffer prompt;
        final Map<Integer, Object> outputs;
        final ByteBuffer masks;
        final ByteBuffer scores;
        final float[] logits;
        final float[] scoreValues;
        final float[] constants;
        final JSONObject featureFigures;
        final long readMs;
        long lastUsedMs;

        Warm(TapWarmth.Key key, Interpreter interpreter, Object[] inputs, ByteBuffer prompt,
             Map<Integer, Object> outputs, ByteBuffer masks, ByteBuffer scores, float[] logits, float[] scoreValues,
             float[] constants, JSONObject featureFigures, long readMs) {
            this.key = key;
            this.interpreter = interpreter;
            this.inputs = inputs;
            this.prompt = prompt;
            this.outputs = outputs;
            this.masks = masks;
            this.scores = scores;
            this.logits = logits;
            this.scoreValues = scoreValues;
            this.constants = constants;
            this.featureFigures = featureFigures;
            this.readMs = readMs;
        }
    }

    private final Object lock = new Object();
    @Nullable private Warm warm; // guarded by lock
    @Nullable private ScheduledExecutorService idleTimer; // guarded by lock
    private volatile boolean cancelRequested;
    @Nullable private volatile Interpreter current;

    /** Stops the tap in flight at its next check, and inside a run. Any thread; the decoder stays loaded. */
    public void cancel() {
        cancelRequested = true;
        Interpreter interpreter = current;
        if (interpreter == null) return;
        try {
            interpreter.setCancelled(true);
        } catch (RuntimeException ignored) {
            // Closed under us.
        }
    }

    /** Lets go of the loaded decoder and features (after the tap in flight, if any). Any thread. */
    public void release() {
        synchronized (lock) {
            dropWarm();
        }
    }

    /** True while a decoder and features are loaded. */
    public boolean isWarm() {
        synchronized (lock) {
            return warm != null;
        }
    }

    /**
     * The object at {@code (x, y)} (0..1 across the photo) written to {@code out}.
     *
     * @param decoder   the decoder graph
     * @param constants the decoder's constants file, beside it
     * @param features  the photo's {@link SamEmbedding} file
     */
    @NonNull
    public SubjectMaker.Result tap(@NonNull String modelId, @NonNull File decoder, @NonNull File constants,
                                   @NonNull File features, float x, float y, @NonNull File out,
                                   @NonNull SubjectMemoryGuard.Probe memoryProbe,
                                   @NonNull SubjectMemoryGuard.Killer killer) {
        synchronized (lock) {
            cancelRequested = false;
            SubjectMaker.Result result = tapLocked(modelId, decoder, constants, features, x, y, out, memoryProbe, killer);
            if (warm != null) {
                if (TapWarmth.keepsAfter(result.code)) {
                    warm.lastUsedMs = nowMs();
                    scheduleIdleCheck();
                } else {
                    dropWarm();
                }
            }
            return result;
        }
    }

    @NonNull
    private SubjectMaker.Result tapLocked(@NonNull String modelId, @NonNull File decoder, @NonNull File constants,
                                          @NonNull File features, float x, float y, @NonNull File out,
                                          @NonNull SubjectMemoryGuard.Probe memoryProbe,
                                          @NonNull SubjectMemoryGuard.Killer killer) {
        long startNs = System.nanoTime();
        long rssBefore = new SubjectMaker.ProcStatus().rssBytes();
        Figures figures = new Figures();
        SubjectMemoryGuard guard = new SubjectMemoryGuard(memoryProbe, SubjectMemoryGuard.FLOOR_BYTES,
            SubjectMemoryGuard.HARD_FLOOR_BYTES, SubjectMemoryGuard.GRACE_MS, SubjectMemoryGuard.POLL_MS,
            this::cancel, killer, true);
        String code = SubjectMaker.CODE_RUN_FAILED;
        String message = "";
        boolean ok = false;
        try {
            guard.start();
            TapWarmth.Key key = TapWarmth.Key.of(features, decoder);
            Warm held = warm;
            figures.reused = TapWarmth.reusable(held == null ? null : held.key, key);
            if (!figures.reused) {
                dropWarm();
                Load load = load(key, decoder, constants, features, figures);
                if (load.failure != null) {
                    return finish(load.failure, figures, modelId, startNs, rssBefore, guard);
                }
                warm = load.warm;
                held = load.warm;
            }
            if (held == null) throw new IOException("no decoder");
            figures.readMs = held.readMs;
            if (cancelRequested) {
                return finish(Failure.of(SubjectMaker.CODE_CANCELLED, "Cancelled."), figures, modelId, startNs,
                    rssBefore, guard);
            }
            float[] prompt = SamMath.sparsePrompt(held.constants, x, y);
            held.prompt.clear();
            held.prompt.asFloatBuffer().put(prompt);
            held.prompt.rewind();
            for (Object input : held.inputs) ((ByteBuffer) input).rewind();
            held.masks.clear();
            held.scores.clear();
            current = held.interpreter;
            long inferStart = System.nanoTime();
            held.interpreter.setCancelled(false);
            held.interpreter.runForMultipleInputsOutputs(held.inputs, held.outputs);
            figures.inferenceMs = millisSince(inferStart);
            current = null;
            if (cancelRequested) {
                return finish(Failure.of(SubjectMaker.CODE_CANCELLED, "Cancelled."), figures, modelId, startNs,
                    rssBefore, guard);
            }
            held.scores.rewind();
            held.scores.asFloatBuffer().get(held.scoreValues);
            held.masks.rewind();
            held.masks.asFloatBuffer().get(held.logits);
            int best = SamMath.best(held.scoreValues, held.scoreValues.length);
            byte[] mask = SamMath.mask(held.logits, best, MASK_SIDE);
            figures.scores = held.scoreValues.clone();
            figures.best = best;
            figures.covered = SamMath.covered(mask);
            figures.logitRange(held.logits, best * MASK_SIDE * MASK_SIDE, MASK_SIDE * MASK_SIDE);
            if (figures.covered < MIN_OBJECT_PIXELS) {
                return finish(Failure.of(CODE_NOTHING_FOUND, "Nothing was found at that point."), figures, modelId,
                    startNs, rssBefore, guard);
            }
            File dir = out.getAbsoluteFile().getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not create " + dir);
            try {
                LayeredImages.writeGray(out, mask, MASK_SIDE, MASK_SIDE);
            } catch (IOException e) {
                return finish(Failure.of(SubjectMaker.CODE_WRITE_FAILED, messageOf(e)), figures, modelId, startNs,
                    rssBefore, guard);
            }
            ok = true;
            code = SubjectMaker.CODE_OK;
        } catch (IOException | RuntimeException e) {
            code = cancelRequested ? SubjectMaker.CODE_CANCELLED : SubjectMaker.CODE_RUN_FAILED;
            message = messageOf(e);
        } catch (OutOfMemoryError e) {
            code = SubjectMaker.CODE_OUT_OF_MEMORY;
            message = "Not enough memory for the tap.";
        } finally {
            current = null;
        }
        return finish(ok ? null : Failure.of(code, message), figures, modelId, startNs, rssBefore, guard);
    }

    /** A loaded {@link Warm}, or why it could not be loaded. */
    private static final class Load {
        @Nullable final Warm warm;
        @Nullable final Failure failure;

        Load(@Nullable Warm warm, @Nullable Failure failure) {
            this.warm = warm;
            this.failure = failure;
        }
    }

    @NonNull
    private Load load(@NonNull TapWarmth.Key key, @NonNull File decoder, @NonNull File constantsFile,
                      @NonNull File features, @NonNull Figures figures) throws IOException {
        float[] constants;
        try {
            constants = readFloats(constantsFile, SamMath.PROMPT_CONSTANTS);
        } catch (IOException | RuntimeException e) {
            return new Load(null, Failure.of(SubjectMaker.CODE_MODEL_UNUSABLE, "The decoder's constants: " + messageOf(e)));
        }
        long loadStart = System.nanoTime();
        Interpreter interpreter;
        try {
            interpreter = new Interpreter(decoder, new Interpreter.Options()
                .setNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())))
                .setUseXNNPACK(true).setCancellable(true));
        } catch (RuntimeException | LinkageError e) {
            figures.loadMs = millisSince(loadStart);
            return new Load(null, Failure.of(SubjectMaker.CODE_MODEL_UNUSABLE, messageOf(e)));
        }
        figures.loadMs = millisSince(loadStart);
        boolean kept = false;
        try {
            Object[] inputs = new Object[interpreter.getInputTensorCount()];
            ByteBuffer prompt = null;
            FloatBuffer[] maps = new FloatBuffer[SamEmbedding.SHAPES.length];
            for (int i = 0; i < inputs.length; i++) {
                if (interpreter.getInputTensor(i).dataType() != DataType.FLOAT32) {
                    throw new IOException("decoder input " + i + " is not float32");
                }
                int[] shape = interpreter.getInputTensor(i).shape();
                ByteBuffer buffer = ByteBuffer.allocateDirect(interpreter.getInputTensor(i).numBytes())
                    .order(ByteOrder.nativeOrder());
                if (Arrays.equals(shape, new int[] {1, 2, SamMath.TOKEN})) {
                    prompt = buffer;
                } else {
                    int map = mapIndex(shape);
                    if (map < 0) throw new IOException("decoder input " + Arrays.toString(shape) + " is not known");
                    maps[map] = buffer.asFloatBuffer();
                }
                inputs[i] = buffer;
            }
            if (prompt == null) throw new IOException("decoder takes no prompt");
            for (FloatBuffer map : maps) if (map == null) throw new IOException("decoder misses a feature map");
            ByteBuffer masks = null;
            ByteBuffer scores = null;
            Map<Integer, Object> outputs = new HashMap<>();
            for (int i = 0; i < interpreter.getOutputTensorCount(); i++) {
                int[] shape = interpreter.getOutputTensor(i).shape();
                ByteBuffer buffer = ByteBuffer.allocateDirect(interpreter.getOutputTensor(i).numBytes())
                    .order(ByteOrder.nativeOrder());
                if (shape.length == 4 && shape[2] == MASK_SIDE && shape[3] == MASK_SIDE) masks = buffer;
                else if (shape.length == 2) scores = buffer;
                outputs.put(i, buffer);
            }
            if (masks == null || scores == null) throw new IOException("decoder outputs are not masks and scores");
            long readStart = System.nanoTime();
            try {
                SamEmbedding.readInto(features, maps);
            } catch (IOException e) {
                return new Load(null, Failure.of(CODE_NO_FEATURES, messageOf(e)));
            }
            long readMs = millisSince(readStart);
            JSONObject featureFigures = featureFigures(maps);
            Warm loaded = new Warm(key, interpreter, inputs, prompt, outputs, masks, scores,
                new float[masks.capacity() / 4], new float[scores.capacity() / 4], constants, featureFigures, readMs);
            kept = true;
            return new Load(loaded, null);
        } finally {
            if (!kept) interpreter.close();
        }
    }

    /** Index into {@link SamEmbedding#SHAPES} of {@code shape}, or -1. */
    private static int mapIndex(@NonNull int[] shape) {
        for (int t = 0; t < SamEmbedding.SHAPES.length; t++) {
            if (Arrays.equals(SamEmbedding.SHAPES[t], shape)) return t;
        }
        return -1;
    }

    /** Each feature map's least, greatest and mean absolute value: a photo's features made wrong show here. */
    @NonNull
    private static JSONObject featureFigures(@NonNull FloatBuffer[] maps) {
        JSONObject out = new JSONObject();
        try {
            for (int t = 0; t < maps.length; t++) {
                FloatBuffer map = maps[t];
                float min = Float.POSITIVE_INFINITY;
                float max = Float.NEGATIVE_INFINITY;
                double abs = 0;
                int nonFinite = 0;
                int n = map.capacity();
                for (int i = 0; i < n; i++) {
                    float v = map.get(i);
                    if (!Float.isFinite(v)) {
                        nonFinite++;
                        continue;
                    }
                    if (v < min) min = v;
                    if (v > max) max = v;
                    abs += Math.abs(v);
                }
                int[] s = SamEmbedding.SHAPES[t];
                out.put(s[1] + "x" + s[2] + "x" + s[3], new JSONObject().put("min", (double) min)
                    .put("max", (double) max).put("meanAbs", n == 0 ? 0.0 : abs / n).put("nonFinite", nonFinite));
            }
        } catch (JSONException ignored) {
            // Figures are for reading only.
        }
        return out;
    }

    /** What a tap measured and found, for {@link SubjectMaker.Result#detail}. */
    private static final class Figures {
        boolean reused;
        long loadMs = SubjectMaker.UNKNOWN;
        long readMs = SubjectMaker.UNKNOWN;
        long inferenceMs = SubjectMaker.UNKNOWN;
        @Nullable float[] scores;
        int best = -1;
        int covered = -1;
        float logitMin = Float.NaN;
        float logitMax = Float.NaN;

        void logitRange(@NonNull float[] logits, int from, int count) {
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            for (int i = from; i < from + count; i++) {
                if (logits[i] < min) min = logits[i];
                if (logits[i] > max) max = logits[i];
            }
            logitMin = min;
            logitMax = max;
        }

        @NonNull
        JSONObject toJson(@Nullable JSONObject featureFigures) throws JSONException {
            JSONObject o = new JSONObject().put("warm", reused).put("readMs", readMs)
                .put("heldBytes", TapWarmth.heldBytes()).put("best", best).put("covered", covered)
                .put("coveredPercent", covered < 0 ? -1.0
                    : Math.round(covered * 1000.0 / (MASK_SIDE * MASK_SIDE)) / 10.0);
            if (scores != null) {
                JSONArray s = new JSONArray();
                for (float v : scores) s.put(Math.round(v * 1000.0) / 1000.0);
                o.put("scores", s);
            }
            if (!Float.isNaN(logitMin)) o.put("logitMin", (double) logitMin).put("logitMax", (double) logitMax);
            if (featureFigures != null) o.put("features", featureFigures);
            return o;
        }
    }

    /** A tap's failure code and message. */
    private static final class Failure {
        @NonNull final String code;
        @NonNull final String message;

        private Failure(@NonNull String code, @NonNull String message) {
            this.code = code;
            this.message = message;
        }

        @NonNull
        static Failure of(@NonNull String code, @NonNull String message) {
            return new Failure(code, message);
        }
    }

    @NonNull
    private SubjectMaker.Result finish(@Nullable Failure failure, @NonNull Figures figures, @NonNull String modelId,
                                       long startNs, long rssBefore, @NonNull SubjectMemoryGuard guard) {
        guard.close();
        boolean ok = failure == null;
        String code = ok ? SubjectMaker.CODE_OK : failure.code;
        String message = ok ? "" : failure.message;
        if (guard.breached()) {
            ok = false;
            code = SubjectMaker.CODE_INSUFFICIENT_MEMORY;
            message = "Not enough free memory: the tap was stopped to keep the phone responsive.";
        }
        boolean cancelled = !ok && SubjectMaker.CODE_CANCELLED.equals(code);
        JSONObject detail;
        try {
            Warm held = warm;
            detail = figures.toJson(held == null ? null : held.featureFigures);
        } catch (JSONException e) {
            detail = null;
        }
        long hwm = new SubjectMaker.ProcStatus().peakRssBytes();
        return new SubjectMaker.Result(ok, cancelled, code, message, modelId, SubjectMaker.ACCELERATOR_CPU,
            warm != null ? SubjectMaker.ACCELERATOR_CPU : "",
            figures.loadMs, figures.inferenceMs, millisSince(startNs), rssBefore, hwm, guard.lowestAvailableBytes(),
            ok, SubjectMemoryGuard.FLOOR_BYTES, SubjectMemoryGuard.HARD_FLOOR_BYTES, detail);
    }

    /** Lets go of the warm state. Holds {@link #lock}. */
    private void dropWarm() {
        Warm held = warm;
        warm = null;
        current = null;
        if (held != null) held.interpreter.close();
    }

    /** Checks for idleness once {@link TapWarmth#IDLE_MS} after this tap. Holds {@link #lock}. */
    private void scheduleIdleCheck() {
        if (idleTimer == null) {
            idleTimer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "tap-warmth");
                t.setDaemon(true);
                return t;
            });
        }
        idleTimer.schedule(this::releaseIfIdle, TapWarmth.IDLE_MS + 50L, TimeUnit.MILLISECONDS);
    }

    private void releaseIfIdle() {
        synchronized (lock) {
            if (warm != null && TapWarmth.idle(nowMs(), warm.lastUsedMs)) dropWarm();
        }
    }

    private static long nowMs() {
        return System.nanoTime() / 1_000_000L;
    }

    /** {@code count} little-endian floats from {@code file}, which must hold exactly that many. */
    @NonNull
    static float[] readFloats(@NonNull File file, int count) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());
        if (bytes.length != count * 4) throw new IOException(file.getName() + " is " + bytes.length + " bytes");
        float[] out = new float[count];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out);
        return out;
    }

    private static long millisSince(long startNs) {
        return (System.nanoTime() - startNs) / 1_000_000L;
    }

    @NonNull
    private static String messageOf(@NonNull Throwable t) {
        String m = t.getMessage();
        return m == null || m.trim().isEmpty() ? t.getClass().getSimpleName() : m;
    }
}
