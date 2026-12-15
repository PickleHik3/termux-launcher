package com.termux.ai;

import android.app.ActivityManager;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.ai.TaiManager.OpenAiStreamSink;
import java.io.File;
import java.io.IOException;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The Layered photo's subject mask as the rest of the app asks for it: make one from a photo,
 * cancel it. The run is {@link SubjectMaker} in the runtime process
 * ({@link MultiBackendTaiRuntime#makeSubject}); this class is the request, the busy checks in front
 * of it and the stream of stage events back, shaped like {@link TaiDepthRuns}. There is no load
 * budget here: the file-size estimate the depth gate uses is far too low for this graph, so the run
 * carries a {@link SubjectMemoryGuard} instead. Nothing from a run stays resident.
 */
public final class TaiSubjectRuns {
    public static final String CODE_MODEL_MISSING = "subject_model_missing";
    public static final String CODE_RUNTIME_BUSY = TaiDepthRuns.CODE_RUNTIME_BUSY;
    public static final String CODE_RUNTIME_UNAVAILABLE = TaiDepthRuns.CODE_RUNTIME_UNAVAILABLE;
    public static final String CODE_BAD_REQUEST = TaiDepthRuns.CODE_BAD_REQUEST;
    public static final String CODE_INCOMPLETE = "subject_stream_incomplete";

    private final TaiManager manager;

    TaiSubjectRuns(@NonNull TaiManager manager) {
        this.manager = manager;
    }

    /** The installed subject model {@code modelId} when its file is readable, else {@code null}. */
    @Nullable
    TaiModelSpec resolveSubjectModel(@Nullable JSONObject request, @Nullable String modelId) {
        if (modelId == null || !TaiSubjectModels.isSubjectModel(modelId)) return null;
        TaiModelSpec spec = request == null ? manager.resolveModel(modelId) : manager.resolveModel(request, modelId);
        if (spec == null || !(spec.capabilities.contains(TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION)
            || spec.capabilities.contains(TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION))) {
            return null;
        }
        if (spec.localPath == null || spec.localPath.trim().isEmpty()) return null;
        File file = new File(spec.localPath);
        return file.isFile() && file.canRead() ? spec : null;
    }

    /**
     * Makes the subject mask of {@code photoPath} at {@code outPath} with the installed model
     * {@code modelId} on {@code accelerator} ({@code cpu} or {@code gpu}), reporting each stage.
     * Blocking: call off the main thread. Never throws; a refusal comes back as a failed result.
     */
    @NonNull
    public SubjectMaker.Result make(@Nullable String photoPath, @Nullable String outPath, @Nullable String modelId,
                                    @Nullable String accelerator, @Nullable TaiDepthRuns.StageSink stages) {
        return make(photoPath, outPath, modelId, accelerator, SubjectMemoryGuard.NO_FLOOR, stages);
    }

    /** As above under a lowered memory floor in MB ({@code floorMb} negative for none; see {@link SubjectMemoryGuard#floorsFor}). */
    @NonNull
    public SubjectMaker.Result make(@Nullable String photoPath, @Nullable String outPath, @Nullable String modelId,
                                    @Nullable String accelerator, long floorMb, @Nullable TaiDepthRuns.StageSink stages) {
        String id = modelId == null ? "" : modelId.trim();
        String requested = TaiSubjectModels.accelerator(accelerator);
        String shown = requested == null ? String.valueOf(accelerator) : requested;
        boolean needsOut = TaiSubjectModels.writesMask(id);
        if (requested == null || photoPath == null || photoPath.trim().isEmpty()
            || (needsOut && (outPath == null || outPath.trim().isEmpty()))) {
            return SubjectMaker.Result.refused(CODE_BAD_REQUEST,
                "A photo, an output path (not needed for the SAM encoder) and an accelerator of cpu, gpu or auto are required.",
                id, shown);
        }
        try {
            TaiModelSpec spec = resolveSubjectModel(null, id);
            if (spec == null) {
                return SubjectMaker.Result.refused(CODE_MODEL_MISSING, "The subject model is not installed.", id, requested);
            }
            JSONObject body = new JSONObject();
            body.put("photoPath", photoPath);
            body.put("outPath", outPath == null ? "" : outPath);
            body.put("model", spec.id);
            body.put("accelerator", requested);
            if (floorMb >= 0L) body.put("floorMb", floorMb);
            body.put(TaiManager.INTERNAL_MODEL_SPEC, spec.toJson());
            StreamCollector sink = new StreamCollector(stages);
            if (!manager.shouldDelegateRuntime()) {
                makeToEvents(body.toString(), sink);
            } else {
                if (manager.runtimeClient == null) {
                    return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE,
                        "The on-device runtime is unavailable.", spec.id, requested);
                }
                try {
                    manager.runtimeClient.stream(TaiRuntimeIpc.OP_SUBJECT_MAKE, body.toString(), sink);
                } catch (IOException | RuntimeException e) {
                    // The caller's side broke mid-run: have the runtime stop rather than finish for nobody.
                    cancelQuietly();
                    throw e;
                }
            }
            return resultAfterStream(sink.result, sink.runtimeDied, spec.id, requested);
        } catch (JSONException | IOException | RuntimeException e) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE,
                e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), id, requested);
        }
    }

    /** The installed tap-to-choose decoder when it and its constants file are readable, else {@code null}. */
    @Nullable
    TaiModelSpec resolveTapDecoder(@Nullable JSONObject request) {
        String id = TaiModelCatalog.SAM2_TINY_DECODER_ID;
        TaiModelSpec spec = request == null ? manager.resolveModel(id) : manager.resolveModel(request, id);
        if (spec == null || spec.localPath == null || spec.localPath.trim().isEmpty()) return null;
        File file = new File(spec.localPath);
        File constants = new File(file.getParentFile(), TaiModelCatalog.SAM2_TINY_DECODER_PROMPT_FILE);
        return file.isFile() && file.canRead() && constants.isFile() && constants.canRead() ? spec : null;
    }

    /**
     * One tap of tap-to-choose: the object at {@code (x, y)} (0..1 across the photo) of the photo
     * whose saved features are {@code featuresPath}, written as a grey PNG at {@code outPath}. The
     * decoder runs in the runtime process on the CPU ({@link SubjectTapper}). Blocking: call off
     * the main thread. Never throws; a refusal comes back as a failed result.
     */
    @NonNull
    public SubjectMaker.Result tap(@NonNull String featuresPath, float x, float y, @NonNull String outPath) {
        String id = TaiModelCatalog.SAM2_TINY_DECODER_ID;
        String cpu = SubjectMaker.ACCELERATOR_CPU;
        try {
            TaiModelSpec spec = resolveTapDecoder(null);
            if (spec == null) return SubjectMaker.Result.refused(CODE_MODEL_MISSING, "The tap model is not installed.", id, cpu);
            JSONObject body = new JSONObject();
            body.put("featuresPath", featuresPath);
            body.put("outPath", outPath);
            body.put("x", (double) x);
            body.put("y", (double) y);
            body.put(TaiManager.INTERNAL_MODEL_SPEC, spec.toJson());
            StreamCollector sink = new StreamCollector(null);
            if (!manager.shouldDelegateRuntime()) {
                tapToEvents(body.toString(), sink);
            } else {
                if (manager.runtimeClient == null) {
                    return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE, "The on-device runtime is unavailable.",
                        spec.id, cpu);
                }
                try {
                    manager.runtimeClient.stream(TaiRuntimeIpc.OP_SUBJECT_TAP, body.toString(), sink);
                } catch (IOException | RuntimeException e) {
                    cancelQuietly();
                    throw e;
                }
            }
            return resultAfterStream(sink.result, sink.runtimeDied, spec.id, cpu);
        } catch (JSONException | IOException | RuntimeException e) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE,
                e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), id, cpu);
        }
    }

    /** The runtime-process half of {@link #tap}: the busy checks, the tap, then {@code {result}}. */
    void tapToEvents(@NonNull String body, @NonNull OpenAiStreamSink sink) throws JSONException, IOException {
        SubjectMaker.Result result = runTap(manager.parseBody(body));
        sink.onEvent(new JSONObject().put("result", result.toJson()));
        sink.onDone();
    }

    @NonNull
    private SubjectMaker.Result runTap(@NonNull JSONObject request) {
        String id = TaiModelCatalog.SAM2_TINY_DECODER_ID;
        String cpu = SubjectMaker.ACCELERATOR_CPU;
        String featuresPath = request.optString("featuresPath", "").trim();
        String outPath = request.optString("outPath", "").trim();
        double x = request.optDouble("x", Double.NaN);
        double y = request.optDouble("y", Double.NaN);
        if (featuresPath.isEmpty() || outPath.isEmpty() || Double.isNaN(x) || Double.isNaN(y)) {
            return SubjectMaker.Result.refused(CODE_BAD_REQUEST, "Features, an output path and a point are required.",
                id, cpu);
        }
        TaiModelSpec spec = resolveTapDecoder(request);
        if (spec == null) return SubjectMaker.Result.refused(CODE_MODEL_MISSING, "The tap model is not installed.", id, cpu);
        MultiBackendTaiRuntime router = manager.speech().ttsRouter();
        if (router == null) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE, "Taps need the multi-backend runtime.", id, cpu);
        }
        if (router.isSubjectActive() || router.isDepthActive()) {
            return SubjectMaker.Result.refused(MultiBackendTaiRuntime.CODE_DEPTH_BUSY,
                "A depth image or subject mask is already being made.", id, cpu);
        }
        if (TaiDepthRuns.busyReason(router.residency().snapshot(), router.isImageActive()) != null) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_BUSY, "A model is busy answering.", id, cpu);
        }
        File decoder = new File(spec.localPath);
        return router.tapSubject(spec, decoder,
            new File(decoder.getParentFile(), TaiModelCatalog.SAM2_TINY_DECODER_PROMPT_FILE), new File(featuresPath),
            (float) x, (float) y, new File(outPath), new SystemMemoryProbe(manager.appContext), runtimeKiller());
    }

    /** The code of the client's error event when the runtime process died under a request. */
    static final String RUNTIME_DIED_CODE = "tai_runtime_crashed";

    /**
     * Collects a run's stream: stage events to {@code stages}, the result object, and whether the
     * runtime process died under the request (the client then sends one {@code error} event with
     * code {@link #RUNTIME_DIED_CODE} and no result).
     */
    static final class StreamCollector implements OpenAiStreamSink {
        @Nullable private final TaiDepthRuns.StageSink stages;
        @Nullable JSONObject result;
        boolean runtimeDied;

        StreamCollector(@Nullable TaiDepthRuns.StageSink stages) {
            this.stages = stages;
        }

        @Override
        public void onEvent(@NonNull JSONObject event) {
            if (event.has("stage")) {
                if (stages != null) stages.onStage(event.optString("stage", ""), event.optInt("percent", 0));
            } else if (event.has("result")) {
                result = event.optJSONObject("result");
            } else if (event.has("error")) {
                JSONObject error = event.optJSONObject("error");
                if (error != null && RUNTIME_DIED_CODE.equals(error.optString("code", ""))) runtimeDied = true;
            }
        }

        @Override
        public void onDone() {
        }
    }

    /**
     * The result of a finished stream. The runtime process dying with no result means the memory
     * guard ended it (or Android did, for the same reason): memory, never a transport error. The
     * figures only the runtime knew stay unknown.
     */
    @NonNull
    static SubjectMaker.Result resultAfterStream(@Nullable JSONObject result, boolean runtimeDied,
                                                 @NonNull String model, @NonNull String requested) {
        if (result == null && runtimeDied) {
            return SubjectMaker.Result.refused(SubjectMaker.CODE_INSUFFICIENT_MEMORY,
                "The phone ran low on memory, so the AI runtime was stopped. Close other apps and try again.",
                model, requested);
        }
        return SubjectMaker.Result.fromJson(result, model, requested);
    }

    private void cancelQuietly() {
        try {
            cancel();
        } catch (JSONException | RuntimeException ignored) {
        }
    }

    /** Stops the run in flight; answers {@code {ok, cancelled}}. Call off the main thread. */
    @NonNull
    public JSONObject cancel() throws JSONException {
        if (manager.shouldDelegateRuntime()) {
            return manager.runtimeRequest(TaiRuntimeIpc.OP_SUBJECT_CANCEL, "{}", TaiManager.RUNTIME_STATUS_TIMEOUT_MS);
        }
        MultiBackendTaiRuntime router = manager.speech().ttsRouter();
        boolean cancelled = router != null && router.cancelSubject();
        return new JSONObject().put("ok", true).put("cancelled", cancelled);
    }

    /**
     * Lets go of the tap decoder and the photo's features kept warm between taps (the making screen
     * closed); answers {@code {ok, released}}. Call off the main thread.
     */
    @NonNull
    public JSONObject endTaps() throws JSONException {
        if (manager.shouldDelegateRuntime()) {
            return manager.runtimeRequest(TaiRuntimeIpc.OP_SUBJECT_TAP_END, "{}", TaiManager.RUNTIME_STATUS_TIMEOUT_MS);
        }
        MultiBackendTaiRuntime router = manager.speech().ttsRouter();
        boolean released = router != null && router.endTaps();
        return new JSONObject().put("ok", true).put("released", released);
    }

    /** The runtime-process half of {@link #make}: the busy checks, the run, a {@code {stage, percent}} event per step, then {@code {result}}. */
    void makeToEvents(@NonNull String body, @NonNull OpenAiStreamSink sink) throws JSONException, IOException {
        SubjectMaker.Result result = run(manager.parseBody(body), sink);
        sink.onEvent(new JSONObject().put("result", result.toJson()));
        sink.onDone();
    }

    @NonNull
    private SubjectMaker.Result run(@NonNull JSONObject request, @NonNull OpenAiStreamSink sink) throws JSONException {
        String photoPath = request.optString("photoPath", "").trim();
        String outPath = request.optString("outPath", "").trim();
        String modelId = request.optString("model", "").trim();
        String accelerator = TaiSubjectModels.accelerator(request.optString("accelerator", ""));
        if (photoPath.isEmpty() || (outPath.isEmpty() && TaiSubjectModels.writesMask(modelId)) || accelerator == null) {
            return SubjectMaker.Result.refused(CODE_BAD_REQUEST,
                "A photo, an output path (not needed for the SAM encoder) and an accelerator of cpu, gpu or auto are required.",
                modelId, request.optString("accelerator", ""));
        }
        TaiModelSpec spec = resolveSubjectModel(request, modelId);
        if (spec == null) {
            return SubjectMaker.Result.refused(CODE_MODEL_MISSING, "The subject model is not installed.", modelId, accelerator);
        }
        MultiBackendTaiRuntime router = manager.speech().ttsRouter();
        if (router == null) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_UNAVAILABLE, "Subject needs the multi-backend runtime.",
                spec.id, accelerator);
        }
        if (router.isSubjectActive() || router.isDepthActive()) {
            return SubjectMaker.Result.refused(MultiBackendTaiRuntime.CODE_DEPTH_BUSY,
                "A depth image or subject mask is already being made.", spec.id, accelerator);
        }
        if (TaiDepthRuns.busyReason(router.residency().snapshot(), router.isImageActive()) != null) {
            return SubjectMaker.Result.refused(CODE_RUNTIME_BUSY, "A model is busy answering.", spec.id, accelerator);
        }
        final IOException[] failure = new IOException[1];
        long floorMb = request.has("floorMb") ? request.optLong("floorMb", SubjectMemoryGuard.NO_FLOOR) : SubjectMemoryGuard.NO_FLOOR;
        SubjectMaker.Result result = router.makeSubject(spec, new File(photoPath), new File(spec.localPath),
            outPath.isEmpty() ? null : new File(outPath), accelerator, floorMb,
            new SystemMemoryProbe(manager.appContext), runtimeKiller(), (stage, percent) -> {
                if (failure[0] != null) return;
                try {
                    sink.onEvent(new JSONObject().put("stage", stage).put("percent", percent));
                } catch (IOException | JSONException e) {
                    // The client went away: stop rather than finish for nobody.
                    failure[0] = e instanceof IOException ? (IOException) e : new IOException(e.getMessage());
                    router.cancelSubject();
                }
            });
        if (SubjectMaker.CODE_INSUFFICIENT_MEMORY.equals(result.code)) {
            TaiEventLog.log(manager.appContext, TaiEventLog.OOM_GUARD, spec.id, null, accelerator, 0, 0L, 0L,
                "subject guard stopped the run");
        }
        return result;
    }

    /** The guard's hard stop: ends this process only when it is the {@code :tai_runtime} process. */
    @NonNull
    private SubjectMemoryGuard.Killer runtimeKiller() {
        return SubjectMemoryGuard.killerFor(manager.isRuntimeProcess(), () -> {
            android.util.Log.w("TaiSubject", "Memory guard: ending the AI runtime process");
            TaiEventLog.logNow(manager.appContext, TaiEventLog.OOM_GUARD, null, null, null, 0, 0L, 0L,
                "subject guard ended the AI runtime process");
            android.os.Process.killProcess(android.os.Process.myPid());
        });
    }

    /** The phone's free memory as {@link TaiMemInfo} reads it, and the system's low-memory flag. */
    static final class SystemMemoryProbe implements SubjectMemoryGuard.Probe {
        private final ActivityManager activityManager;
        private final ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();

        SystemMemoryProbe(@NonNull Context context) {
            this.activityManager = context.getSystemService(ActivityManager.class);
        }

        @Override
        public long availableBytes() {
            long avail = TaiMemInfo.read(activityManager).availBytes;
            return avail > 0L ? avail : SubjectMaker.UNKNOWN;
        }

        @Override
        public boolean lowMemory() {
            if (activityManager == null) return false;
            activityManager.getMemoryInfo(info);
            return info.lowMemory;
        }
    }
}
