package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.Map;

import com.termux.ai.TaiSubjectChoice.Outcome;

/**
 * The shell's {@code tai subject}: downloads the subject model when it is missing, then makes the
 * mask of a photo, blocking the calling thread (the local API's request thread) until it ends.
 * The order is {@link TaiDepthFlow}'s. A download started here goes on mobile data: the developer
 * asked for that for this verb, so a transfer the engine paused for the network or the app closing
 * is resumed at once instead of waiting for an unmetered network. Every other download keeps its
 * default. One request at a time; {@link #cancel} stops whichever phase is going.
 */
public final class TaiSubject {
    static final String CODE_CANCELLED = SubjectMaker.CODE_CANCELLED;
    /** The phone is known to run neither subject model. */
    static final String CODE_NO_SUBJECT_MODEL = "no_subject_model";
    private static final String NO_SUBJECT_MODEL_MESSAGE = "This phone has no subject model that fits in its memory.";
    private static final long POLL_MS = 500L;
    private static final Object LOCK = new Object();
    @Nullable private static Run active;
    /** A request is going; between two attempts of the policy no {@link #active} run exists. */
    private static boolean busy;
    private static volatile boolean cancelRequested;

    private TaiSubject() {}

    /** Progress of one request, on the thread that called {@link #run}. */
    public interface Listener {
        /** The model is being downloaded; 0-100 of its size. */
        void onDownloading(int percent);

        /** The mask is being made: the stage and 0-100 of the run. */
        void onMaking(@NonNull String stage, int percent);
    }

    private static boolean ready(@NonNull Context app, @NonNull String id) {
        TaiModelStore store = new TaiModelStore(app);
        Map<String, TaiModelSpec> installed = store.getInstalledUserModels();
        if (installed.containsKey(id)) return true;
        return store.getDownloadedReadableModels().containsKey(id);
    }

    /**
     * Downloads {@code model} if missing, then makes the mask of {@code photo} at {@code out}
     * ({@code null} for the timing-only SAM encoder). With no model and no accelerator the choice is
     * the phone's ({@link TaiSubjectChoice}): ormbg on the GPU, U-2-Net on the CPU after it, the
     * outcome remembered, and the result's {@code model} says which ran. A named model runs on the
     * named accelerator (the CPU when none); no model with an accelerator runs the phone's model on
     * that accelerator alone. Blocking; never throws. A second request while one runs is refused as busy.
     */
    @NonNull
    public static SubjectMaker.Result run(@NonNull Context context, @NonNull File photo, @Nullable File out,
                                          @Nullable String model, @Nullable String accelerator,
                                          @Nullable String floorMb, boolean allowMetered,
                                          @NonNull Listener listener) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        String modelId = TaiSubjectModels.model(model);
        if (modelId == null) {
            return SubjectMaker.Result.refused(TaiSubjectRuns.CODE_BAD_REQUEST,
                "The model must be ormbg, u2net or sam2-encoder.", String.valueOf(model),
                String.valueOf(accelerator));
        }
        String requested = TaiSubjectModels.accelerator(accelerator);
        if (requested == null) {
            return SubjectMaker.Result.refused(TaiSubjectRuns.CODE_BAD_REQUEST,
                "The accelerator must be cpu, gpu or auto.", modelId, String.valueOf(accelerator));
        }
        if (out == null && TaiSubjectModels.writesMask(modelId)) {
            return SubjectMaker.Result.refused(TaiSubjectRuns.CODE_BAD_REQUEST,
                "An output path is required for this model.", modelId, requested);
        }
        long floor = SubjectMemoryGuard.floorMbOf(floorMb);
        if (floor == SubjectMemoryGuard.INVALID_FLOOR) {
            return SubjectMaker.Result.refused(TaiSubjectRuns.CODE_BAD_REQUEST,
                "The memory floor must be a whole number of MB.", modelId, requested);
        }
        boolean followPolicy = isBlank(model) && isBlank(accelerator);
        Outcome remembered = Outcome.UNKNOWN;
        if (isBlank(model)) {
            remembered = TaiLayeredPhoto.recall(app);
            if (followPolicy && TaiSubjectChoice.first(remembered) == null) {
                return SubjectMaker.Result.refused(CODE_NO_SUBJECT_MODEL, NO_SUBJECT_MODEL_MESSAGE, "", "");
            }
        }
        synchronized (LOCK) {
            if (busy) {
                return SubjectMaker.Result.refused(MultiBackendTaiRuntime.CODE_DEPTH_BUSY,
                    "A subject mask is already being made.", modelId, requested);
            }
            busy = true;
            cancelRequested = false;
        }
        try {
            if (followPolicy) {
                return followPolicy(app, remembered, photo, out, floor, allowMetered, listener);
            }
            if (isBlank(model)) {
                // The phone's model, on the accelerator the caller forced.
                TaiSubjectChoice.Attempt first = TaiSubjectChoice.first(remembered);
                modelId = first == null ? TaiModelCatalog.ORMBG_ID : first.modelId;
            }
            return attempt(app, modelId, requested, photo, out, floor, allowMetered, listener);
        } finally {
            synchronized (LOCK) {
                busy = false;
                active = null;
            }
        }
    }

    /** The phone's choice: attempts in the policy's order, what they teach remembered, the set tidied after a change. */
    @NonNull
    private static SubjectMaker.Result followPolicy(@NonNull Context app, @NonNull Outcome remembered,
                                                    @NonNull File photo, @Nullable File out, long floor,
                                                    boolean allowMetered, @NonNull Listener listener) {
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(remembered,
            attempt -> attempt(app, attempt.modelId, attempt.accelerator, photo, out, floor, allowMetered, listener),
            () -> cancelRequested);
        if (followed.learned != Outcome.UNKNOWN) {
            TaiLayeredPhoto.remember(app, followed.learned);
            if (followed.learned != remembered) TaiLayeredPhoto.reconcile(app, followed.learned);
        }
        return followed.result == null
            ? SubjectMaker.Result.refused(CODE_NO_SUBJECT_MODEL, NO_SUBJECT_MODEL_MESSAGE, "", "")
            : followed.result;
    }

    /** One download-then-make of one model; the run is the one {@link #cancel} reaches. */
    @NonNull
    private static SubjectMaker.Result attempt(@NonNull Context app, @NonNull String modelId, @NonNull String requested,
                                               @NonNull File photo, @Nullable File out, long floor,
                                               boolean allowMetered, @NonNull Listener listener) {
        if (cancelRequested) return SubjectMaker.Result.refused(CODE_CANCELLED, "Cancelled.", modelId, requested);
        Run run = new Run(app, modelId, requested, photo, out, floor, allowMetered, listener);
        synchronized (LOCK) {
            active = run;
        }
        if (cancelRequested) run.cancel();
        return run.execute();
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Stops the download or the run in flight; false when none is going. Safe from any thread. */
    public static boolean cancel() {
        Run run;
        synchronized (LOCK) {
            if (!busy) return false;
            cancelRequested = true;
            run = active;
        }
        if (run != null) run.cancel();
        return true;
    }

    /** One request. */
    private static final class Run implements TaiDepthFlow.Sink {
        private final Context app;
        private final String modelId;
        private final String requested;
        private final File photo;
        @Nullable private final File out;
        private final boolean allowMetered;
        /** The measurement floor in MB, negative for none. */
        private final long floorMb;
        private final Listener listener;
        private final TaiDepthFlow flow = new TaiDepthFlow(this);
        private volatile boolean cancelled;
        private volatile boolean making;
        @Nullable private volatile String failedCode;

        Run(@NonNull Context app, @NonNull String modelId, @NonNull String requested, @NonNull File photo,
            @Nullable File out, long floorMb, boolean allowMetered, @NonNull Listener listener) {
            this.floorMb = floorMb;
            this.app = app;
            this.modelId = modelId;
            this.requested = requested;
            this.photo = photo;
            this.out = out;
            this.allowMetered = allowMetered;
            this.listener = listener;
        }

        @NonNull
        SubjectMaker.Result execute() {
            TaiDepthFlow.Action action = flow.begin(ready(app, modelId));
            if (action == TaiDepthFlow.Action.START_DOWNLOAD && !download()) {
                return finish();
            }
            if (cancelled) return finish();
            if (flow.phase() != TaiDepthFlow.Phase.MAKING) return finish();
            making = true;
            SubjectMaker.Result result;
            try {
                result = TaiManager.getInstance(app).subject().make(photo.getPath(), out == null ? null : out.getPath(), modelId, requested, floorMb,
                    (stage, percent) -> {
                        if (cancelled) cancelRun();
                        flow.onMakeStage(percent);
                        listener.onMaking(stage, percent);
                    });
            } catch (RuntimeException e) {
                result = SubjectMaker.Result.refused(TaiSubjectRuns.CODE_RUNTIME_UNAVAILABLE,
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), modelId, requested);
            }
            if (cancelled && result.ok) {
                // Cancelled just as it finished: a cancelled request leaves no file.
                //noinspection ResultOfMethodCallIgnored
                if (out != null) out.delete();
                return SubjectMaker.Result.refused(CODE_CANCELLED, "Cancelled.", modelId, requested);
            }
            flow.onMakeResult(result.ok, result.code);
            return result;
        }

        /** Queues the download and waits for it. True when the model is installed and the run may start. */
        private boolean download() {
            boolean queued = false;
            try {
                JSONObject queuedResult = TaiManager.getInstance(app).modelManagement().downloadCatalogModel(modelId);
                queued = queuedResult.optBoolean("ok", false);
            } catch (JSONException | RuntimeException ignored) {
            }
            if (!queued) {
                flow.onDownloadStartFailed();
                return false;
            }
            boolean seen = false;
            TaiDownloadHub hub = TaiDownloadHub.get(app);
            while (!cancelled && flow.phase() == TaiDepthFlow.Phase.DOWNLOADING) {
                TaiDownloadHub.Snapshot mine = mine(hub.snapshot());
                if (mine != null && allowMetered && mine.isPaused()
                    && TaiDownloadQueue.autoResumable(mine.record == null ? new JSONObject() : mine.record)) {
                    TaiDownloadEngine.getInstance(app).resume(modelId);
                }
                TaiDepthFlow.Action action = flow.onDownloadSnapshot(mine, seen);
                if (mine != null) seen = true;
                if (action == TaiDepthFlow.Action.START_MAKE) return true;
                try {
                    Thread.sleep(POLL_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    cancel();
                    return false;
                }
            }
            return flow.phase() == TaiDepthFlow.Phase.MAKING;
        }

        @Nullable
        private TaiDownloadHub.Snapshot mine(@NonNull List<TaiDownloadHub.Snapshot> downloads) {
            TaiDownloadHub.Snapshot mine = null;
            for (TaiDownloadHub.Snapshot item : downloads) {
                if (modelId.equals(item.modelId) && (mine == null || item.updatedAtMs >= mine.updatedAtMs)) mine = item;
            }
            return mine;
        }

        @NonNull
        private SubjectMaker.Result finish() {
            if (cancelled) return SubjectMaker.Result.refused(CODE_CANCELLED, "Cancelled.", modelId, requested);
            String code = failedCode;
            return SubjectMaker.Result.refused(code == null ? TaiDepthFlow.CODE_DOWNLOAD_FAILED : code,
                downloadMessage(code), modelId, requested);
        }

        @NonNull
        private static String downloadMessage(@Nullable String code) {
            if (TaiDepthFlow.CODE_NO_SPACE.equals(code)) return "Not enough free storage to download the subject model.";
            if (TaiDepthFlow.CODE_DOWNLOAD_START_FAILED.equals(code)) return "The subject model download could not be started.";
            return "The subject model could not be downloaded.";
        }

        private void cancelRun() {
            try {
                TaiManager.getInstance(app).subject().cancel();
            } catch (JSONException | RuntimeException ignored) {
            }
        }

        void cancel() {
            cancelled = true;
            TaiDepthFlow.Action action = flow.cancel();
            try {
                if (making) {
                    cancelRun();
                } else if (action == TaiDepthFlow.Action.CANCEL_DOWNLOAD) {
                    TaiManager.getInstance(app).modelManagement()
                        .cancelDownload(new JSONObject().put("modelId", modelId).toString());
                }
            } catch (JSONException | RuntimeException ignored) {
            }
        }

        // ---- the flow's sink ----

        @Override
        public void onDownloading(int percent) {
            listener.onDownloading(percent);
        }

        @Override
        public void onMaking(int percent) {
        }

        @Override
        public void onDone() {
        }

        @Override
        public void onFailed(@NonNull String code) {
            failedCode = code;
        }
    }
}
