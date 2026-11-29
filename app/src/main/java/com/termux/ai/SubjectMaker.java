package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Runs the Layered photo's subject model once over one photo and writes an 8-bit
 * grey mask PNG (white = subject) at the photo's aspect ({@link SubjectMath}). Built like
 * {@link DepthMaker}, whose photo decoder and graph seams it shares: one instance is one run, the
 * graph is opened, run and closed inside {@link #make}, nothing stays resident.
 *
 * <p>It exists to measure whether the model fits a phone, so the {@link Result} carries the
 * measurements even when the run fails or is cancelled: time to load and to infer, the process's
 * resident memory before the load and its high-water mark after, and the lowest free memory the
 * {@link SubjectMemoryGuard} saw. The guard cancels the run when free memory falls under its floor
 * ({@link #CODE_INSUFFICIENT_MEMORY}). A GPU run cannot be stopped part-way by the guard or by a
 * cancel: its checks fall between the stages. When the GPU graph cannot be made the result says
 * so; there is no silent fallback to the CPU.
 */
public final class SubjectMaker {
    public static final String ACCELERATOR_CPU = "cpu";
    public static final String ACCELERATOR_GPU = "gpu";
    /** The GPU with the CPU beside it for the ops the GPU refuses. */
    public static final String ACCELERATOR_AUTO = "auto";
    /** What {@link Result#acceleratorUsed} says for an {@link #ACCELERATOR_AUTO} graph. */
    public static final String USED_GPU_CPU = "gpu+cpu";

    public static final String CODE_OK = DepthMaker.CODE_OK;
    public static final String CODE_CANCELLED = DepthMaker.CODE_CANCELLED;
    public static final String CODE_PHOTO_UNREADABLE = DepthMaker.CODE_PHOTO_UNREADABLE;
    public static final String CODE_MODEL_UNUSABLE = DepthMaker.CODE_MODEL_UNUSABLE;
    public static final String CODE_RUN_FAILED = DepthMaker.CODE_RUN_FAILED;
    public static final String CODE_WRITE_FAILED = DepthMaker.CODE_WRITE_FAILED;
    public static final String CODE_OUT_OF_MEMORY = DepthMaker.CODE_OUT_OF_MEMORY;
    /** The memory guard stopped the run. Same string as {@link TaiDepthRuns#CODE_INSUFFICIENT_MEMORY}. */
    public static final String CODE_INSUFFICIENT_MEMORY = "insufficient_memory";
    /** The GPU graph could not be made; the CPU was not tried. */
    public static final String CODE_GPU_UNAVAILABLE = "gpu_unavailable";

    /** A figure that could not be measured. */
    public static final long UNKNOWN = -1L;

    /** The process's own memory, from {@code /proc/self/status}; negative when unreadable. */
    interface ProcessMemory {
        long rssBytes();

        long peakRssBytes();
    }

    /** How a run ended, with what it cost. Times are milliseconds, sizes bytes, {@link #UNKNOWN} when not measured. */
    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        @NonNull public final String code;
        @NonNull public final String message;
        @NonNull public final String model;
        @NonNull public final String acceleratorRequested;
        /** The accelerator the graph really ran on; empty when no graph was made. */
        @NonNull public final String acceleratorUsed;
        public final long loadMs;
        public final long inferenceMs;
        public final long totalMs;
        public final long rssBeforeBytes;
        public final long hwmAfterBytes;
        public final long lowestAvailableBytes;
        /** True when a file was written: the mask, or the tap encoder's features ({@link SamEmbedding}); false for a timing-only run and for any failure. */
        public final boolean maskWritten;
        /** The soft and hard free-memory floors the run was guarded by; {@link #UNKNOWN} when it never started. */
        public final long floorBytes;
        public final long hardFloorBytes;
        /** What a tap-to-choose tap found besides its file (scores, coverage, the features' figures); null for other runs. */
        @Nullable public final JSONObject detail;

        Result(boolean ok, boolean cancelled, @NonNull String code, @NonNull String message, @NonNull String model,
               @NonNull String acceleratorRequested, @NonNull String acceleratorUsed, long loadMs, long inferenceMs,
               long totalMs, long rssBeforeBytes, long hwmAfterBytes, long lowestAvailableBytes, boolean maskWritten,
               long floorBytes, long hardFloorBytes) {
            this(ok, cancelled, code, message, model, acceleratorRequested, acceleratorUsed, loadMs, inferenceMs, totalMs,
                rssBeforeBytes, hwmAfterBytes, lowestAvailableBytes, maskWritten, floorBytes, hardFloorBytes, null);
        }

        Result(boolean ok, boolean cancelled, @NonNull String code, @NonNull String message, @NonNull String model,
               @NonNull String acceleratorRequested, @NonNull String acceleratorUsed, long loadMs, long inferenceMs,
               long totalMs, long rssBeforeBytes, long hwmAfterBytes, long lowestAvailableBytes, boolean maskWritten,
               long floorBytes, long hardFloorBytes, @Nullable JSONObject detail) {
            this.detail = detail;
            this.maskWritten = maskWritten;
            this.floorBytes = floorBytes;
            this.hardFloorBytes = hardFloorBytes;
            this.ok = ok;
            this.cancelled = cancelled;
            this.code = code;
            this.message = message;
            this.model = model;
            this.acceleratorRequested = acceleratorRequested;
            this.acceleratorUsed = acceleratorUsed;
            this.loadMs = loadMs;
            this.inferenceMs = inferenceMs;
            this.totalMs = totalMs;
            this.rssBeforeBytes = rssBeforeBytes;
            this.hwmAfterBytes = hwmAfterBytes;
            this.lowestAvailableBytes = lowestAvailableBytes;
        }

        /** A result for a run that never started, with no measurements. */
        @NonNull
        static Result refused(@NonNull String code, @NonNull String message, @NonNull String model,
                              @NonNull String acceleratorRequested) {
            return new Result(false, CODE_CANCELLED.equals(code), code, message, model, acceleratorRequested, "",
                UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, false, UNKNOWN, UNKNOWN);
        }

        @NonNull
        public JSONObject toJson() throws JSONException {
            return new JSONObject().put("ok", ok).put("cancelled", cancelled).put("code", code)
                .put("message", message).put("model", model)
                .put("acceleratorRequested", acceleratorRequested).put("acceleratorUsed", acceleratorUsed)
                .put("loadMs", loadMs).put("inferenceMs", inferenceMs).put("totalMs", totalMs)
                .put("rssBeforeBytes", rssBeforeBytes).put("hwmAfterBytes", hwmAfterBytes)
                .put("lowestAvailableBytes", lowestAvailableBytes).put("maskWritten", maskWritten)
                .put("floorBytes", floorBytes).put("hardFloorBytes", hardFloorBytes)
                .putOpt("detail", detail);
        }

        @NonNull
        static Result fromJson(@Nullable JSONObject json, @NonNull String model, @NonNull String requested) {
            if (json == null) {
                return refused(TaiSubjectRuns.CODE_INCOMPLETE, "The subject run ended without a result.", model, requested);
            }
            boolean ok = json.optBoolean("ok", false);
            String code = json.optString("code", ok ? CODE_OK : CODE_RUN_FAILED);
            return new Result(ok, json.optBoolean("cancelled", false) || CODE_CANCELLED.equals(code), code,
                json.optString("message", ""), json.optString("model", model),
                json.optString("acceleratorRequested", requested), json.optString("acceleratorUsed", ""),
                json.optLong("loadMs", UNKNOWN), json.optLong("inferenceMs", UNKNOWN), json.optLong("totalMs", UNKNOWN),
                json.optLong("rssBeforeBytes", UNKNOWN), json.optLong("hwmAfterBytes", UNKNOWN),
                json.optLong("lowestAvailableBytes", UNKNOWN), json.optBoolean("maskWritten", false),
                json.optLong("floorBytes", UNKNOWN), json.optLong("hardFloorBytes", UNKNOWN),
                json.optJSONObject("detail"));
        }

        /** The same result under another code and message (a failure the caller reached after the run). */
        @NonNull
        Result withCode(boolean newOk, boolean newCancelled, @NonNull String newCode, @NonNull String newMessage) {
            return new Result(newOk, newCancelled, newCode, newMessage, model, acceleratorRequested, acceleratorUsed,
                loadMs, inferenceMs, totalMs, rssBeforeBytes, hwmAfterBytes, lowestAvailableBytes, maskWritten,
                floorBytes, hardFloorBytes, detail);
        }
    }

    /** Opens the graph for the accelerator asked for and the model being run. */
    interface Openers {
        @NonNull DepthMaker.GraphOpener forAccelerator(@NonNull String accelerator, @NonNull SubjectModelProfile profile);
    }

    private final Openers openers;
    private final DepthMaker.PhotoDecoder decoder;
    private final ProcessMemory processMemory;
    private final SubjectMemoryGuard.Probe memoryProbe;
    private final long floorBytes;
    private final long hardFloorBytes;
    private final long graceMs;
    private final long pollMs;
    private final SubjectMemoryGuard.Killer killer;
    private volatile boolean cancelRequested;
    @Nullable private volatile DepthMaker.Graph current;

    /**
     * A maker on the real LiteRT graphs, Android's bitmap decoder and the given free-memory probe.
     * {@code killer} ends the process the run is in when the guard's hard stop fires.
     */
    public SubjectMaker(@NonNull SubjectMemoryGuard.Probe memoryProbe, @NonNull SubjectMemoryGuard.Killer killer) {
        this(SubjectGraphs::opener,DepthMaker::decodePhoto, new ProcStatus(), memoryProbe,
            SubjectMemoryGuard.FLOOR_BYTES, SubjectMemoryGuard.HARD_FLOOR_BYTES, SubjectMemoryGuard.GRACE_MS,
            SubjectMemoryGuard.POLL_MS, killer);
    }

    SubjectMaker(@NonNull Openers openers, @NonNull DepthMaker.PhotoDecoder decoder,
                 @NonNull ProcessMemory processMemory, @NonNull SubjectMemoryGuard.Probe memoryProbe,
                 long floorBytes, long pollMs) {
        this(openers, decoder, processMemory, memoryProbe, floorBytes, SubjectMemoryGuard.HARD_FLOOR_BYTES,
            SubjectMemoryGuard.GRACE_MS, pollMs, () -> { });
    }

    SubjectMaker(@NonNull Openers openers, @NonNull DepthMaker.PhotoDecoder decoder,
                 @NonNull ProcessMemory processMemory, @NonNull SubjectMemoryGuard.Probe memoryProbe,
                 long floorBytes, long hardFloorBytes, long graceMs, long pollMs,
                 @NonNull SubjectMemoryGuard.Killer killer) {
        this.openers = openers;
        this.decoder = decoder;
        this.processMemory = processMemory;
        this.memoryProbe = memoryProbe;
        this.floorBytes = floorBytes;
        this.hardFloorBytes = hardFloorBytes;
        this.graceMs = graceMs;
        this.pollMs = pollMs;
        this.killer = killer;
    }

    /** Stops the run at its next check and inside a CPU graph that is running. Safe from any thread. A model
     *  load and a GPU run cannot be stopped this way; the guard's hard stop ends the process for those. */
    public void cancel() {
        cancelRequested = true;
        DepthMaker.Graph graph = current;
        if (graph != null) graph.cancel();
    }

    /**
     * Makes the subject mask of {@code photo} with {@code model} on {@code accelerator} and writes
     * it to {@code out} (through {@code out.tmp}, then a rename). The tap encoder (the SAM
     * encoder, {@link SubjectModelProfile#producesMask} false) writes its features ({@link SamEmbedding}) to
     * {@code out}, or with no {@code out} is only timed. Never throws for a model, photo or memory problem; the result carries
     * the measurements on every path.
     */
    @NonNull
    public Result make(@NonNull String modelId, @NonNull File photo, @NonNull File model, @Nullable File out,
                       @NonNull String accelerator, @NonNull DepthMaker.Progress progress) {
        return make(modelId, photo, model, out, accelerator, SubjectMemoryGuard.NO_FLOOR, progress);
    }

    /**
     * As above, for a measurement run under a lowered floor: {@code floorMb} (negative for none) sets
     * the guard's soft floor, half of it the hard floor, and the system's low-memory flag alone then
     * no longer cancels ({@link SubjectMemoryGuard#floorsFor}). The result says which floors applied.
     */
    @NonNull
    public Result make(@NonNull String modelId, @NonNull File photo, @NonNull File model, @Nullable File out,
                       @NonNull String accelerator, long floorMb, @NonNull DepthMaker.Progress progress) {
        SubjectMemoryGuard.Floors floors = SubjectMemoryGuard.floorsFor(floorMb, floorBytes, hardFloorBytes);
        SubjectModelProfile profile = SubjectModelProfile.forId(modelId);
        if (profile == null) {
            return Result.refused(CODE_MODEL_UNUSABLE, modelId + " is not a subject model.", modelId, accelerator);
        }
        if (profile.producesMask && out == null) {
            return Result.refused(CODE_WRITE_FAILED, "An output path is required.", modelId, accelerator);
        }
        long startNs = System.nanoTime();
        long rssBefore = processMemory.rssBytes();
        File tmp = out == null ? null : new File(out.getPath() + ".tmp");
        DepthMaker.Graph graph = null;
        boolean renamed = false;
        long loadMs = UNKNOWN;
        long inferenceMs = UNKNOWN;
        String used = "";
        String code = CODE_RUN_FAILED;
        String message = "";
        boolean ok = false;
        SubjectMemoryGuard guard = new SubjectMemoryGuard(memoryProbe, floors.softBytes, floors.hardBytes, graceMs,
            pollMs, this::cancel, killer, floors.lowMemoryCancels);
        try {
            guard.start();
            if (cancelRequested) {
                code = CODE_CANCELLED;
                message = "Cancelled.";
            } else {
                progress.onStage(DepthMaker.STAGE_LOADING, 0);
                DepthMaker.Photo decoded = null;
                try {
                    decoded = decoder.decode(photo);
                } catch (IOException e) {
                    code = CODE_PHOTO_UNREADABLE;
                    message = messageOf(e);
                }
                if (decoded != null && !cancelRequested) {
                    long loadStart = System.nanoTime();
                    try {
                        graph = openers.forAccelerator(accelerator, profile).open(model);
                        used = ACCELERATOR_AUTO.equals(accelerator) ? USED_GPU_CPU : accelerator;
                    } catch (IOException | RuntimeException | LinkageError e) {
                        code = ACCELERATOR_GPU.equals(accelerator) ? CODE_GPU_UNAVAILABLE : CODE_MODEL_UNUSABLE;
                        message = messageOf(e);
                    }
                    loadMs = millisSince(loadStart);
                    current = graph;
                    if (graph != null && !cancelRequested) {
                        progress.onStage(DepthMaker.STAGE_RUNNING, 25);
                        int[] in = graph.inputSize();
                        int[] plane = graph.outputPlane();
                        float[] input = SubjectMath.preprocess(decoded.argb, decoded.width, decoded.height, in[0], in[1],
                            profile);
                        float[] raw = null;
                        long inferStart = System.nanoTime();
                        try {
                            raw = graph.run(input);
                        } catch (IOException | RuntimeException e) {
                            code = CODE_RUN_FAILED;
                            message = messageOf(e);
                        }
                        inferenceMs = millisSince(inferStart);
                        if (raw != null && !cancelRequested && !profile.producesMask && out == null) {
                            // Timing only: the outputs were run and discarded, no mask, no file.
                            ok = true;
                            code = CODE_OK;
                            message = "";
                        } else if (raw != null && !cancelRequested && !profile.producesMask && tmp != null) {
                            // The tap-to-choose encoder: its features kept for the taps.
                            progress.onStage(DepthMaker.STAGE_WRITING, 90);
                            current = null;
                            graph.close();
                            graph = null;
                            String written = writeEmbedding(raw, out, tmp);
                            if (written != null) {
                                code = CODE_WRITE_FAILED;
                                message = written;
                            } else if (cancelRequested) {
                                code = CODE_CANCELLED;
                            } else if (!replace(tmp, out)) {
                                code = CODE_WRITE_FAILED;
                                message = "Could not write " + out.getName();
                            } else {
                                renamed = true;
                                ok = true;
                                code = CODE_OK;
                                message = "";
                                progress.onStage(DepthMaker.STAGE_WRITING, 100);
                            }
                        } else if (raw != null && !cancelRequested && out != null && tmp != null) {
                            if (raw.length != plane[0] * plane[1]) {
                                code = CODE_RUN_FAILED;
                                message = "Subject output " + raw.length + " does not match " + plane[0] + "x" + plane[1];
                            } else {
                                progress.onStage(DepthMaker.STAGE_WRITING, 90);
                                byte[] png = SubjectMath.maskPng(SubjectMath.applyOutput(raw, profile.output),plane[1], plane[0], decoded.width, decoded.height);
                                // The graph is done with: close it before the file is written.
                                current = null;
                                graph.close();
                                graph = null;
                                String written = write(png, out, tmp);
                                if (written != null) {
                                    code = CODE_WRITE_FAILED;
                                    message = written;
                                } else if (cancelRequested) {
                                    // Cancelled while writing: a cancelled run leaves no file.
                                    code = CODE_CANCELLED;
                                } else if (!replace(tmp, out)) {
                                    code = CODE_WRITE_FAILED;
                                    message = "Could not write " + out.getName();
                                } else {
                                    renamed = true;
                                    ok = true;
                                    code = CODE_OK;
                                    message = "";
                                    progress.onStage(DepthMaker.STAGE_WRITING, 100);
                                }
                            }
                        }
                    }
                }
            }
        } catch (OutOfMemoryError e) {
            code = CODE_OUT_OF_MEMORY;
            message = "Not enough memory to make the mask.";
        } finally {
            current = null;
            guard.close();
            if (graph != null) graph.close();
            if (!renamed && tmp != null) tmp.delete();
            if (renamed && cancelRequested && out != null) {
                // Cancelled just as it finished.
                out.delete();
                renamed = false;
                ok = false;
                code = CODE_CANCELLED;
            }
        }
        boolean cancelled = cancelRequested;
        if (guard.breached()) {
            // The guard asked for the cancel: say why, whatever stage it landed in.
            ok = false;
            cancelled = false;
            code = CODE_INSUFFICIENT_MEMORY;
            message = "Not enough free memory: the run was stopped to keep the phone responsive.";
        } else if (cancelled && !ok) {
            code = CODE_CANCELLED;
            message = "Cancelled.";
        }
        long hwm = processMemory.peakRssBytes();
        return new Result(ok, cancelled && !ok, code, message, modelId, accelerator, used, loadMs, inferenceMs,
            millisSince(startNs), rssBefore, hwm, guard.lowestAvailableBytes(), ok && renamed,
            floors.softBytes, floors.hardBytes);
    }

    private static long millisSince(long startNs) {
        return (System.nanoTime() - startNs) / 1_000_000L;
    }

    @NonNull
    private static String messageOf(@NonNull Throwable t) {
        String m = t.getMessage();
        return m == null || m.trim().isEmpty() ? t.getClass().getSimpleName() : m;
    }

    /** Writes the PNG to {@code tmp}; the failure's text, or {@code null} when written. */
    @Nullable
    private static String write(@NonNull byte[] png, @NonNull File out, @NonNull File tmp) {
        File dir = out.getAbsoluteFile().getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return "Could not create " + dir;
        try (FileOutputStream stream = new FileOutputStream(tmp)) {
            stream.write(png);
            return null;
        } catch (IOException e) {
            return messageOf(e);
        }
    }

    /** Writes the encoder's joined features to {@code tmp}; the failure's text, or {@code null} when written. */
    @Nullable
    private static String writeEmbedding(@NonNull float[] values, @NonNull File out, @NonNull File tmp) {
        File dir = out.getAbsoluteFile().getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return "Could not create " + dir;
        try {
            SamEmbedding.write(tmp, values);
            return null;
        } catch (IOException e) {
            return messageOf(e);
        }
    }

    private static boolean replace(@NonNull File tmp, @NonNull File out) {
        if (out.exists() && !out.delete()) return false;
        return tmp.renameTo(out);
    }

    // ---- The process's memory ------------------------------------------------------------

    /** Reads {@code VmRSS} and {@code VmHWM} (kB) from {@code /proc/self/status}. */
    static final class ProcStatus implements ProcessMemory {
        @Override
        public long rssBytes() {
            return read("VmRSS");
        }

        @Override
        public long peakRssBytes() {
            return read("VmHWM");
        }

        private static long read(@NonNull String key) {
            try {
                return parseKb(new String(Files.readAllBytes(Paths.get("/proc/self/status")), StandardCharsets.UTF_8), key);
            } catch (IOException | RuntimeException e) {
                return UNKNOWN;
            }
        }
    }

    /** The bytes of {@code key} (a {@code /proc/<pid>/status} line such as {@code VmRSS:  1234 kB}), or {@link #UNKNOWN}. */
    static long parseKb(@Nullable String status, @NonNull String key) {
        if (status == null) return UNKNOWN;
        for (String line : status.split("\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0 || !key.equals(line.substring(0, colon).trim())) continue;
            String digits = line.substring(colon + 1).trim();
            int space = digits.indexOf(' ');
            if (space > 0) digits = digits.substring(0, space);
            try {
                long kb = Long.parseLong(digits);
                return kb < 0L ? UNKNOWN : kb * 1024L;
            } catch (NumberFormatException e) {
                return UNKNOWN;
            }
        }
        return UNKNOWN;
    }
}
