package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Routes the one loaded assistant between the LiteRT-LM and MNN backends and serves embeddings,
 * speech-to-text and speech output from their own runtimes.
 *
 * <p>Locking. {@link #loadLock} serializes what changes the loaded model — load, keep-warm and unload,
 * including the backend switch — and is the only router lock held across native initialization or
 * close. Which backend is active is a volatile pointer, so {@link #getState()}, {@link #isModelLoaded},
 * {@link #cancel()} and the generation entry points take no router lock at all: a status poll or a
 * cancel that arrives mid-load reaches the backend's own short monitor instead of queuing behind the
 * load. Each backend keeps its monitor off its native load and generation paths, and each embedding
 * runtime — the STT runtime too — serializes its work and close on its own monitor, so nothing
 * here is held for the duration of native work.
 *
 * <p>Residency. The router owns the one {@link TaiResidency} table and hands it to every runtime
 * (chat, embedding, speech-to-text, speech output), which register and deregister at their own
 * load and close points — the backends close engines on idle timers and after cancelled
 * generations without passing through here, so the router itself never writes the table.
 * {@link #residency()} is read without any lock.
 */
public class MultiBackendTaiRuntime implements TaiRuntime {
    private final TaiRuntime liteRt;
    private final TaiRuntime mnn;
    private final LiteRtEmbeddingRuntime embeddings;
    /** EmbeddingGemma 2 {@code .litertlm} files through LiteRT-LM's EmbeddingEngine; see {@link #liteRtEmbedderFor}. */
    private final LiteRtLmEmbeddingRuntime litertLmEmbeddings;
    private final MnnEmbeddingRuntime mnnEmbeddings;
    /** The speech engines, one per model family; at most one holds a graph at a time, see {@link #sttFor}. */
    private final WhisperSttRuntime whisperStt;
    private final ParakeetSttRuntime parakeetStt;
    private final TinyAsrSttRuntime tinyAsrStt;
    private final ParakeetReduxSttRuntime parakeetReduxStt;
    /** Speech output, one engine per model family; one at a time holds a model, see {@link #ttsFor}. */
    private final KittenTtsRuntime kittenTts;
    private final PhononTtsRuntime phononTts;
    /** Text-to-image; serialises its own generation and close, and never takes the router lock. */
    private final MnnDiffusionRuntime image;
    private final TaiResidency residency;
    /** Held across load, keep-warm and unload; never by a read, a cancel or a generation. */
    private final Object loadLock = new Object();
    /** The backend that owns the loaded model. Written under {@link #loadLock}, read without it. */
    private volatile TaiRuntime activeAssistant;
    /** The one router the runtime process runs; see {@link #processInstance()}. */
    @Nullable private static volatile MultiBackendTaiRuntime processInstance;

    public MultiBackendTaiRuntime(@NonNull Context context) {
        this(context, new TaiResidency());
        processInstance = this;
        // The launcher's process reads when a model was resident, to tell a kill the model caused.
        final Context app = context.getApplicationContext();
        residency().watchModels(resident -> TaiResidentLog.record(app, resident, System.currentTimeMillis()));
    }

    /**
     * The router {@link TaiManager} built for this process, for the service's memory watch, which
     * evicts through {@link #evict} and reads {@link #residency()} but reaches the runtime only
     * through the manager's request API otherwise. {@code null} until the manager has built it,
     * and always in a process that is not {@code :tai_runtime}; the test-seam constructor never
     * sets it.
     */
    @Nullable
    static MultiBackendTaiRuntime processInstance() {
        return processInstance;
    }

    private MultiBackendTaiRuntime(@NonNull Context context, @NonNull TaiResidency residency) {
        this(new LiteRtTaiRuntime(context, residency), new MnnTaiRuntime(context, residency), residency, context);
    }

    /** Test seam: the backends stand in for the native runtimes; embedding loads are not metered. */
    MultiBackendTaiRuntime(@NonNull TaiRuntime liteRt, @NonNull TaiRuntime mnn) {
        this(liteRt, mnn, new TaiResidency(), null);
    }

    private MultiBackendTaiRuntime(@NonNull TaiRuntime liteRt, @NonNull TaiRuntime mnn, @NonNull TaiResidency residency,
                                   @Nullable Context context) {
        this.liteRt = liteRt;
        this.mnn = mnn;
        this.residency = residency;
        embeddings = new LiteRtEmbeddingRuntime(residency, context);
        litertLmEmbeddings = new LiteRtLmEmbeddingRuntime(residency, context);
        mnnEmbeddings = new MnnEmbeddingRuntime(residency, context);
        whisperStt = new WhisperSttRuntime(residency, context);
        parakeetStt = new ParakeetSttRuntime(residency, context);
        tinyAsrStt = new TinyAsrSttRuntime(residency, context);
        parakeetReduxStt = new ParakeetReduxSttRuntime(residency, context);
        kittenTts = new KittenTtsRuntime(residency, context);
        phononTts = new PhononTtsRuntime(residency, context);
        image = new MnnDiffusionRuntime(residency, context);
        activeAssistant = liteRt;
    }

    /** Every resident model in this process. Lock-free; see {@link TaiResidency}. */
    @NonNull
    public TaiResidency residency() {
        return residency;
    }

    @NonNull @Override public TaiRuntimeState getState() {
        return activeAssistant.getState();
    }

    @Override public boolean isModelLoaded(@NonNull String modelId) {
        return runtimeForId(modelId).isModelLoaded(modelId);
    }

    @NonNull @Override public JSONObject load(@NonNull TaiModelSpec model, @NonNull TaiRuntimeOptions options) throws JSONException {
        synchronized (loadLock) {
            TaiRuntime target = runtimeForModel(model);
            JSONObject conflict = activateLocked(target);
            if (conflict != null) return conflict;
            return target.load(model, options);
        }
    }

    @NonNull @Override public JSONObject unload() throws JSONException {
        // A load in progress holds loadLock. Asking the loading backend to cancel first lets LiteRT
        // discard its engine as soon as native initialization returns, instead of finishing a load
        // that this unload would throw away a moment later.
        TaiRuntime loading = activeAssistant;
        if ("loading".equals(loading.getState().state)) loading.cancel();
        synchronized (loadLock) {
            JSONObject result = activeAssistant.unload();
            embeddings.close();
            litertLmEmbeddings.close();
            mnnEmbeddings.close();
            closeStt();
            interruptSpeech();
            kittenTts.close();
            phononTts.close();
            // A generation in flight is not interrupted by an unload (the engine cannot be stopped
            // mid-run); a resident image model of an idle runtime is closed with the rest.
            if (!image.isActive()) image.close();
            return result;
        }
    }

    /**
     * The chat model alone, and only while it is {@code modelId}: for a caller that loaded a model for
     * itself and hands back nothing else (the app sort). Embeddings, speech and an image model stay;
     * the backend's own unload deregisters the chat entry, as it does for {@link #unload()}.
     *
     * <p>Unlike {@link #unload()} this never cancels a load: by the time a backend loads it has
     * closed what it held, so the model in progress is another caller's. A generation in flight is
     * likewise someone's request and is left to finish, as {@link #evict} leaves a busy chat model.
     */
    /**
     * Closes the embedding models that are idle and leaves chat, speech and image as they are. A
     * model an embedding batch is using is left, as {@link #evict} leaves a busy one.
     */
    @NonNull @Override public JSONObject unloadEmbedder() throws JSONException {
        synchronized (loadLock) {
            for (TaiResidency.Entry entry : residency.snapshot()) {
                if (entry.kind == TaiResidency.Kind.EMBEDDING && entry.busy) {
                    return new JSONObject().put("ok", true).put("unloaded", false);
                }
            }
            embeddings.close();
            litertLmEmbeddings.close();
            mnnEmbeddings.close();
            return new JSONObject().put("ok", true).put("unloaded", true);
        }
    }

    @NonNull @Override public JSONObject unloadChatModel(@NonNull String modelId) throws JSONException {
        // Read before loadLock, which a load in progress holds for as long as it runs.
        if ("loading".equals(activeAssistant.getState().state)) return TaiRuntime.keptChatModel(this, modelId);
        synchronized (loadLock) {
            TaiRuntime holder = chatHolder(modelId);
            if (holder == null || holder.getState().activeGeneration) return TaiRuntime.keptChatModel(this, modelId);
            return holder.unload();
        }
    }

    @NonNull @Override public JSONObject keepWarm(@NonNull TaiModelSpec model, @NonNull TaiRuntimeOptions options, int minutes) throws JSONException {
        synchronized (loadLock) {
            TaiRuntime target = runtimeForModel(model);
            JSONObject conflict = activateLocked(target);
            if (conflict != null) return conflict;
            return target.keepWarm(model, options, minutes);
        }
    }

    /**
     * Closes the idle residents the budget chose to make room for a load, through the runtime that
     * holds each — an embedding runtime's {@code close()}, a chat backend's {@code unload()} — so
     * the registry deregisters them at the same points it always does. A resident that has become
     * busy or has gone since the plan was made is skipped, never interrupted. Returns the ids
     * actually evicted, for the load response's {@code evicted} list.
     */
    @NonNull
    public List<String> evict(@NonNull List<TaiResidency.Entry> victims) throws JSONException {
        ArrayList<String> evicted = new ArrayList<>();
        synchronized (loadLock) {
            for (TaiResidency.Entry victim : victims) {
                // Re-read the entry: the budget's plan or the pressure watch chose it lock-free,
                // and an embedding batch may have started on it since.
                TaiResidency.Entry current = residency.find(victim.kind, victim.modelId);
                if (current == null || current.busy) continue;
                switch (victim.kind) {
                    case EMBEDDING:
                        // Both LiteRT runtimes register under the litert-lm backend; the one that
                        // holds the victim is the one that says so.
                        if (TaiModelSpec.BACKEND_MNN_LLM.equals(victim.backend)) mnnEmbeddings.close();
                        else if (victim.modelId.equals(litertLmEmbeddings.loadedModelId())) litertLmEmbeddings.close();
                        else embeddings.close();
                        break;
                    case STT:
                        // Waits on the STT monitor for a transcription that started since the plan.
                        if (parakeetStt.isLoaded(victim.modelId)) parakeetStt.close();
                        else if (tinyAsrStt.isLoaded(victim.modelId)) tinyAsrStt.close();
                        else if (parakeetReduxStt.isLoaded(victim.modelId)) parakeetReduxStt.close();
                        else whisperStt.close();
                        break;
                    case TTS:
                        // Waits on the TTS monitor for a sentence that started since the plan.
                        if (phononTts.isLoaded(victim.modelId)) phononTts.close();
                        else kittenTts.close();
                        break;
                    case IMAGE:
                        // A generation that started since the plan holds the image monitor; skip it.
                        if (image.isActive()) continue;
                        image.close();
                        break;
                    case CHAT: {
                        TaiRuntime holder = chatHolder(victim.modelId);
                        if (holder == null || holder.getState().activeGeneration) continue;
                        holder.unload();
                        break;
                    }
                    default:
                        continue;
                }
                if (!residency.isResident(victim.kind, victim.modelId)) evicted.add(victim.modelId);
            }
        }
        return evicted;
    }

    /** The backend holding chat model {@code modelId}, or {@code null} when neither does. */
    @Nullable
    private TaiRuntime chatHolder(@NonNull String modelId) {
        for (TaiRuntime candidate : new TaiRuntime[] {liteRt, mnn}) {
            TaiRuntimeState state = candidate.getState();
            if (state.loaded && modelId.equals(state.loadedModelId)) return candidate;
        }
        return null;
    }

    // Never waits on loadLock: a load-cancel is only worth anything while the load is still running.
    @NonNull @Override public JSONObject cancel() throws JSONException {
        return activeAssistant.cancel();
    }

    // Native generation is long-running. Do not hold any router lock while it runs, otherwise
    // cancel/unload cannot reach the active backend until generation has already finished.
    @NonNull @Override public JSONObject generate(@NonNull String id, @NonNull TaiChatRequest request, @NonNull TaiRuntimeOptions options, @Nullable TaiGenerationCallback callback) throws JSONException { return runtimeForId(id).generate(id, request, options, callback); }

    @NonNull
    public JSONObject embed(@NonNull String modelId, @NonNull String input) throws JSONException {
        JSONObject error = new JSONObject();
        error.put("message", "Embeddings are not available for the active LiteRT/MNN backends.");
        error.put("type", "invalid_request_error");
        error.put("code", "capability_not_supported");
        JSONObject response = new JSONObject();
        response.put("error", error);
        response.put("_statusCode", 400);
        return response;
    }

    /** One image generation; see {@link MnnDiffusionRuntime#generate}. No router lock: a cancel never queues behind it. */
    @NonNull
    public JSONObject generateImage(@NonNull MnnDiffusionRuntime.Params params, @NonNull MnnDiffusionRuntime.Progress progress)
            throws JSONException {
        return image.generate(params, progress);
    }

    /** Discards the image generation in flight (the engine cannot stop mid-run); false when none is running. */
    public boolean cancelImage() {
        return image.requestCancel();
    }

    public boolean isImageActive() {
        return image.isActive();
    }

    /** The depth run in flight, if any; at most one, and none is kept once it ends. */
    private final Object depthLock = new Object();
    @Nullable private DepthMaker depthRun;

    /**
     * One depth image, off every router lock: the graph is registered as {@link TaiResidency.Kind#VISION}
     * (busy) for the run only and deregistered in {@code finally}, and the maker is dropped with it.
     * A second call while one runs answers {@link #CODE_DEPTH_BUSY}.
     */
    @NonNull
    public DepthMaker.Result makeDepth(@NonNull TaiModelSpec spec, @NonNull File photo, @NonNull File model,
                                       boolean distance, @NonNull File out, @NonNull DepthMaker.Progress progress) {
        DepthMaker maker = new DepthMaker();
        synchronized (depthLock) {
            if (depthRun != null) {
                return new DepthMaker.Result(false, false, CODE_DEPTH_BUSY, "A depth image is already being made.");
            }
            depthRun = maker;
        }
        // A depth run needs the memory a warm tap decoder holds.
        tapper.release();
        residency.register(TaiResidency.Entry.vision(spec));
        residency.setBusy(TaiResidency.Kind.VISION, spec.id, true);
        try {
            return maker.make(photo, model, distance, out, progress);
        } finally {
            residency.deregister(TaiResidency.Kind.VISION, spec.id);
            synchronized (depthLock) {
                depthRun = null;
            }
        }
    }

    /** Stops the depth run in flight; false when none is running. */
    public boolean cancelDepth() {
        DepthMaker maker;
        synchronized (depthLock) {
            maker = depthRun;
        }
        if (maker == null) return false;
        maker.cancel();
        return true;
    }

    public boolean isDepthActive() {
        synchronized (depthLock) {
            return depthRun != null;
        }
    }

    /** The subject run in flight, if any; at most one, and none is kept once it ends. */
    private final Object subjectLock = new Object();
    @Nullable private SubjectMaker subjectRun;

    /**
     * One subject mask, off every router lock, registered as {@link TaiResidency.Kind#VISION} (busy)
     * for the run only like {@link #makeDepth}. A second call while one runs answers {@link #CODE_DEPTH_BUSY}.
     */
    @NonNull
    public SubjectMaker.Result makeSubject(@NonNull TaiModelSpec spec, @NonNull File photo, @NonNull File model,
                                           @Nullable File out, @NonNull String accelerator, long floorMb,
                                           @NonNull SubjectMemoryGuard.Probe memory, @NonNull SubjectMemoryGuard.Killer killer,
                                           @NonNull DepthMaker.Progress progress) {
        SubjectMaker maker = new SubjectMaker(memory, killer);
        synchronized (subjectLock) {
            if (subjectRun != null || tapRun != null) {
                return SubjectMaker.Result.refused(CODE_DEPTH_BUSY, "A subject mask is already being made.", spec.id, accelerator);
            }
            subjectRun = maker;
        }
        // A subject or encoder run needs the memory a warm tap decoder holds.
        tapper.release();
        residency.register(TaiResidency.Entry.vision(spec));
        residency.setBusy(TaiResidency.Kind.VISION, spec.id, true);
        try {
            return maker.make(spec.id, photo, model, out, accelerator, floorMb, progress);
        } finally {
            residency.deregister(TaiResidency.Kind.VISION, spec.id);
            synchronized (subjectLock) {
                subjectRun = null;
            }
        }
    }

    /** The tap-to-choose tap in flight, if any; it holds the same slot as a subject run. */
    @Nullable private SubjectTapper tapRun;
    /** The one tapper of this process: it keeps the decoder and a photo's features warm between taps. */
    private final SubjectTapper tapper = new SubjectTapper();

    /**
     * One tap of tap-to-choose ({@link SubjectTapper}): the decoder on the CPU, registered busy for
     * the tap only. Refused as {@link #CODE_DEPTH_BUSY} while a subject run or another tap holds the slot.
     * The decoder and the photo's features stay loaded for the next tap until {@link #endTaps}.
     */
    @NonNull
    public SubjectMaker.Result tapSubject(@NonNull TaiModelSpec spec, @NonNull File decoder, @NonNull File constants,
                                          @NonNull File features, float x, float y, @NonNull File out,
                                          @NonNull SubjectMemoryGuard.Probe memory,
                                          @NonNull SubjectMemoryGuard.Killer killer) {
        synchronized (subjectLock) {
            if (subjectRun != null || tapRun != null) {
                return SubjectMaker.Result.refused(CODE_DEPTH_BUSY, "A subject mask is already being made.", spec.id,
                    SubjectMaker.ACCELERATOR_CPU);
            }
            tapRun = tapper;
        }
        residency.register(TaiResidency.Entry.vision(spec));
        residency.setBusy(TaiResidency.Kind.VISION, spec.id, true);
        try {
            return tapper.tap(spec.id, decoder, constants, features, x, y, out, memory, killer);
        } finally {
            residency.deregister(TaiResidency.Kind.VISION, spec.id);
            synchronized (subjectLock) {
                tapRun = null;
            }
        }
    }

    /** Lets go of the decoder and features kept warm between taps (after a tap in flight); true when any were held. */
    public boolean endTaps() {
        boolean held = tapper.isWarm();
        tapper.release();
        return held;
    }

    /** Stops the subject run or the tap in flight; false when none is running. */
    public boolean cancelSubject() {
        SubjectMaker maker;
        SubjectTapper tapper;
        synchronized (subjectLock) {
            maker = subjectRun;
            tapper = tapRun;
        }
        if (maker == null && tapper == null) return false;
        if (maker != null) maker.cancel();
        if (tapper != null) tapper.cancel();
        return true;
    }

    public boolean isSubjectActive() {
        synchronized (subjectLock) {
            return subjectRun != null || tapRun != null;
        }
    }

    /** Refused because another depth run holds the one graph slot. */
    static final String CODE_DEPTH_BUSY = "depth_busy";

    // Each embedding runtime serializes embed() and close() on its own monitor, so a running batch
    // finishes before unload() can close it. No router lock here: status and cancel never queue
    // behind an embedding batch.
    /**
     * @param inputType {@code "query"} or {@code "document"}; the task prefix EmbeddingGemma expects
     *                  (dawn embedding brief item 1). Other embedding families ignore it.
     * @param title     an optional document heading; ignored for {@code input_type: "query"}.
     *
     * <p>Whether a chat generation is active right now is read off {@link #activeAssistant} without
     * the router lock — a status poll, so it is fine to be a moment stale — and passed to the
     * embedding runtime so it runs at reduced threads/priority instead of contending with a live
     * reply for the CPU (dawn brief item 5).
     */
    @NonNull
    public JSONObject embed(@NonNull TaiModelSpec model, @NonNull List<String> inputs, int dimensions,
                             @NonNull String inputType, @Nullable String title) throws JSONException {
        boolean throttled = activeAssistant.getState().activeGeneration;
        if (isLiteRtLmEmbeddingModel(model)) {
            return liteRtEmbedderFor(litertLmEmbeddings).embed(model, inputs, dimensions, inputType, title, throttled);
        }
        if (isLiteRtEmbeddingFlatbuffer(model)) {
            liteRtEmbedderFor(embeddings);
            return embeddings.embed(model, inputs, dimensions, inputType, title, throttled);
        }
        if (isMnnEmbeddingModel(model)) return mnnEmbeddings.embed(model, inputs, dimensions, inputType, title, throttled);
        if (inputs.size() == 1 && dimensions <= 0) return embed(model.id, inputs.get(0));
        JSONObject error = new JSONObject();
        error.put("message", "Embeddings are not available for model '" + model.id + "'.");
        error.put("type", "invalid_request_error");
        error.put("param", "model");
        error.put("code", "capability_not_supported");
        JSONObject response = new JSONObject();
        response.put("error", error);
        response.put("_statusCode", 400);
        return response;
    }

    /**
     * {@code /v1/tokenize} (dawn brief, "nice to have"): the LiteRT embedding tokenizer's raw token
     * count for {@code text}, no task prefix and no BOS/EOS framing. Only the LiteRT/EmbeddingGemma
     * path exposes a standalone tokenizer today.
     */
    @NonNull
    public JSONObject tokenize(@NonNull TaiModelSpec model, @NonNull String text) throws JSONException {
        JSONObject response = new JSONObject();
        if (!isLiteRtEmbeddingFlatbuffer(model)) {
            JSONObject error = new JSONObject();
            error.put("message", isLiteRtLmEmbeddingModel(model)
                ? "Tokenize is only available for .tflite embedding models; .litertlm models expose no tokenizer."
                : "Tokenize is only available for the installed LiteRT embedding model today.");
            error.put("type", "invalid_request_error");
            error.put("param", "model");
            error.put("code", "capability_not_supported");
            response.put("error", error);
            response.put("_statusCode", 501);
            return response;
        }
        try {
            int tokens = embeddings.tokenCount(model, text);
            response.put("tokens", tokens);
            response.put("model", model.id);
            return response;
        } catch (Exception e) {
            JSONObject error = new JSONObject();
            error.put("message", "Tokenize failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            error.put("type", "server_error");
            error.put("code", "tokenize_failed");
            response.put("error", error);
            response.put("_statusCode", 500);
            return response;
        }
    }

    /**
     * Speech-to-text for a {@code speech_to_text} model. Like {@link #embed}, no router lock: the
     * STT runtime serializes transcribe/warm/close on its own monitor, and this is the path that
     * must stay open while a chat generation runs (dictating to an agent as it answers).
     */
    @NonNull
    JSONObject transcribe(@NonNull TaiModelSpec model, @NonNull File audio, @NonNull SttAsk ask) throws JSONException {
        if (!isSpeechToTextModel(model)) return notSpeechToText(model);
        return sttFor(model).transcribe(model, audio, ask);
    }

    /** Loads a {@code speech_to_text} model ahead of its first request; see {@link SttRuntime#warm}. */
    @NonNull
    JSONObject sttWarm(@NonNull TaiModelSpec model, @NonNull SttAsk ask) throws JSONException {
        if (!isSpeechToTextModel(model)) return notSpeechToText(model);
        return sttFor(model).warm(model, ask);
    }

    /** Closes every speech engine (each waits for a transcription in progress), so the next load is cold. */
    public void closeStt() {
        whisperStt.close();
        parakeetStt.close();
        tinyAsrStt.close();
        parakeetReduxStt.close();
    }

    /**
     * Speech output for a {@code text_to_speech} model, sentence by sentence into {@code sink}. No
     * router lock, like {@link #transcribe}: the TTS runtime serialises on its own monitor, and
     * reading aloud must not wait for a chat generation to finish.
     */
    @NonNull
    public JSONObject synthesizeSpeech(@NonNull TaiModelSpec model, @NonNull String text, @NonNull String voice, float speed,
                                       @NonNull TtsRuntime.Sink sink, @NonNull TtsRuntime.Cancellation cancellation)
            throws JSONException {
        if (!isTextToSpeechModel(model)) return notTextToSpeech(model);
        return ttsFor(model).synthesize(model, text, voice, speed, sink, cancellation);
    }

    /** Loads a {@code text_to_speech} model ahead of its first sentence. */
    @NonNull
    public JSONObject ttsWarm(@NonNull TaiModelSpec model) throws JSONException {
        if (!isTextToSpeechModel(model)) return notTextToSpeech(model);
        return ttsFor(model).warm(model);
    }

    /** Asks a running speech graph to stop; never blocks on the TTS monitor. */
    public void interruptSpeech() {
        kittenTts.interrupt();
        phononTts.interrupt();
    }

    /** The engine for {@code model}, the other one's model closed: two voices are never kept at once. */
    @NonNull
    private TtsRuntime ttsFor(@NonNull TaiModelSpec model) {
        boolean phonon = hasArchitecture(model, PhononTtsRuntime.ARCHITECTURE);
        (phonon ? kittenTts : phononTts).close();
        return phonon ? phononTts : kittenTts;
    }

    /** Closes the voice {@code model} takes over from, so that what it held is free before the load is weighed. */
    void closeReplacedVoice(@NonNull TaiModelSpec model) {
        ttsFor(model);
    }

    static boolean isTextToSpeechModel(@NonNull TaiModelSpec model) {
        String path = model.localPath == null ? "" : model.localPath.toLowerCase(Locale.ROOT);
        return model.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH)
            && path.endsWith(hasArchitecture(model, PhononTtsRuntime.ARCHITECTURE) ? ".gguf" : ".tflite");
    }

    @NonNull
    private JSONObject notTextToSpeech(@NonNull TaiModelSpec model) throws JSONException {
        JSONObject error = new JSONObject();
        error.put("message", "Speech output is not available for model '" + model.id + "'.");
        error.put("type", "invalid_request_error");
        error.put("param", "model");
        error.put("code", "capability_not_supported");
        JSONObject response = new JSONObject();
        response.put("error", error);
        response.put("_statusCode", 400);
        return response;
    }

    private boolean isSpeechToTextModel(@NonNull TaiModelSpec model) {
        String path = model.localPath == null ? "" : model.localPath.toLowerCase(Locale.ROOT);
        return model.capabilities.contains(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT) && path.endsWith(".tflite");
    }

    /**
     * The engine for a speech model, by family: TinyASR and Parakeet Redux by the catalog's
     * architecture, Parakeet by the catalog's architecture (or a {@code parakeet} file name for an
     * import), Whisper otherwise. The others are closed first, so one STT graph is resident at a
     * time — what {@link TaiResidency#creditedAvailable} assumes when it credits an STT load every
     * STT resident. Closing an idle engine is free.
     */
    @NonNull
    private SttRuntime sttFor(@NonNull TaiModelSpec model) {
        SttRuntime chosen = hasArchitecture(model, TinyAsrSttRuntime.ARCHITECTURE) ? tinyAsrStt
            : hasArchitecture(model, ParakeetReduxSttRuntime.ARCHITECTURE) ? parakeetReduxStt
            : isParakeetModel(model) ? parakeetStt : whisperStt;
        for (SttRuntime other : new SttRuntime[] {whisperStt, parakeetStt, tinyAsrStt, parakeetReduxStt}) {
            if (other != chosen) other.close();
        }
        return chosen;
    }

    private static boolean hasArchitecture(@NonNull TaiModelSpec model, @NonNull String architecture) {
        return architecture.equalsIgnoreCase(model.architecture);
    }

    static boolean isParakeetModel(@NonNull TaiModelSpec model) {
        String architecture = model.architecture == null ? "" : model.architecture.toLowerCase(Locale.ROOT);
        if (architecture.startsWith("parakeet")) return true;
        String name = model.localPath == null ? "" : new File(model.localPath).getName().toLowerCase(Locale.ROOT);
        return name.contains("parakeet");
    }

    @NonNull
    private JSONObject notSpeechToText(@NonNull TaiModelSpec model) throws JSONException {
        JSONObject error = new JSONObject();
        error.put("message", "Speech-to-text is not available for model '" + model.id + "'.");
        error.put("type", "invalid_request_error");
        error.put("param", "model");
        error.put("code", "capability_not_supported");
        JSONObject response = new JSONObject();
        response.put("error", error);
        response.put("_statusCode", 400);
        return response;
    }

    /** Makes {@code target} the active backend, unloading the previous one. Caller holds loadLock. */
    @Nullable
    private JSONObject activateLocked(@NonNull TaiRuntime target) throws JSONException {
        TaiRuntime current = activeAssistant;
        if (target == current) return null;
        if (current.getState().activeGeneration) return error("generation_active", "Cancel active generation before switching AI backends.");
        current.unload();
        activeAssistant = target;
        return null;
    }

    private TaiRuntime runtimeForId(String id) {
        TaiRuntimeState mnnState = mnn.getState();
        if (mnnState.loadedModelId != null && mnnState.loadedModelId.equals(id)) return mnn;
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(id);
        if (entry != null && TaiModelSpec.BACKEND_MNN_LLM.equals(entry.backend)) return mnn;
        return activeAssistant;
    }

    private TaiRuntime runtimeForModel(TaiModelSpec model) {
        if (TaiModelSpec.BACKEND_MNN_LLM.equals(model.backend)) return mnn;
        return liteRt;
    }

    private boolean isLiteRtEmbeddingFlatbuffer(@NonNull TaiModelSpec model) {
        String path = model.localPath == null ? "" : model.localPath.toLowerCase(Locale.ROOT);
        return TaiModelSpec.BACKEND_LITERT_LM.equals(model.backend)
            && model.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS)
            && path.endsWith(".tflite");
    }

    /**
     * An EmbeddingGemma 2-style {@code .litertlm} embedder, served by {@link LiteRtLmEmbeddingRuntime}:
     * a LiteRT-LM bundle whose endpoint capabilities include {@code text_embeddings}. A {@code .litertlm}
     * imported without capabilities is a chat model and never reaches this check.
     */
    static boolean isLiteRtLmEmbeddingModel(@NonNull TaiModelSpec model) {
        String path = model.localPath == null ? "" : model.localPath.toLowerCase(Locale.ROOT);
        return TaiModelSpec.BACKEND_LITERT_LM.equals(model.backend)
            && model.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS)
            && path.endsWith(".litertlm");
    }

    /**
     * Closes the other LiteRT embedding runtime before {@code target} is used, so at most one LiteRT
     * embedder is resident: {@link TaiResidency} tells embedders apart only by backend, and both
     * register under litert-lm, so two at once would be credited and evicted as one slot. Closing an
     * idle runtime is free; one mid-batch is waited for on its own monitor.
     */
    @NonNull
    private <T> T liteRtEmbedderFor(@NonNull T target) {
        if (target == litertLmEmbeddings) {
            if (embeddings.loadedModelId() != null) embeddings.close();
        } else if (litertLmEmbeddings.loadedModelId() != null) {
            litertLmEmbeddings.close();
        }
        return target;
    }

    private boolean isMnnEmbeddingModel(@NonNull TaiModelSpec model) {
        String path = model.localPath == null ? "" : model.localPath.toLowerCase(Locale.ROOT);
        return TaiModelSpec.BACKEND_MNN_LLM.equals(model.backend)
            && model.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS)
            && path.endsWith("config.json");
    }

    private JSONObject error(String code, String message) throws JSONException {
        JSONObject result = new JSONObject();
        result.put("ok", false); result.put("error", code); result.put("message", message); result.put("_statusCode", 409);
        return result;
    }
}
