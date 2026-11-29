package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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

/**
 * One tap of tap-to-choose, in the runtime process: the SAM 2.1 Tiny mask decoder on the CPU (a
 * report from the developer warns that one conversion gave wrong half-float GPU results on a
 * Pixel 8a, so the GPU is not used), fed the photo's saved features ({@link SamEmbedding}) and the
 * tap as a prompt ({@link SamMath#sparsePrompt}). The decoder's best mask (by its own score) is
 * written as a 256 x 256 grey PNG over the whole photo. One instance is one tap; the graph, the
 * features and the buffers are released when {@link #tap} returns. Under the same memory guard as
 * the subject run.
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

    private final SubjectMemoryGuard.Probe memoryProbe;
    private final SubjectMemoryGuard.Killer killer;
    private volatile boolean cancelRequested;
    @Nullable private volatile Interpreter current;

    public SubjectTapper(@NonNull SubjectMemoryGuard.Probe memoryProbe, @NonNull SubjectMemoryGuard.Killer killer) {
        this.memoryProbe = memoryProbe;
        this.killer = killer;
    }

    /** Stops the tap at its next check, and inside a run. Any thread. */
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

    /**
     * The object at {@code (x, y)} (0..1 across the photo) written to {@code out}.
     *
     * @param decoder   the decoder graph
     * @param constants the decoder's constants file, beside it
     * @param features  the photo's {@link SamEmbedding} file
     */
    @NonNull
    public SubjectMaker.Result tap(@NonNull String modelId, @NonNull File decoder, @NonNull File constants,
                                   @NonNull File features, float x, float y, @NonNull File out) {
        long startNs = System.nanoTime();
        long loadMs = SubjectMaker.UNKNOWN;
        long inferenceMs = SubjectMaker.UNKNOWN;
        String code = SubjectMaker.CODE_RUN_FAILED;
        String message = "";
        boolean ok = false;
        String used = "";
        SubjectMemoryGuard guard = new SubjectMemoryGuard(memoryProbe, SubjectMemoryGuard.FLOOR_BYTES,
            SubjectMemoryGuard.HARD_FLOOR_BYTES, SubjectMemoryGuard.GRACE_MS, SubjectMemoryGuard.POLL_MS,
            this::cancel, killer, true);
        Interpreter interpreter = null;
        try {
            guard.start();
            float[] prompt;
            float[][] maps;
            try {
                prompt = SamMath.sparsePrompt(readFloats(constants, SamMath.PROMPT_CONSTANTS), x, y);
            } catch (IOException | RuntimeException e) {
                return finish(false, SubjectMaker.CODE_MODEL_UNUSABLE, "The decoder's constants: " + messageOf(e),
                    modelId, used, loadMs, inferenceMs, startNs, guard);
            }
            try {
                maps = SamEmbedding.read(features);
            } catch (IOException e) {
                return finish(false, CODE_NO_FEATURES, messageOf(e), modelId, used, loadMs, inferenceMs, startNs, guard);
            }
            if (cancelRequested) {
                return finish(false, SubjectMaker.CODE_CANCELLED, "Cancelled.", modelId, used, loadMs, inferenceMs,
                    startNs, guard);
            }
            long loadStart = System.nanoTime();
            try {
                interpreter = new Interpreter(decoder, new Interpreter.Options()
                    .setNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())))
                    .setUseXNNPACK(true).setCancellable(true));
                used = SubjectMaker.ACCELERATOR_CPU;
            } catch (RuntimeException | LinkageError e) {
                return finish(false, SubjectMaker.CODE_MODEL_UNUSABLE, messageOf(e), modelId, used,
                    millisSince(loadStart), inferenceMs, startNs, guard);
            }
            loadMs = millisSince(loadStart);
            current = interpreter;
            Object[] inputs = new Object[interpreter.getInputTensorCount()];
            for (int i = 0; i < inputs.length; i++) {
                if (interpreter.getInputTensor(i).dataType() != DataType.FLOAT32) {
                    throw new IOException("decoder input " + i + " is not float32");
                }
                int[] shape = interpreter.getInputTensor(i).shape();
                float[] values = Arrays.equals(shape, new int[] {1, 2, SamMath.TOKEN}) ? prompt : mapOf(maps, shape);
                if (values == null) throw new IOException("decoder input " + Arrays.toString(shape) + " is not known");
                inputs[i] = direct(values);
            }
            int masksAt = -1;
            int scoresAt = -1;
            Map<Integer, Object> outputs = new HashMap<>();
            for (int i = 0; i < interpreter.getOutputTensorCount(); i++) {
                int[] shape = interpreter.getOutputTensor(i).shape();
                if (shape.length == 4 && shape[2] == MASK_SIDE && shape[3] == MASK_SIDE) masksAt = i;
                else if (shape.length == 2) scoresAt = i;
                outputs.put(i, ByteBuffer.allocateDirect(interpreter.getOutputTensor(i).numBytes())
                    .order(ByteOrder.nativeOrder()));
            }
            if (masksAt < 0 || scoresAt < 0) throw new IOException("decoder outputs are not masks and scores");
            long inferStart = System.nanoTime();
            interpreter.setCancelled(false);
            interpreter.runForMultipleInputsOutputs(inputs, outputs);
            inferenceMs = millisSince(inferStart);
            if (cancelRequested) {
                return finish(false, SubjectMaker.CODE_CANCELLED, "Cancelled.", modelId, used, loadMs, inferenceMs,
                    startNs, guard);
            }
            float[] scores = floats((ByteBuffer) outputs.get(scoresAt));
            float[] logits = floats((ByteBuffer) outputs.get(masksAt));
            current = null;
            interpreter.close();
            interpreter = null;
            byte[] mask = SamMath.mask(logits, SamMath.best(scores, scores.length), MASK_SIDE);
            if (SamMath.covered(mask) < MIN_OBJECT_PIXELS) {
                return finish(false, CODE_NOTHING_FOUND, "Nothing was found at that point.", modelId, used, loadMs,
                    inferenceMs, startNs, guard);
            }
            File dir = out.getAbsoluteFile().getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not create " + dir);
            try {
                LayeredImages.writeGray(out, mask, MASK_SIDE, MASK_SIDE);
            } catch (IOException e) {
                return finish(false, SubjectMaker.CODE_WRITE_FAILED, messageOf(e), modelId, used, loadMs, inferenceMs,
                    startNs, guard);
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
            if (interpreter != null) interpreter.close();
        }
        return finish(ok, code, message, modelId, used, loadMs, inferenceMs, startNs, guard);
    }

    @NonNull
    private SubjectMaker.Result finish(boolean ok, @NonNull String code, @NonNull String message, @NonNull String modelId,
                                       @NonNull String used, long loadMs, long inferenceMs, long startNs,
                                       @NonNull SubjectMemoryGuard guard) {
        guard.close();
        if (guard.breached()) {
            ok = false;
            code = SubjectMaker.CODE_INSUFFICIENT_MEMORY;
            message = "Not enough free memory: the tap was stopped to keep the phone responsive.";
        }
        boolean cancelled = !ok && SubjectMaker.CODE_CANCELLED.equals(code);
        return new SubjectMaker.Result(ok, cancelled, code, message, modelId, SubjectMaker.ACCELERATOR_CPU, used,
            loadMs, inferenceMs, millisSince(startNs), SubjectMaker.UNKNOWN, SubjectMaker.UNKNOWN,
            guard.lowestAvailableBytes(), ok, SubjectMemoryGuard.FLOOR_BYTES, SubjectMemoryGuard.HARD_FLOOR_BYTES);
    }

    /** The feature map of {@code maps} whose element count and shape fit {@code shape}, or null. */
    @Nullable
    private static float[] mapOf(@NonNull float[][] maps, @NonNull int[] shape) {
        for (int t = 0; t < SamEmbedding.SHAPES.length && t < maps.length; t++) {
            if (Arrays.equals(SamEmbedding.SHAPES[t], shape)) return maps[t];
        }
        return null;
    }

    @NonNull
    private static ByteBuffer direct(@NonNull float[] values) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(values.length * 4).order(ByteOrder.nativeOrder());
        buffer.asFloatBuffer().put(values);
        buffer.rewind();
        return buffer;
    }

    @NonNull
    private static float[] floats(@NonNull ByteBuffer buffer) {
        buffer.rewind();
        FloatBuffer view = buffer.asFloatBuffer();
        float[] out = new float[view.remaining()];
        view.get(out);
        return out;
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
