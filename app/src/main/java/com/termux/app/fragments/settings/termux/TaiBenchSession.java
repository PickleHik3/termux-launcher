package com.termux.app.fragments.settings.termux;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.ai.TaiBenchGuardRules;
import com.termux.ai.TaiDeviceConditions;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiFeatureCheckRunner;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiBenchHost;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiModelStore;
import com.termux.ai.SttAcceleratorChoices;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TaiVoiceBench;
import com.termux.ai.TaiVoiceBenchRunner;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The benchmark run, app-scoped: a run outlives the screen that started it. One worker thread
 * downloads the models that need downloading (spec decision 2), then calls
 * {@link TaiBenchHost#benchRun}, which blocks while the runtime streams; every event is posted to
 * the main thread, folded into the one {@link TaiBenchRunState}, and the attached listeners
 * (the Run screen, while it is open) are told. Re-opening the benchmark while a run is going
 * shows the Run screen over this same state.
 *
 * <p>Stop is {@link TaiManager#cancelRuntime} on a separate thread (the worker is blocked in
 * the stream); the harness keeps the phases that finished. "Skip the wait" is
 * {@link TaiBenchHost#skipBenchCooldown}. While a run is active the phone's battery, heat and free
 * RAM are sampled every {@link #CONDITIONS_INTERVAL_MS} for the Run screen's tiles.
 *
 * <p>Models that were downloaded for the run are deleted afterwards when the plan says so; their
 * results stay in the store, marked not installed by {@link TaiBenchHost#benchmarks}.
 *
 * <p>The feature check ({@link #startFeatureCheck}) is a run of this same session: its runner sends
 * events of the harness's shape, so the Run screen, Stop, "Skip the wait" and the hold on leaving
 * all work on it unchanged.
 */
public final class TaiBenchSession {
    /** Told on the main thread after every state change. */
    public interface Listener {
        void onBenchStateChanged(@NonNull TaiBenchRunState state);
    }

    /** One model of a run: installed, or a catalogue entry to download first. */
    public static final class Model {
        @NonNull public final String modelId;
        @NonNull public final String displayName;
        public final boolean installed;
        public final long sizeBytes;

        public Model(@NonNull String modelId, @NonNull String displayName, boolean installed, long sizeBytes) {
            this.modelId = modelId;
            this.displayName = displayName;
            this.installed = installed;
            this.sizeBytes = sizeBytes;
        }
    }

    /** Starts a plan the run screen's Start hands over: a bench run, a voice run or the feature check. */
    public interface Starter {
        @MainThread
        void start(@NonNull Context context, @NonNull Plan plan);
    }

    /**
     * A plan waiting on the run screen's Ready: its step line ("Ready · 3 models · about 9 min"),
     * the models, and who starts it. Held here, not in the screen's arguments, because the starter
     * is code; a process that died meanwhile shows the screen with nothing to start.
     */
    public static final class Ready {
        @NonNull public final String step;
        @NonNull public final String presetId;
        public final boolean compare;
        @NonNull public final List<Model> models;
        /** How many entries the run will have, for the count chip; the models when not known. */
        public final int count;
        @NonNull public final Starter starter;

        public Ready(@NonNull String step, @NonNull String presetId, boolean compare, @NonNull List<Model> models,
                     int count, @NonNull Starter starter) {
            this.step = step;
            this.presetId = presetId;
            this.compare = compare;
            this.models = Collections.unmodifiableList(new ArrayList<>(models));
            this.count = count;
            this.starter = starter;
        }
    }

    /** What the Check's Start hands over. */
    public static final class Plan {
        @NonNull public final String presetId;
        /** Run the CPU and the GPU where the model supports both, not only the processor an automatic load picks. */
        public final boolean compare;
        @NonNull public final List<Model> models;
        public final boolean removeAfterwards;

        public Plan(@NonNull String presetId, boolean compare, @NonNull List<Model> models, boolean removeAfterwards) {
            this.presetId = presetId;
            this.compare = compare;
            this.models = Collections.unmodifiableList(new ArrayList<>(models));
            this.removeAfterwards = removeAfterwards;
        }

        public int downloadCount() {
            int count = 0;
            for (Model model : models) if (!model.installed) count++;
            return count;
        }

        public long downloadBytes() {
            long bytes = 0L;
            for (Model model : models) if (!model.installed) bytes += Math.max(0L, model.sizeBytes);
            return bytes;
        }
    }

    static final long CONDITIONS_INTERVAL_MS = 5_000L;
    static final long DOWNLOAD_POLL_MS = 500L;

    private static volatile TaiBenchSession instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TaiBenchRunState state = new TaiBenchRunState();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> daemon(runnable, "tai-bench-session"));
    private final ExecutorService control = Executors.newSingleThreadExecutor(runnable -> daemon(runnable, "tai-bench-control"));
    private final ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor(runnable -> daemon(runnable, "tai-bench-sampler"));
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean stopRequested = new AtomicBoolean();
    @Nullable private volatile ScheduledFuture<?> sampling;
    /** A run that goes on in this process (the feature check, a voice run); {@code null} during a text bench run. */
    @Nullable private volatile LocalRun featureCheck;

    /** What Stop, "Skip the wait" and the hold reach on a run in this process. */
    interface LocalRun {
        void requestStop(@NonNull String reason);

        void skipCooldown();

        void setHeld(boolean held);
    }
    /** The application, from the last start: what the pause's notice is cancelled through. */
    @Nullable private volatile Context appContext;
    /** The plan the run screen offers to start; main thread. */
    @Nullable private Ready ready;
    /** You left the run screen: the run pauses after its step and waits for Continue. Main thread. */
    private boolean paused;
    private long pausedAtMs;
    /**
     * The hold the user asked for, kept so it reaches a runner or harness that did not exist yet
     * when they left (during the downloads, or before the worker built the runner).
     */
    private volatile boolean heldWanted;
    /** Guards {@link #heldWanted} and {@link #featureCheck} together where a hold is passed on. */
    private final Object holdLock = new Object();
    /** The ids of the models this run downloaded, to delete afterwards; the last finished run's until the next starts. */
    @NonNull private volatile List<String> downloadedIds = Collections.emptyList();

    private TaiBenchSession() {
    }

    @NonNull
    public static TaiBenchSession get() {
        TaiBenchSession session = instance;
        if (session == null) {
            synchronized (TaiBenchSession.class) {
                session = instance;
                if (session == null) {
                    session = new TaiBenchSession();
                    instance = session;
                }
            }
        }
        return session;
    }

    @NonNull
    private static Thread daemon(@NonNull Runnable runnable, @NonNull String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }

    /** The one state; read it on the main thread only. */
    @NonNull
    @MainThread
    public TaiBenchRunState state() {
        return state;
    }

    /** Whether a run (downloads included) is going. Any thread. */
    public boolean isActive() {
        return running.get();
    }

    /** Puts {@code next} on the run screen's Ready; the screen opens on it. */
    @MainThread
    public void prepare(@NonNull Ready next) {
        ready = next;
        notifyListeners();
    }

    @Nullable
    @MainThread
    public Ready ready() {
        return ready;
    }

    /** Start took the plan, or Back dropped it. */
    @MainThread
    public void clearReady() {
        ready = null;
    }

    /** Whether the run waits for Continue because you left its screen. */
    @MainThread
    public boolean paused() {
        return paused;
    }

    /** When you left, as the wall clock read. */
    @MainThread
    public long pausedAtMs() {
        return pausedAtMs;
    }

    /**
     * You left the run screen: the run pauses at the end of its step (spec Safety table,
     * Screen/app row) and waits for {@link #resume}. A no-op while nothing runs or it already waits.
     */
    @MainThread
    public void leave(@NonNull Context context) {
        if (!running.get() || paused) return;
        paused = true;
        pausedAtMs = System.currentTimeMillis();
        hold(context, true);
        notifyListeners();
    }

    /** Continue: the paused run goes on. */
    @MainThread
    public void resume(@NonNull Context context) {
        if (!paused) return;
        paused = false;
        hold(context, false);
        TaiBenchNotice.cancel(context);
        notifyListeners();
    }

    @MainThread
    public void addListener(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
    }

    @MainThread
    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    /**
     * Starts a run; ignored (returns {@code false}) while one is active. {@code bestTpsBeforeRun}
     * is the leaderboard's top decode speed now, so an entry that beats it can say "New best".
     */
    @MainThread
    public boolean start(@NonNull Context context, @NonNull Plan plan, double bestTpsBeforeRun) {
        if (!running.compareAndSet(false, true)) return false;
        appContext = context.getApplicationContext();
        paused = false;
        heldWanted = false;
        stopRequested.set(false);
        List<TaiBenchRunState.Planned> planned = new ArrayList<>();
        for (Model model : plan.models) {
            planned.add(new TaiBenchRunState.Planned(model.modelId, model.displayName, !model.installed));
        }
        state.begin(plan.presetId, planned, bestTpsBeforeRun, System.currentTimeMillis());
        notifyListeners();
        Context app = context.getApplicationContext();
        startSampling(app);
        worker.execute(() -> {
            try {
                run(app, plan);
            } finally {
                stopSampling();
                running.set(false);
                post(synthetic("session_end").put("reason", stopRequested.get() ? "cancelled" : "ended"));
            }
        });
        return true;
    }

    /**
     * Starts a feature check of {@code features}, named {@code labels} on the Run screen; ignored (returns
     * {@code false}) while a run is active.
     */
    @MainThread
    public boolean startFeatureCheck(@NonNull Context context, @NonNull List<TaiFunction> features,
                                     @NonNull List<String> labels) {
        if (!running.compareAndSet(false, true)) return false;
        appContext = context.getApplicationContext();
        paused = false;
        heldWanted = false;
        stopRequested.set(false);
        List<TaiBenchRunState.Planned> planned = new ArrayList<>();
        for (int i = 0; i < features.size(); i++) {
            planned.add(new TaiBenchRunState.Planned(features.get(i).id(), i < labels.size() ? labels.get(i) : features.get(i).id(), false));
        }
        state.begin(TaiFeatureCheckRunner.PRESET_ID, planned, 0.0, System.currentTimeMillis());
        notifyListeners();
        Context app = context.getApplicationContext();
        startSampling(app);
        List<TaiFunction> chosen = new ArrayList<>(features);
        worker.execute(() -> {
            TaiFeatureCheckRunner runner = new TaiFeatureCheckRunner(app, this::post);
            attach(new LocalRun() {
                @Override
                public void requestStop(@NonNull String reason) {
                    runner.requestStop(reason);
                }

                @Override
                public void skipCooldown() {
                    runner.skipCooldown();
                }

                @Override
                public void setHeld(boolean held) {
                    runner.setHeld(held);
                }
            });
            // A Stop that came before the runner existed reached no one: pass it on.
            if (stopRequested.get()) runner.requestStop("cancelled");
            try {
                if (!stopRequested.get()) runner.run(chosen, false);
            } catch (RuntimeException e) {
                String message = e.getMessage() == null || e.getMessage().isEmpty() ? e.getClass().getSimpleName() : e.getMessage();
                post(synthetic("error").put("code", "check_failed").put("message", message));
            } finally {
                featureCheck = null;
                stopSampling();
                running.set(false);
                post(synthetic("session_end").put("reason", stopRequested.get() ? "cancelled" : "ended"));
            }
        });
        return true;
    }

    /**
     * Starts a voice run of the installed speech models {@code models} ({@link TaiVoiceBenchRunner}); ignored
     * (returns {@code false}) while a run is active. Each model runs on the CPU, and on the GPU where the
     * Speech accelerator row offers it.
     */
    @MainThread
    public boolean startVoice(@NonNull Context context, @NonNull List<Model> models) {
        if (!running.compareAndSet(false, true)) return false;
        appContext = context.getApplicationContext();
        paused = false;
        heldWanted = false;
        stopRequested.set(false);
        List<TaiBenchRunState.Planned> planned = new ArrayList<>();
        for (Model model : models) planned.add(new TaiBenchRunState.Planned(model.modelId, model.displayName, false));
        state.begin(TaiVoiceBench.PRESET_ID, planned, 0.0, System.currentTimeMillis());
        notifyListeners();
        Context app = context.getApplicationContext();
        startSampling(app);
        List<Model> chosen = new ArrayList<>(models);
        worker.execute(() -> {
            TaiVoiceBenchRunner runner = TaiVoiceBenchRunner.forContext(app, this::post);
            attach(new LocalRun() {
                @Override
                public void requestStop(@NonNull String reason) {
                    runner.requestStop(reason);
                }

                @Override
                public void skipCooldown() {
                    runner.skipCooldown();
                }

                @Override
                public void setHeld(boolean held) {
                    runner.setHeld(held);
                }
            });
            if (stopRequested.get()) runner.requestStop("cancelled");
            try {
                if (!stopRequested.get()) runner.run(voiceTargets(app, chosen), false);
            } catch (RuntimeException e) {
                String message = e.getMessage() == null || e.getMessage().isEmpty() ? e.getClass().getSimpleName() : e.getMessage();
                post(synthetic("error").put("code", "benchmark_failed").put("message", message));
            } finally {
                featureCheck = null;
                stopSampling();
                running.set(false);
                post(synthetic("session_end").put("reason", stopRequested.get() ? "cancelled" : "ended"));
            }
        });
        return true;
    }

    /** The chosen speech models as they are installed now, each with whether the GPU is offered for it. */
    @NonNull
    private static List<TaiVoiceBenchRunner.Target> voiceTargets(@NonNull Context app, @NonNull List<Model> models) {
        Map<String, TaiModelSpec> installed = new HashMap<>();
        for (TaiModelSpec spec : TaiSpeechModels.installed(new TaiModelStore(app))) installed.put(spec.id, spec);
        boolean deviceGpu = SttAcceleratorChoices.deviceSupportsGpu(app);
        List<TaiVoiceBenchRunner.Target> targets = new ArrayList<>();
        for (Model model : models) {
            TaiModelSpec spec = installed.get(model.modelId);
            if (spec == null) continue;
            boolean gpu = SttAcceleratorChoices.gpuOffered(deviceGpu, SttAcceleratorChoices.gpuFailure(app, spec));
            boolean gpuOnly = TaiSpeechModels.needsGpuFp32(spec.id);
            targets.add(new TaiVoiceBenchRunner.Target(spec.id, model.displayName, spec.localPath, spec.sizeBytes,
                gpu || gpuOnly, gpuOnly));
        }
        return targets;
    }

    /** Stops the run after the current generation; downloads in progress are cancelled. */
    public void stop(@NonNull Context context) {
        if (!running.get()) return;
        stopRequested.set(true);
        post(synthetic("stop_requested"));
        Context app = context.getApplicationContext();
        LocalRun check = featureCheck;
        control.execute(() -> {
            if (check != null) {
                check.requestStop("cancelled");
                return;
            }
            try {
                TaiManager.getInstance(app).cancelRuntime();
            } catch (JSONException | RuntimeException ignored) {
            }
        });
    }

    /** "Skip the wait": ends the cool-down in progress; that entry is marked warm start. */
    public void skipWait(@NonNull Context context) {
        if (!running.get()) return;
        LocalRun check = featureCheck;
        if (check != null) {
            check.skipCooldown();
            return;
        }
        Context app = context.getApplicationContext();
        control.execute(() -> {
            try {
                TaiManager.getInstance(app).benchHost().skipBenchCooldown();
            } catch (JSONException | RuntimeException ignored) {
            }
        });
    }

    /** The runner of a feature check or voice run, once it exists; a hold taken before then reaches it now. */
    @VisibleForTesting
    void attach(@NonNull LocalRun run) {
        // One lock with hold(): a Continue cannot slip between reading the hold and passing it on.
        synchronized (holdLock) {
            featureCheck = run;
            if (heldWanted) run.setHeld(true);
        }
    }

    /**
     * "Leaving pauses at the end of the current step; Resume on return" (spec Safety table): holds
     * or releases the active run's guard. The Run screen calls this through {@link #leave} and
     * {@link #resume}. A no-op on the runner while nothing is running.
     */
    public void hold(@NonNull Context context, boolean held) {
        synchronized (holdLock) {
            heldWanted = held;
            sendHold(context);
        }
    }

    /**
     * Hands the hold the user asked for to the runner or the harness. The harness hears it on the
     * control thread, which reads the wish when the task runs: the last task sent carries the last
     * wish, so a re-sent hold queued behind a Continue cannot leave the run held.
     */
    private void sendHold(@NonNull Context context) {
        if (!running.get()) return;
        synchronized (holdLock) {
            LocalRun check = featureCheck;
            if (check != null) {
                check.setHeld(heldWanted);
                return;
            }
        }
        Context app = context.getApplicationContext();
        control.execute(() -> {
            try {
                TaiManager.getInstance(app).benchHost().holdBench(new JSONObject().put("held", heldWanted).toString());
            } catch (JSONException | RuntimeException ignored) {
            }
        });
    }

    // ---- the worker ------------------------------------------------------------------------

    private void run(@NonNull Context app, @NonNull Plan plan) {
        TaiManager manager = TaiManager.getInstance(app);
        List<String> downloaded = new ArrayList<>();
        List<String> toBench = new ArrayList<>();
        boolean heldTooLong = false;
        for (Model model : plan.models) {
            if (!waitWhileHeld(DOWNLOAD_POLL_MS, TaiBenchGuardRules.HELD_TIMEOUT_MS)) {
                heldTooLong = true;
                break;
            }
            if (stopRequested.get()) break;
            if (model.installed) {
                toBench.add(model.modelId);
                continue;
            }
            if (download(app, manager, model)) {
                downloaded.add(model.modelId);
                toBench.add(model.modelId);
            }
        }
        downloadedIds = downloaded;
        if (!heldTooLong && !waitWhileHeld(DOWNLOAD_POLL_MS, TaiBenchGuardRules.HELD_TIMEOUT_MS)) heldTooLong = true;
        if (heldTooLong) {
            // Paused past the bench's own limit before the tests began: it ends as a held bench would.
            post(synthetic("done").put("stopped", "left"));
        } else if (stopRequested.get()) {
            post(synthetic("done").put("stopped", "cancelled"));
        } else if (toBench.isEmpty()) {
            post(synthetic("error").put("code", "nothing_to_run").put("message", "None of the models could be downloaded."));
        } else {
            bench(app, manager, plan, toBench);
        }
        if (plan.removeAfterwards) {
            for (String modelId : downloaded) {
                try {
                    manager.modelManagement().deleteModel(new JSONObject().put("modelId", modelId).put("confirm", true).toString());
                } catch (JSONException | RuntimeException ignored) {
                }
            }
            TaiDownloadHub.get(app).refresh();
        }
        // The run is over (finished or stopped): nothing left to hold, so clear it rather than
        // leave it set for whatever runs next.
        try {
            manager.benchHost().holdBench(new JSONObject().put("held", false).toString());
        } catch (JSONException | RuntimeException ignored) {
        }
    }

    /**
     * Between downloads, and before the tests begin, a held run waits for Continue or Stop;
     * {@code false} when the hold outlasts {@code timeoutMs} (the bench's own limit on a hold).
     */
    @VisibleForTesting
    boolean waitWhileHeld(long pollMs, long timeoutMs) {
        long start = System.nanoTime();
        while (heldWanted && !stopRequested.get()) {
            if ((System.nanoTime() - start) / 1_000_000L >= timeoutMs) return false;
            try {
                Thread.sleep(pollMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return true;
            }
        }
        return true;
    }

    /** Starts one catalogue download and waits for it to land; {@code false} when it did not. */
    private boolean download(@NonNull Context app, @NonNull TaiManager manager, @NonNull Model model) {
        post(synthetic("download_start").put("modelId", model.modelId).put("displayName", model.displayName)
            .put("totalBytes", model.sizeBytes));
        JSONObject started;
        try {
            started = manager.modelManagement().downloadCatalogModel(model.modelId);
        } catch (JSONException | RuntimeException e) {
            started = null;
        }
        if (started == null || !started.optBoolean("ok", false)) {
            post(synthetic("download_done").put("modelId", model.modelId).put("ok", false)
                .put("reason", started == null ? "download failed" : started.optString("message", "download failed")));
            return false;
        }
        TaiDownloadHub hub = TaiDownloadHub.get(app);
        while (true) {
            if (stopRequested.get()) {
                try {
                    manager.modelManagement().cancelDownload(new JSONObject().put("modelId", model.modelId).toString());
                } catch (JSONException | RuntimeException ignored) {
                }
                post(synthetic("download_done").put("modelId", model.modelId).put("ok", false).put("reason", "stopped"));
                return false;
            }
            TaiDownloadHub.Snapshot snapshot = null;
            for (TaiDownloadHub.Snapshot item : hub.snapshot()) {
                if (item.modelId.equals(model.modelId)) snapshot = item;
            }
            if (snapshot == null) {
                // No record any more: installed (the record was folded in) or gone.
                boolean installed = new TaiModelStore(app).getInstalledUserModels().containsKey(model.modelId);
                post(synthetic("download_done").put("modelId", model.modelId).put("ok", installed)
                    .put("reason", installed ? JSONObject.NULL : "download disappeared"));
                return installed;
            }
            if (TaiModelStore.STATE_INSTALLED.equals(snapshot.status)) {
                post(synthetic("download_done").put("modelId", model.modelId).put("ok", true));
                return true;
            }
            if (TaiModelStore.STATE_FAILED.equals(snapshot.status) || TaiModelStore.STATE_CANCELLED.equals(snapshot.status)
                || TaiModelStore.STATE_UNAVAILABLE.equals(snapshot.status)) {
                String reason = snapshot.error == null || snapshot.error.isEmpty() ? snapshot.status : snapshot.error;
                post(synthetic("download_done").put("modelId", model.modelId).put("ok", false).put("reason", reason));
                return false;
            }
            post(synthetic("download_progress").put("modelId", model.modelId)
                .put("bytesRead", snapshot.bytesRead).put("totalBytes", snapshot.totalBytes));
            try {
                Thread.sleep(DOWNLOAD_POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    private void bench(@NonNull Context app, @NonNull TaiManager manager, @NonNull Plan plan, @NonNull List<String> modelIds) {
        JSONObject body = new JSONObject();
        try {
            JSONArray models = new JSONArray();
            for (String id : modelIds) models.put(new JSONObject().put("model", id));
            body.put("models", models);
            body.put("preset", plan.presetId);
            body.put("compare", plan.compare);
        } catch (JSONException e) {
            post(synthetic("error").put("code", "bad_request").put("message", e.getMessage() == null ? "bad request" : e.getMessage()));
            return;
        }
        try {
            manager.benchHost().benchRun(body.toString(), new TaiManager.OpenAiStreamSink() {
                private boolean first = true;

                @Override
                public void onEvent(@NonNull JSONObject event) {
                    // The harness exists from its first event: a hold taken before then reaches it now.
                    if (first) {
                        first = false;
                        if (heldWanted) sendHold(app);
                    }
                    post(event);
                    if ("entry_done".equals(event.optString("event", ""))) postLeaderboard(manager);
                }

                @Override
                public void onDone() {
                }
            });
        } catch (IOException | JSONException | RuntimeException e) {
            String message = e.getMessage() == null || e.getMessage().isEmpty() ? e.getClass().getSimpleName() : e.getMessage();
            post(synthetic("error").put("code", "benchmark_failed").put("message", message));
        }
    }

    /** The leaderboard after an entry landed, reduced to what the state needs: key, rank, decode speed. */
    private void postLeaderboard(@NonNull TaiManager manager) {
        try {
            JSONObject board = manager.benchHost().benchmarks().optJSONObject("leaderboard");
            JSONArray ranked = board == null ? null : board.optJSONArray("ranked");
            if (ranked == null) return;
            JSONArray slim = new JSONArray();
            for (int i = 0; i < ranked.length(); i++) {
                JSONObject row = ranked.optJSONObject(i);
                if (row == null) continue;
                slim.put(new JSONObject().put("key", row.optString("key", "")).put("rank", row.optInt("rank", i + 1))
                    .put("decodeTps", row.optDouble("decodeTps", 0.0)));
            }
            post(synthetic("leaderboard").put("ranked", slim));
        } catch (JSONException | RuntimeException ignored) {
        }
    }

    // ---- conditions --------------------------------------------------------------------------

    private void startSampling(@NonNull Context app) {
        stopSampling();
        TaiDeviceConditions reader = new TaiDeviceConditions(app);
        sampling = sampler.scheduleAtFixedRate(() -> {
            try {
                TaiBenchGuardRules.Snapshot snapshot = reader.snapshot();
                Ev event = synthetic("conditions")
                    .put("batteryPercent", snapshot.batteryPercent)
                    .put("charging", snapshot.charging)
                    .put("thermalStatus", orNull(TaiBenchGuardRules.thermalStatusName(snapshot.thermalStatus)))
                    .put("headroom", Float.isNaN(snapshot.headroom) ? JSONObject.NULL : (double) snapshot.headroom)
                    .put("freeRamBytes", freeRamBytes(app));
                post(event);
            } catch (RuntimeException ignored) {
            }
        }, 0L, CONDITIONS_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    private void stopSampling() {
        ScheduledFuture<?> future = sampling;
        sampling = null;
        if (future != null) future.cancel(false);
    }

    static long freeRamBytes(@NonNull Context context) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return -1L;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            return info.availMem;
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    // ---- plumbing -------------------------------------------------------------------------------

    /** The session's own events, shaped like the harness's: a builder whose {@code put} never throws. */
    private static final class Ev {
        @NonNull final JSONObject json = new JSONObject();

        Ev(@NonNull String name) {
            put("event", name);
            put("at", System.currentTimeMillis());
        }

        @NonNull
        Ev put(@NonNull String name, @Nullable Object value) {
            try {
                json.put(name, value == null ? JSONObject.NULL : value);
            } catch (JSONException ignored) {
            }
            return this;
        }
    }

    @NonNull
    private static Ev synthetic(@NonNull String name) {
        return new Ev(name);
    }

    private void post(@NonNull Ev event) {
        post(event.json);
    }

    @NonNull
    private static Object orNull(@Nullable String value) {
        return value == null ? JSONObject.NULL : value;
    }

    private void post(@NonNull JSONObject event) {
        handler.post(() -> {
            state.apply(event);
            endPause();
            notifyListeners();
        });
    }

    /** A run that ended while it waited for Continue: nothing waits any more. */
    @MainThread
    private void endPause() {
        Context context = appContext;
        if (!paused || !state.finished()) return;
        paused = false;
        heldWanted = false;
        if (context != null) TaiBenchNotice.cancel(context);
    }

    @MainThread
    private void notifyListeners() {
        for (Listener listener : listeners) listener.onBenchStateChanged(state);
    }
}
