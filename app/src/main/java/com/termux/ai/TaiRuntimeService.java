package com.termux.ai;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.PowerManager;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.app.NotificationCompat;

import com.termux.R;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class TaiRuntimeService extends Service {
    private static final String CHANNEL_ID = "termux_ai_runtime";
    private static final int NOTIFICATION_ID = 24110;
    /** Every pressure, idle and exit action logs under this tag: {@code adb logcat -s TaiMemory}. */
    static final String LOG_TAG = "TaiMemory";
    /**
     * Sent to the last client that spoke to this service when the process holds nothing but its
     * baseline (see {@link #checkIdleExit}): the client unbinds, the service is destroyed and the
     * process exits. No payload. The service's own request to its client, not a request/response
     * code, which is why it lives here and not in {@link TaiRuntimeIpc}.
     */
    static final int MSG_IDLE_EXIT = 5;
    private static final long MIB = 1024L * 1024L;
    /** Bumped on every create and destroy of the service in this process; a pending orphan exit holds the value it saw. */
    private static final AtomicInteger lifecycle = new AtomicInteger();

    /**
     * The serial lane for native work: chat and completion generations with their ids and
     * priorities (ADR 0027 §4), and loads, keep warm, embeddings, tokenize, preflight and the
     * benchmarks as plain jobs at normal priority, all one at a time in the order they came. It is
     * the runtime-process TaiManager's own queue ({@link TaiManager#runtimeQueue}), so a direct
     * in-process generation is ordered against it too; it lives with the process, not the service.
     */
    @NonNull
    private GenerationQueue lane() {
        return TaiManager.getRuntimeProcessInstance(this).runtimeQueue();
    }
    private final ExecutorService controlExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-control");
        thread.setDaemon(true);
        return thread;
    });
    /**
     * Speech-to-text has a lane of its own: on the serial executor a transcription would queue
     * behind a chat generation, which is exactly the "talk to an agent while it answers" case.
     * One thread, so transcriptions still run one at a time and the Whisper runtime's monitor is
     * never contended by two requests.
     */
    private final ExecutorService sttExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-stt");
        thread.setDaemon(true);
        return thread;
    });
    /**
     * Speech output has a lane of its own too: speaking lasts as long as the text takes to say, and
     * neither a chat generation nor a transcription should wait for it, nor it for them. One
     * thread, so utterances play one after another rather than over each other.
     */
    private final ExecutorService ttsExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-tts");
        thread.setDaemon(true);
        return thread;
    });
    /** Speech-output requests running now; the service stays in the foreground while one plays. */
    private final AtomicInteger ttsInFlight = new AtomicInteger();
    /**
     * Image generation has its own lane: a run lasts from seconds to minutes and holds the GPU, and
     * neither a chat turn nor a transcription should wait for it, nor it for them. One thread, so
     * images are made one at a time (the runtime also refuses a second with image_generation_active).
     */
    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-image");
        thread.setDaemon(true);
        return thread;
    });
    /** Image generations running now; the service stays in the foreground while one runs. */
    private final AtomicInteger imageInFlight = new AtomicInteger();
    /** The depth maker has a lane of its own: one thread, so photos are made one at a time and nothing else waits. */
    private final ExecutorService depthExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-depth");
        thread.setDaemon(true);
        return thread;
    });
    /** Depth runs going now; the service stays in the foreground while one runs. */
    private final AtomicInteger depthInFlight = new AtomicInteger();
    /**
     * Carries out what the watch decides. Evictions take the router's load lock, so a load in
     * progress holds them up; that must stall neither the watch tick (which also publishes
     * presence) nor the cancel/unload lane, hence a lane of their own. One action is queued at a
     * time ({@link #pressureActionQueued}); the next tick decides again from fresh numbers.
     */
    private final ExecutorService pressureExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runtime-pressure");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean pressureActionQueued = new AtomicBoolean();
    /** A {@link TaiRuntimeIpc#OP_BENCH_RUN} is on the serial lane; see {@link #isRefusedDuringBench}. */
    private final AtomicBoolean benchRunning = new AtomicBoolean();
    /**
     * Held for a bench run so the CPU keeps running with the screen off; the timeout is a ceiling
     * for a run that never reaches its {@code finally}, not a run length.
     */
    static final long BENCH_WAKE_LOCK_CEILING_MS = 4 * 60 * 60_000L;
    @Nullable private PowerManager.WakeLock benchWakeLock;
    private final Messenger messenger = new Messenger(new IncomingHandler());
    private volatile boolean foreground;
    private final ScheduledExecutorService watchScheduler =
        Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "tai-runtime-watch");
            thread.setDaemon(true);
            return thread;
        });
    @Nullable private ScheduledFuture<?> watch;
    /** Bumped on every start and stop, so a tick that outlives its watch does not schedule another. */
    private int watchEpoch;
    /** When the watch last did its slow work (publish, idle checks); the pressure read runs on every tick. */
    private long lastSlowTickMs;
    /**
     * The deadline armed for a momentary load: the runtime itself unloads that model when it
     * passes, whether or not the caller is still waiting (review T3). Guarded by {@code this}.
     */
    @Nullable private ScheduledFuture<?> momentaryDeadline;
    @Nullable private String momentaryModelId;
    @Nullable private ScheduledFuture<?> idleExitCheck;
    /** Whether the watch has published the runtime's idle state since chat last went quiet. */
    private volatile boolean publishedIdle;

    /** Requests being served right now, status reads included; an idle exit waits for zero. */
    private final AtomicInteger inFlight = new AtomicInteger();
    /** When the last request that was not a status read finished; status reads keep nothing alive. */
    private volatile long lastActivityMs;
    /** When the watch last saw the registry go down to the RUNTIME baseline; 0 while models are resident. */
    private volatile long modelsGoneAtMs;
    /** The reply Messenger of the most recent request: the one client an idle-exit notice can reach. */
    @Nullable private volatile Messenger lastClient;
    /** Set between an idle-exit notice and the next request; {@link #onDestroy} exits only on this path. */
    private volatile boolean idleExitAnnounced;

    @Override
    public void onCreate() {
        super.onCreate();
        lifecycle.incrementAndGet();
        // Before any MNN or LiteRT library loads in this process: MNN prints prompts at DEBUG.
        TaiNativeLog.silenceDebugOnce();
        // Self-heal for builds where the category sort posted under this same id: its last frame
        // could outlive both services and sit in the shade forever, ongoing and unswipeable. This
        // id is ours, and nothing of ours is posted under it until ensureForeground() runs.
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
        startGpuProbe();
    }

    /** How long the lane waits for the start-up GPU probe before native work goes ahead anyway. */
    static final long GPU_PROBE_LANE_WAIT_MS = 3_000L;

    /**
     * The GPU probe, once per app build (later starts read its cache file): here and never in the
     * launcher's process, so a driver that crashes takes down only this one. It runs on a thread of
     * its own; the lane holds native work back until it is done (or {@link #GPU_PROBE_LANE_WAIT_MS}
     * has passed, should a driver hang), so the first load does not meet the drivers mid-probe and
     * sees the probed GPU path.
     */
    private void startGpuProbe() {
        CountDownLatch probed = new CountDownLatch(1);
        TaiPlatformCaps.probeAsync(this, probed::countDown);
        try {
            lane().submitTask(() -> {
                try {
                    probed.await(GPU_PROBE_LANE_WAIT_MS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "could not hold the lane for the GPU probe: " + message(e));
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        ensureChannel();
        return messenger.getBinder();
    }

    @Override
    public void onDestroy() {
        // The process is going away with a model still resident only when it was killed; publishing
        // the last known state keeps the UI glyph from counting down against a runtime that is gone.
        stopRuntimeWatch();
        clearMomentaryDeadline();
        cancelIdleExitCheck();
        releaseBenchWakeLock();
        watchScheduler.shutdownNow();
        // The lane outlives the service (it is the process's); what still waits on it was asked for
        // through this service and must not run after it. The running job is left as it was.
        try {
            lane().cancelWaiting();
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "could not clear the lane on destroy: " + message(e));
        }
        controlExecutor.shutdownNow();
        sttExecutor.shutdownNow();
        ttsExecutor.shutdownNow();
        imageExecutor.shutdownNow();
        depthExecutor.shutdownNow();
        pressureExecutor.shutdownNow();
        super.onDestroy();
        exitAfterLastUnbindIfIdle(lifecycle.incrementAndGet());
        if (idleExitAnnounced) {
            // The client unbound on the notice, so nothing binds this process any more and Android
            // would keep it around as an empty cached process, baseline and all, until it needed the
            // memory. A destroyed service in a process of its own has nothing left to do; exiting
            // here returns the LiteRT-LM / driver baseline now. A death after the bindings are gone
            // is not a crash and starts nothing. Any other destroy leaves the process to Android, so
            // a client that comes back finds a model that survived it.
            Log.i(LOG_TAG, "idle exit: unbound, process exiting");
            Process.killProcess(Process.myPid());
        }
    }

    private final class IncomingHandler extends Handler {
        IncomingHandler() {
            super(Looper.getMainLooper());
        }

        @Override
        public void handleMessage(@NonNull Message message) {
            if (message.what != TaiRuntimeIpc.MSG_REQUEST || message.replyTo == null) {
                super.handleMessage(message);
                return;
            }
            Bundle data = message.getData();
            String requestId = data.getString(TaiRuntimeIpc.KEY_REQUEST_ID, "");
            String operation = data.getString(TaiRuntimeIpc.KEY_OPERATION, "");
            String body = data.getString(TaiRuntimeIpc.KEY_BODY, null);
            String bodyFile = data.getString(TaiRuntimeIpc.KEY_BODY_FILE, null);
            Messenger replyTo = message.replyTo;
            if (TaiRuntimeIpc.OP_GPU_PROBE.equals(operation)) {
                // From a one-off client that lets go right after: it is not the client an idle-exit
                // notice should reach, nor use of the runtime. It waits for the start-up probe, so
                // neither the main thread nor any lane is held by it.
                inFlight.incrementAndGet();
                Thread thread = new Thread(() -> runRequest(replyTo, requestId, operation, body, bodyFile), "tai-gpu-probe-reply");
                thread.setDaemon(true);
                thread.start();
                return;
            }
            // A request means the client kept the binding; whatever exit was announced is off.
            lastClient = replyTo;
            idleExitAnnounced = false;
            inFlight.incrementAndGet();
            if (TaiRuntimeIpc.OP_STATUS.equals(operation) || TaiRuntimeIpc.OP_RUNTIME_STATUS.equals(operation)) {
                runRequest(replyTo, requestId, operation, body, bodyFile);
                return;
            }
            if (benchRunning.get() && isRefusedDuringBench(operation)) {
                // Answered here rather than queued: the bench holds the serial lane for minutes,
                // and a chat request left waiting behind it would only time out on the client.
                sendResponse(replyTo, requestId, error(409, "benchmark_running",
                    "A benchmark is running; wait for it to finish or stop it with tai cancel."));
                TaiIpcText.delete(bodyFile);
                inFlight.decrementAndGet();
                return;
            }
            if (TaiRuntimeIpc.OP_CANCEL.equals(operation) && data.containsKey(TaiRuntimeIpc.KEY_GENERATION_ID)) {
                // One generation by id; a cancel without an id is the cancel-all below.
                String generationId = data.getString(TaiRuntimeIpc.KEY_GENERATION_ID, "");
                controlExecutor.execute(() -> runCancelById(replyTo, requestId, generationId, bodyFile));
                return;
            }
            if (isConcurrentControlOperation(operation)) {
                // Generation occupies the serial native-work lane. Control operations need an
                // independent lane so they can signal it instead of queuing behind it.
                controlExecutor.execute(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
                return;
            }
            if (isSttOperation(operation)) {
                sttExecutor.execute(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
                return;
            }
            if (isTtsOperation(operation)) {
                ttsExecutor.execute(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
                return;
            }
            if (isImageOperation(operation)) {
                imageExecutor.execute(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
                return;
            }
            if (isDepthOperation(operation)) {
                depthExecutor.execute(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
                return;
            }
            // Raised as the bench is queued, so everything already ahead of it on the serial lane
            // is still served and everything after it is refused at once rather than left to wait.
            if (TaiRuntimeIpc.OP_BENCH_RUN.equals(operation)) benchRunning.set(true);
            if (isGenerationOperation(operation)) {
                // A client that sends no id still gets one, so the queue can name it.
                String generationId = data.getString(TaiRuntimeIpc.KEY_GENERATION_ID, requestId);
                TaiRuntimeLink.Priority priority = TaiRuntimeLink.Priority.fromWire(data.getString(TaiRuntimeIpc.KEY_PRIORITY));
                lane().submit(generationId, priority, new GenerationQueue.Job() {
                    @Override
                    public void run() {
                        runRequest(replyTo, requestId, operation, body, bodyFile);
                    }

                    @Override
                    public void onWaiting() {
                        sendGenerationState(replyTo, requestId, TaiRuntimeIpc.STATE_WAITING);
                    }

                    @Override
                    public void onStarted() {
                        sendGenerationState(replyTo, requestId, TaiRuntimeIpc.STATE_STARTED);
                    }

                    @Override
                    public void onCancelled() {
                        finishCancelledWhileWaiting(replyTo, requestId, operation, bodyFile);
                    }
                });
                return;
            }
            lane().submitTask(() -> runRequest(replyTo, requestId, operation, body, bodyFile));
        }
    }

    /** Chat and completion: the operations that go through the lane with an id and a priority. */
    static boolean isGenerationOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_OPENAI_CHAT.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation);
    }

    /**
     * A cancel by id: a waiting generation leaves the lane (it answers its own client with
     * {@code generation_cancelled}), the running one is stopped, any other id is left alone.
     */
    private void runCancelById(@NonNull Messenger replyTo, @NonNull String requestId, @NonNull String generationId,
                               @Nullable String bodyFile) {
        try {
            GenerationQueue.CancelOutcome outcome = lane().cancel(generationId);
            JSONObject result = new JSONObject();
            result.put("ok", true);
            result.put("id", generationId);
            result.put("cancelled", outcome != GenerationQueue.CancelOutcome.NONE);
            result.put("was", outcome == GenerationQueue.CancelOutcome.REMOVED_WAITING ? "waiting"
                : outcome == GenerationQueue.CancelOutcome.STOPPED_RUNNING ? "running" : "none");
            sendResponse(replyTo, requestId, result);
        } catch (Throwable throwable) {
            sendResponse(replyTo, requestId, error(500, "tai_runtime_service_error", message(throwable)));
        } finally {
            TaiIpcText.delete(bodyFile);
            inFlight.decrementAndGet();
        }
    }

    /**
     * Ends a generation that was cancelled before its turn, as {@link #runRequest} would have ended
     * it: the client hears {@code generation_cancelled} the way the chat routes report their own
     * errors (an OpenAI error event and a done for a stream, an OpenAI error reply otherwise).
     */
    private void finishCancelledWhileWaiting(@NonNull Messenger replyTo, @NonNull String requestId,
                                             @NonNull String operation, @Nullable String bodyFile) {
        try {
            JSONObject error = InProcessTaiRuntimeLink.cancelledWhileWaiting();
            if (TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
                || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation)) {
                sendStreamEvent(replyTo, requestId, error);
                sendStreamDone(replyTo, requestId);
            } else {
                sendResponse(replyTo, requestId, error);
            }
        } catch (IOException ignored) {
            // The client is gone; nothing is waiting for the answer.
        } finally {
            TaiIpcText.delete(bodyFile);
            lastActivityMs = System.currentTimeMillis();
            inFlight.decrementAndGet();
            updateForegroundAfterOperation();
        }
    }

    static boolean isConcurrentControlOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_CANCEL.equals(operation) || TaiRuntimeIpc.OP_UNLOAD_MODEL.equals(operation)
            || TaiRuntimeIpc.OP_UNLOAD_CHAT_MODEL.equals(operation)
            || TaiRuntimeIpc.OP_UNLOAD_EMBEDDER.equals(operation)
            || TaiRuntimeIpc.OP_TTS_STOP.equals(operation) || TaiRuntimeIpc.OP_IMAGE_CANCEL.equals(operation)
            || TaiRuntimeIpc.OP_DEPTH_CANCEL.equals(operation) || TaiRuntimeIpc.OP_SUBJECT_CANCEL.equals(operation)
            || TaiRuntimeIpc.OP_SUBJECT_TAP_END.equals(operation)
            || TaiRuntimeIpc.OP_TTS_PAUSE.equals(operation) || TaiRuntimeIpc.OP_TTS_RESUME.equals(operation)
            || TaiRuntimeIpc.OP_TTS_STATE.equals(operation)
            || TaiRuntimeIpc.OP_BENCH_SKIP_WAIT.equals(operation)
            || TaiRuntimeIpc.OP_BENCH_HOLD.equals(operation);
    }

    /**
     * The busy rule for a running bench: everything that would load, generate or embed on the chat
     * lane is refused with {@code benchmark_running}, a second bench included. Status reads pass;
     * cancel and unload pass on the control lane and end the bench ({@link TaiManager#cancelRuntime},
     * {@link TaiManager#unloadModel} stop the harness first); preflight only reads; speech in and
     * out have lanes and models of their own and are left to the user, who can hear them. Image
     * generation is refused: it holds the GPU and gigabytes of memory, which a measurement must not share.
     */
    static boolean isRefusedDuringBench(@NonNull String operation) {
        return TaiRuntimeIpc.OP_LOAD_MODEL.equals(operation)
            || TaiRuntimeIpc.OP_KEEP_WARM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_EMBEDDINGS.equals(operation)
            || TaiRuntimeIpc.OP_TOKENIZE.equals(operation)
            || TaiRuntimeIpc.OP_BENCHMARK.equals(operation)
            || TaiRuntimeIpc.OP_BENCH_RUN.equals(operation)
            || TaiRuntimeIpc.OP_IMAGE_GENERATE.equals(operation);
    }

    /** The depth maker runs on {@link #depthExecutor}; its cancel is a control operation, not one of these. */
    static boolean isDepthOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_DEPTH_MAKE.equals(operation) || TaiRuntimeIpc.OP_SUBJECT_MAKE.equals(operation)
            || TaiRuntimeIpc.OP_SUBJECT_TAP.equals(operation);
    }

    /** Image generation runs on {@link #imageExecutor}; its cancel is a control operation, not one of these. */
    static boolean isImageOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_IMAGE_GENERATE.equals(operation);
    }

    /** Speech output runs on {@link #ttsExecutor}; its stop is a control operation, not one of these. */
    static boolean isTtsOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_TTS_SPEAK.equals(operation) || TaiRuntimeIpc.OP_TTS_SYNTHESIZE.equals(operation)
            || TaiRuntimeIpc.OP_TTS_WARM.equals(operation);
    }

    /** Speech-to-text runs on {@link #sttExecutor}, never behind a generation on the serial lane. */
    static boolean isSttOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_TRANSCRIBE.equals(operation) || TaiRuntimeIpc.OP_STT_WARM.equals(operation);
    }

    /** Status reads report; they do not count as the client using the runtime. */
    static boolean isStatusOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_STATUS.equals(operation) || TaiRuntimeIpc.OP_RUNTIME_STATUS.equals(operation);
    }

    private void runRequest(
        @NonNull Messenger replyTo,
        @NonNull String requestId,
        @NonNull String operation,
        @Nullable String body,
        @Nullable String bodyFile
    ) {
        boolean speech = isTtsOperation(operation);
        boolean image = isImageOperation(operation);
        boolean depth = isDepthOperation(operation);
        boolean bench = TaiRuntimeIpc.OP_BENCH_RUN.equals(operation);
        if (speech) ttsInFlight.incrementAndGet();
        if (image) imageInFlight.incrementAndGet();
        if (depth) depthInFlight.incrementAndGet();
        try {
            String payload = body != null ? body : TaiIpcText.read(bodyFile);
            // The deadline runs from here, the start of the load, not from the caller's request.
            trackMomentaryLoad(operation, payload);
            if (TaiRuntimeIpc.OP_UNLOAD_MODEL.equals(operation)) clearMomentaryDeadline();
            if (bench) acquireBenchWakeLock();
            if (isForegroundOperation(operation)) {
                // Before the work, so a first load is watched too: nothing else starts the watch until it ends.
                startRuntimeWatch();
                ensureForeground(speech ? R.string.tai_runtime_notice_speaking
                    : image ? R.string.tai_runtime_notice_image
                    : depth ? R.string.tai_runtime_notice_depth
                    : bench ? R.string.tai_runtime_notice_bench : R.string.tai_runtime_notice_preparing);
            }
            if (TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
                || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation)
                || TaiRuntimeIpc.OP_TTS_SYNTHESIZE.equals(operation)
                || TaiRuntimeIpc.OP_IMAGE_GENERATE.equals(operation)
                || isDepthOperation(operation)
                || bench) {
                runStreamRequest(replyTo, requestId, operation, payload);
                return;
            }
            JSONObject result = runJsonRequest(operation, payload);
            sendResponse(replyTo, requestId, result);
        } catch (Throwable throwable) {
            sendResponse(replyTo, requestId, error(500, "tai_runtime_service_error", message(throwable)));
        } finally {
            if (bench) {
                releaseBenchWakeLock();
                benchRunning.set(false);
            }
            if (speech) ttsInFlight.decrementAndGet();
            if (image) imageInFlight.decrementAndGet();
            if (depth) depthInFlight.decrementAndGet();
            TaiIpcText.delete(bodyFile);
            // The GPU probe request is work: a process that only ever ran it has nothing else to
            // wait for, and leaves under the same idle rule (see onDestroy).
            if (!isStatusOperation(operation)) lastActivityMs = System.currentTimeMillis();
            inFlight.decrementAndGet();
            updateForegroundAfterOperation();
        }
    }

    private synchronized void acquireBenchWakeLock() {
        releaseBenchWakeLock();
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power == null) return;
            PowerManager.WakeLock lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "termux:tai-bench");
            lock.setReferenceCounted(false);
            lock.acquire(BENCH_WAKE_LOCK_CEILING_MS);
            benchWakeLock = lock;
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "Could not hold a wake lock for the benchmark", e);
        }
    }

    private synchronized void releaseBenchWakeLock() {
        PowerManager.WakeLock lock = benchWakeLock;
        benchWakeLock = null;
        try {
            if (lock != null && lock.isHeld()) lock.release();
        } catch (RuntimeException ignored) {
        }
    }

    @NonNull
    private JSONObject runJsonRequest(@NonNull String operation, @NonNull String body) throws JSONException {
        TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
        switch (operation) {
            case TaiRuntimeIpc.OP_STATUS:
                return manager.status();
            case TaiRuntimeIpc.OP_RUNTIME_STATUS:
                return manager.runtimeStatus();
            case TaiRuntimeIpc.OP_LOAD_MODEL:
                return manager.loadModel(body);
            case TaiRuntimeIpc.OP_UNLOAD_MODEL:
                return manager.unloadModel();
            case TaiRuntimeIpc.OP_UNLOAD_CHAT_MODEL:
                return manager.unloadChatModel(new JSONObject(body.trim().isEmpty() ? "{}" : body).optString("model", ""));
            case TaiRuntimeIpc.OP_UNLOAD_EMBEDDER:
                return manager.unloadEmbedder();
            case TaiRuntimeIpc.OP_KEEP_WARM:
                return manager.keepWarmRuntime(body);
            case TaiRuntimeIpc.OP_CANCEL:
                return manager.cancelRuntime();
            case TaiRuntimeIpc.OP_BENCH_SKIP_WAIT:
                return manager.benchHost().skipBenchCooldown();
            case TaiRuntimeIpc.OP_BENCH_HOLD:
                return manager.benchHost().holdBench(body);
            case TaiRuntimeIpc.OP_OPENAI_CHAT:
                return manager.runtimeHost().generateHere(TaiRuntimeLink.Kind.CHAT, body);
            case TaiRuntimeIpc.OP_OPENAI_COMPLETION:
                return manager.runtimeHost().generateHere(TaiRuntimeLink.Kind.COMPLETION, body);
            case TaiRuntimeIpc.OP_EMBEDDINGS:
                return manager.embeddings(body);
            case TaiRuntimeIpc.OP_TOKENIZE:
                return manager.tokenize(body);
            case TaiRuntimeIpc.OP_PREFLIGHT:
                return manager.preflight(body);
            case TaiRuntimeIpc.OP_BENCHMARK:
                return manager.benchHost().benchmark(body);
            case TaiRuntimeIpc.OP_TRANSCRIBE:
                return manager.speech().transcribe(body);
            case TaiRuntimeIpc.OP_STT_WARM:
                return manager.speech().sttWarm(body);
            case TaiRuntimeIpc.OP_TTS_SPEAK:
                return manager.speech().speak(body);
            case TaiRuntimeIpc.OP_TTS_WARM:
                return manager.speech().ttsWarm(body);
            case TaiRuntimeIpc.OP_TTS_STOP:
                return manager.speech().stopSpeaking();
            case TaiRuntimeIpc.OP_TTS_PAUSE:
                return manager.speech().pauseSpeaking();
            case TaiRuntimeIpc.OP_TTS_RESUME:
                return manager.speech().resumeSpeaking();
            case TaiRuntimeIpc.OP_TTS_STATE:
                return manager.speech().speechState();
            case TaiRuntimeIpc.OP_IMAGE_CANCEL:
                return manager.images().cancelImage();
            case TaiRuntimeIpc.OP_DEPTH_CANCEL:
                return manager.depth().cancel();
            case TaiRuntimeIpc.OP_SUBJECT_CANCEL:
                return manager.subject().cancel();
            case TaiRuntimeIpc.OP_SUBJECT_TAP_END:
                return manager.subject().endTaps();
            case TaiRuntimeIpc.OP_GPU_PROBE:
                return TaiPlatformCaps.probeReply(TaiPlatformCaps.probe(this));
            default:
                return error(400, "bad_runtime_operation", "Unknown On-device AI runtime operation: " + operation);
        }
    }

    private void runStreamRequest(
        @NonNull Messenger replyTo,
        @NonNull String requestId,
        @NonNull String operation,
        @NonNull String body
    ) throws JSONException, IOException {
        TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
        TaiManager.OpenAiStreamSink sink = new TaiManager.OpenAiStreamSink() {
            @Override
            public void onEvent(@NonNull JSONObject event) throws IOException {
                sendStreamEvent(replyTo, requestId, event);
            }

            @Override
            public void onDone() throws IOException {
                sendStreamDone(replyTo, requestId);
            }
        };
        if (TaiRuntimeIpc.OP_TTS_SYNTHESIZE.equals(operation)) {
            manager.speech().synthesizeSpeechToEvents(body, sink);
        } else if (TaiRuntimeIpc.OP_IMAGE_GENERATE.equals(operation)) {
            manager.images().generateImageToEvents(body, sink);
        } else if (TaiRuntimeIpc.OP_DEPTH_MAKE.equals(operation)) {
            manager.depth().makeToEvents(body, sink);
        } else if (TaiRuntimeIpc.OP_SUBJECT_MAKE.equals(operation)) {
            manager.subject().makeToEvents(body, sink);
        } else if (TaiRuntimeIpc.OP_SUBJECT_TAP.equals(operation)) {
            manager.subject().tapToEvents(body, sink);
        } else if (TaiRuntimeIpc.OP_BENCH_RUN.equals(operation)) {
            manager.benchHost().benchRun(body, sink);
        } else if (TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)) {
            manager.runtimeHost().streamHere(TaiRuntimeLink.Kind.CHAT, body, sink);
        } else {
            manager.runtimeHost().streamHere(TaiRuntimeLink.Kind.COMPLETION, body, sink);
        }
    }

    static boolean isForegroundOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_LOAD_MODEL.equals(operation)
            || TaiRuntimeIpc.OP_KEEP_WARM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_BENCHMARK.equals(operation)
            || TaiRuntimeIpc.OP_BENCH_RUN.equals(operation)
            // Not only for keep-alive: as a plain bound service this process sits in the OEM's
            // little-core cpuset (pong: nt_foreground = CPUs 0-3), which made Whisper 2.5-3x slower.
            || TaiRuntimeIpc.OP_TRANSCRIBE.equals(operation)
            || TaiRuntimeIpc.OP_STT_WARM.equals(operation)
            // Speech output for the same cpuset reason, and so playback is not cut off when the
            // launcher goes to the background mid-sentence.
            || isTtsOperation(operation)
            // Image generation holds the GPU for seconds to minutes; it must not be cut off when
            // the launcher goes to the background, nor run in the little-core cpuset.
            || isImageOperation(operation)
            // A few seconds of CPU; the little-core cpuset would triple them, and leaving the
            // launcher must not cut the run off.
            || isDepthOperation(operation);
    }

    /** A chat model is held, coming up, warm or generating: the foreground and presence cases. */
    private static boolean chatActive(@NonNull TaiRuntimeState state) {
        return state.loaded || state.activeGeneration || "loading".equals(state.state) || "idle-warm".equals(state.state);
    }

    /** Whether any model — chat, embedding, STT — is in the registry; the RUNTIME baseline alone is not. */
    private static boolean modelsResident() {
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        return router != null && router.residency().hasModels();
    }

    private void updateForegroundAfterOperation() {
        try {
            TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
            TaiRuntimeState state = manager.getRuntimeState();
            TaiRuntimePresence.publish(this, state, manager.residentChatBytes());
            boolean chat = chatActive(state);
            if (ttsInFlight.get() > 0) {
                // Speaking: stay in the foreground whatever else finished just now.
                ensureForeground(chat ? noticeOf(state) : R.string.tai_runtime_notice_speaking);
            } else if (imageInFlight.get() > 0) {
                ensureForeground(chat ? noticeOf(state) : R.string.tai_runtime_notice_image);
            } else if (depthInFlight.get() > 0) {
                ensureForeground(chat ? noticeOf(state) : R.string.tai_runtime_notice_depth);
            } else if (chat) {
                ensureForeground(noticeOf(state));
            } else if (foreground) {
                stopForeground(true);
                foreground = false;
            }
            // The watch runs for any resident, not only chat: an embedding interpreter left behind
            // by /v1/embeddings has an idle timer and a place in the pressure tiers too.
            if (chat || modelsResident()) startRuntimeWatch();
            else noteModelsGone();
        } catch (Exception ignored) {
        }
    }

    /**
     * The runtime's tick while anything is resident. It publishes the runtime state for the UI
     * glyph (the idle unload fires on a backend's own scheduler, with no operation to hang a publish
     * off — without this the glyph would keep counting down past a model that is already gone),
     * reads the phone's memory and applies the pressure tier it is in, and closes residents
     * that have sat idle past their kind's limit. Decisions are {@link TaiPressureWatch}'s; the
     * tick holds no lock — the registry is read lock-free and the actions go to
     * {@link #pressureExecutor}. The pressure read runs every {@link TaiPressureWatch#POLL_BUSY_MS}
     * while a model loads, waits for its first token or generates, and every
     * {@link TaiPressureWatch#POLL_IDLE_MS} otherwise; the publish and idle checks always keep the
     * slow beat. It stops itself once no model is resident and no request is in flight
     * (a load still in its preflight shows as neither held nor loading), and arms the idle exit.
     */
    private synchronized void startRuntimeWatch() {
        if (watch != null && !watch.isCancelled()) return;
        modelsGoneAtMs = 0L;
        // The first look comes soon: the watch is usually started at the edge of a load, and the tick
        // after it sets its own pace.
        scheduleWatchTick(++watchEpoch, TaiPressureWatch.POLL_BUSY_MS);
    }

    private synchronized void scheduleWatchTick(int epoch, long delayMs) {
        watch = watchScheduler.schedule(() -> watchTick(epoch), delayMs, TimeUnit.MILLISECONDS);
    }

    private void watchTick(int epoch) {
        boolean busy = TaiLoadMeter.anyActive();
        try {
            TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
            TaiRuntimeState state = manager.getRuntimeState();
            boolean chat = chatActive(state);
            busy = busy || state.activeGeneration;
            long now = SystemClock.elapsedRealtime();
            boolean slow = now - lastSlowTickMs >= TaiPressureWatch.POLL_IDLE_MS;
            if (slow) {
                lastSlowTickMs = now;
                // Every slow tick while chat is held (the countdown), once more when it goes quiet,
                // and not at all for an embedding-only residency — the glyph does not show those.
                if (chat || !publishedIdle) TaiRuntimePresence.publish(this, state, manager.residentChatBytes());
                publishedIdle = !chat;
            }
            MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
            List<TaiResidency.Entry> residents = router == null
                ? Collections.<TaiResidency.Entry>emptyList() : router.residency().snapshot();
            boolean holding = chat || TaiLoadMeter.nativeInitRunning()
                || (router != null && router.residency().hasModels());
            if (!holding && inFlight.get() == 0) {
                stopRuntimeWatch();
                noteModelsGone();
                return;
            }
            modelsGoneAtMs = 0L;
            evaluatePressure(residents, holding);
            if (slow) evaluateIdle(residents);
        } catch (Exception ignored) {
        }
        synchronized (this) {
            if (epoch != watchEpoch || watch == null) return;
            scheduleWatchTick(epoch, TaiPressureWatch.pollIntervalMs(busy));
        }
    }

    private synchronized void stopRuntimeWatch() {
        watchEpoch++;
        if (watch == null) return;
        watch.cancel(false);
        watch = null;
    }

    /** One {@code MemoryInfo} reading, or {@code null} when the activity manager is not there. */
    @Nullable
    private ActivityManager.MemoryInfo memoryInfo() {
        ActivityManager activityManager = getSystemService(ActivityManager.class);
        if (activityManager == null) return null;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        activityManager.getMemoryInfo(info);
        return info;
    }

    /**
     * Reads the phone once and acts on the tier it is in. From Android 14 the running trim levels
     * are no longer delivered, so the watch asks instead of waiting to be told. Free memory is
     * {@link TaiMemInfo}'s (MemAvailable on every release) and the floors are the budget's
     * ({@link TaiLoadBudget#floorBytes}, under the memory limits the gate read too), so the watch
     * starts reclaiming at the line a load stops being admitted: the hold floor for tier 1, the
     * lower peak floor for tier 2, and the critical floor ({@link TaiLoadBudget#criticalFloorBytes})
     * stops a busy model. Unrestricted, all three are {@code 0} and only {@code lowMemory} acts.
     */
    private void evaluatePressure(@NonNull List<TaiResidency.Entry> residents, boolean holding) {
        ActivityManager.MemoryInfo info = memoryInfo();
        if (info == null) return;
        TaiMemInfo.Reading memory = TaiMemInfo.read(this);
        TaiLoadBudget.Conditions conditions = TaiMemInfo.conditions(this);
        long hold = TaiLoadBudget.floorBytes(false, conditions, info.totalMem);
        long peak = TaiLoadBudget.floorBytes(true, conditions, info.totalMem);
        long critical = TaiLoadBudget.criticalFloorBytes(conditions);
        TaiPressureWatch.Tier tier = TaiPressureWatch.tier(memory.availBytes, hold, peak, critical, info.lowMemory);
        applyTier(tier, residents, holding, memory.availBytes, hold, peak, critical, info.lowMemory, "poll");
    }

    /**
     * Carries out one tier: tier 3 stops and unloads everything ({@link #releaseAll}); tiers 1 and 2
     * give up the one resident {@link TaiPressureWatch#nextVictim} names, and the next tick looks
     * again. A tier with nothing to give (a busy chat model alone for tiers 1 and 2; for tier 3,
     * no model held or loading, as while a request runs after everything was released) does
     * nothing and logs nothing — it would log every tick otherwise.
     */
    private void applyTier(@NonNull TaiPressureWatch.Tier tier, @NonNull List<TaiResidency.Entry> residents,
                           boolean holding, long availMem, long hold, long peak, long critical, boolean lowMemory,
                           @NonNull String source) {
        if (tier == TaiPressureWatch.Tier.NONE) return;
        String reading = String.format(Locale.US, "avail=%d MB hold=%d MB peak=%d MB critical=%d MB",
            availMem / MIB, hold / MIB, peak / MIB, critical / MIB);
        if (tier == TaiPressureWatch.Tier.RELEASE_ALL) {
            if (!holding) return;
            String why = lowMemory ? "Android reports low memory, " + availMem / MIB + " MB free"
                : availMem / MIB + " MB free, under the " + critical / MIB + " MB line";
            queuePressureAction(() -> releaseAll(why, "pressure tier 3 (" + source + "): " + reading, availMem));
            return;
        }
        TaiResidency.Entry victim = TaiPressureWatch.nextVictim(residents, tier, System.currentTimeMillis());
        if (victim == null) return;
        int number = tier == TaiPressureWatch.Tier.CHAT ? 2 : 1;
        queuePressureAction(() -> evict(Collections.singletonList(victim),
            "pressure tier " + number + " (" + source + "): " + reading));
    }

    /**
     * Closes the residents that have outlived their kind's idle limit; see {@link TaiPressureWatch#idleExpired}.
     * The STT limit is the settings value the app process sent with its last speech request.
     */
    private void evaluateIdle(@NonNull List<TaiResidency.Entry> residents) {
        long sttIdleMs = TaiManager.getRuntimeProcessInstance(this).speech().sttIdleLimitMs();
        List<TaiResidency.Entry> expired = TaiPressureWatch.idleExpired(residents, System.currentTimeMillis(), sttIdleMs);
        if (expired.isEmpty()) return;
        queuePressureAction(() -> evict(expired, "idle"));
    }

    // ---- Momentary loads ------------------------------------------------------------------------

    /** Requests that may load a chat model: an explicit load, or a chat or completion that loads on demand. */
    static boolean isLoadingOperation(@NonNull String operation) {
        return TaiRuntimeIpc.OP_LOAD_MODEL.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION.equals(operation)
            || TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM.equals(operation);
    }

    /**
     * The model a request wants loaded for a moment: its {@code model} when the body declares
     * {@code "load_class": "momentary"} on a load or a chat that may load; {@code null} for anything
     * else, a body without a model included (the default model is the app's, not a momentary one).
     * The cheap substring test keeps a large image body from being parsed twice.
     */
    @Nullable
    static String momentaryModelId(@NonNull String operation, @Nullable String body) {
        if (body == null || !isLoadingOperation(operation) || !body.contains("\"load_class\"")) return null;
        try {
            JSONObject request = new JSONObject(body);
            if (!"momentary".equals(request.optString("load_class", "").trim())) return null;
            String model = request.optString("model", request.optString("modelId", "")).trim();
            return model.isEmpty() ? null : TaiSettings.migrateBuiltInModelId(model);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Whether a momentary load armed at {@code armedAtMs} has outlived {@link TaiLoadBudget#MOMENTARY_DEADLINE_MS}. */
    static boolean momentaryDeadlineDue(long armedAtMs, long nowMs) {
        return nowMs - armedAtMs >= TaiLoadBudget.MOMENTARY_DEADLINE_MS;
    }

    /**
     * Whether the deadline for {@code armedModelId} has anything to unload: that model is the loaded
     * one (idle, or generating, which the unload cancels), or a load is still in progress and no
     * model is loaded yet. A different model, or nothing, means the caller already did its part.
     */
    static boolean unloadAtDeadline(@NonNull String armedModelId, @Nullable String loadedModelId, @Nullable String runtimeState) {
        if (armedModelId.equals(loadedModelId)) return true;
        return loadedModelId == null && "loading".equals(runtimeState);
    }

    /**
     * Arms the three-minute deadline for a momentary load that is about to start, from now: the
     * runtime then unloads the model itself, whether or not the caller's IPC wait has already timed
     * out (review T3: the director's 180 s ran out during a load, the unload was skipped because
     * nothing was loaded yet, and E4B stayed resident for the idle timer). A model that is already
     * resident is not this call's load and is left alone. Any other request for the armed model
     * disarms it, because someone now wants the model kept.
     */
    private synchronized void trackMomentaryLoad(@NonNull String operation, @Nullable String body) {
        if (!isLoadingOperation(operation)) return;
        String momentary = momentaryModelId(operation, body);
        if (momentary == null) {
            if (momentaryModelId != null && body != null && body.contains(momentaryModelId)) clearMomentaryDeadline();
            return;
        }
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        if (router != null && router.residency().isResident(TaiResidency.Kind.CHAT, momentary)) return;
        clearMomentaryDeadline();
        momentaryModelId = momentary;
        final String armedModelId = momentary;
        momentaryDeadline = watchScheduler.schedule(() -> momentaryDeadlineExpired(armedModelId),
            TaiLoadBudget.MOMENTARY_DEADLINE_MS, TimeUnit.MILLISECONDS);
    }

    private synchronized void clearMomentaryDeadline() {
        if (momentaryDeadline != null) momentaryDeadline.cancel(false);
        momentaryDeadline = null;
        momentaryModelId = null;
    }

    private void momentaryDeadlineExpired(@NonNull String modelId) {
        synchronized (this) {
            if (!modelId.equals(momentaryModelId)) return;
            momentaryDeadline = null;
            momentaryModelId = null;
        }
        // On the control lane: the serial lane may be the very load or generation being ended.
        controlExecutor.execute(() -> {
            try {
                TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
                TaiRuntimeState state = manager.getRuntimeState();
                if (!unloadAtDeadline(modelId, state.loadedModelId, state.state)) return;
                Log.i(LOG_TAG, "momentary deadline: cancelling and unloading " + modelId);
                manager.cancelRuntime();
                manager.unloadModel();
                updateForegroundAfterOperation();
            } catch (Exception e) {
                Log.w(LOG_TAG, "momentary deadline unload failed: " + message(e));
            }
        });
    }

    private interface MemoryAction {
        void run() throws Exception;
    }

    private void queuePressureAction(@NonNull MemoryAction action) {
        if (!pressureActionQueued.compareAndSet(false, true)) return;
        pressureExecutor.execute(() -> {
            try {
                action.run();
            } catch (Exception e) {
                Log.w(LOG_TAG, "memory action failed: " + message(e));
            } finally {
                pressureActionQueued.set(false);
                updateForegroundAfterOperation();
            }
        });
    }

    /**
     * Closes {@code victims} through the router, which re-reads each one and skips any that has
     * become busy or has gone since the watch chose it, and logs what actually happened to each.
     */
    private void evict(@NonNull List<TaiResidency.Entry> victims, @NonNull String reason) throws JSONException {
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        if (router == null) return;
        List<String> evicted = router.evict(victims);
        long now = System.currentTimeMillis();
        for (TaiResidency.Entry victim : victims) {
            String outcome = evicted.contains(victim.modelId) ? "evicted" : "kept (busy or already gone)";
            Log.i(LOG_TAG, String.format(Locale.US, "%s: %s %s %s (%d MB, last used %d s ago)", reason, outcome,
                victim.kind.name().toLowerCase(Locale.ROOT), victim.modelId, victim.bytes() / MIB,
                Math.max(0L, now - victim.lastUsedMs) / 1000L));
            if (evicted.contains(victim.modelId)) {
                TaiEventLog.log(this, TaiEventLog.EVICT, victim.modelId, victim.backend, victim.accelerator,
                    victim.window, 0L, victim.bytes(), reason + ", " + victim.kind.name().toLowerCase(Locale.ROOT));
            }
        }
    }

    /**
     * Gives everything back when the phone runs out: the home screen and whatever the user is
     * doing matter more than a resident model, which reloads on the next request. The budget plans
     * on the typical load and the lower tiers give up idle residents first; this is for a load or a
     * generation that ran past the plan, or the phone filling up around a busy model. A generation
     * is cancelled and its model unloaded. A chat model's native init cannot be cancelled, so the
     * process exits ({@link TaiPressureWatch#stopFor}) once the stop is booked
     * ({@link #bookMemoryStop}) and the line written, both synchronously. The client sees the
     * runtime die, and its caller falls back.
     *
     * @param why       what crossed the line, for the event log
     * @param detail    the tier and the reading, for logcat
     * @param availMem  MemAvailable at the reading, for the stop record
     */
    private void releaseAll(@NonNull String why, @NonNull String detail, long availMem) throws JSONException {
        TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
        TaiLoadMeter init = TaiLoadMeter.currentNativeInit();
        boolean exit = TaiPressureWatch.stopFor(TaiLoadMeter.nativeInitRunning()) == TaiPressureWatch.Stop.EXIT_PROCESS;
        TaiLoadMeter.NativeInit loading = init == null ? null : init.nativeInit();
        String model = exit ? (loading == null ? null : loading.spec.id) : manager.getRuntimeState().loadedModelId;
        String reason = (model == null ? "released every model" : "stopped the model")
            + " to keep the phone responsive: " + why
            + (exit ? "; a load cannot be cancelled, so the runtime exited" : "");
        Log.i(LOG_TAG, detail + ": " + (model == null ? "" : model + " ") + reason);
        if (exit) {
            bookMemoryStop(this, init, availMem);
            TaiEventLog.logNow(this, TaiEventLog.OOM_GUARD, model, loading == null ? null : loading.backend,
                loading == null ? null : loading.accelerator, loading == null ? 0 : loading.window, 0L, 0L, reason);
            Process.killProcess(Process.myPid());
            return;
        }
        TaiEventLog.log(this, TaiEventLog.OOM_GUARD, model, null, null, 0, 0L, 0L, reason);
        manager.cancelRuntime(TaiBenchHarness.STOP_MEMORY_PRESSURE);
        manager.unloadModel();
    }

    /**
     * Books a native load the watch is about to end for memory, so it is not mistaken for a crash:
     * the drop so far goes to {@link TaiRuntimeHistory#recordPressureStop} with the stop record that
     * holds automatic loads back ({@link TaiPressureWatch#heldBackAfterStop}), and the crash marker
     * the load wrote is cleared, so the next load keeps its window. Only the watch's own exit comes
     * here; a process killed by anything else leaves the marker and its half-window rule.
     */
    static void bookMemoryStop(@NonNull Context context, @Nullable TaiLoadMeter meter, long availBytes) {
        TaiLoadMeter.NativeInit loading = meter == null ? null : meter.nativeInit();
        if (loading != null) {
            TaiRuntimeHistory.recordPressureStop(context, loading.spec, loading.device, loading.backend,
                loading.accelerator, loading.window, meter.dropSoFar(), availBytes);
        }
        TaiRuntimeCrashMarker.clear(context);
    }

    /** No model is resident: stamp when, and arm the idle exit (it leaves past {@link TaiPressureWatch#idleExitAfterMs}). */
    private void noteModelsGone() {
        if (modelsGoneAtMs == 0L) modelsGoneAtMs = System.currentTimeMillis();
        armIdleExitCheck();
    }

    /** The later of the last real request and the last model leaving; what the exit timer counts from. */
    private long idleSinceMs() {
        return Math.max(lastActivityMs, modelsGoneAtMs);
    }

    /**
     * Schedules {@link #checkIdleExit} for when the process will have been alone for
     * {@link TaiPressureWatch#idleExitAfterMs}: ten minutes with the baseline, the momentary
     * deadline with an empty registry (a job that loaded no chat model, which would otherwise keep
     * its process and the client's binding for good). Nothing is armed while models are resident
     * (the watch is running and calls back here when they go).
     */
    private synchronized void armIdleExitCheck() {
        if (idleExitCheck != null && !idleExitCheck.isDone()) return;
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        if (router == null || router.residency().hasModels()) return;
        if (router.residency().snapshot().isEmpty() && lastActivityMs <= 0L) return;
        long delay = Math.max(1_000L, TaiPressureWatch.idleExitDelayMs(router.residency().snapshot(),
            idleSinceMs(), System.currentTimeMillis()));
        idleExitCheck = watchScheduler.schedule(this::checkIdleExit, delay, TimeUnit.MILLISECONDS);
    }

    private synchronized void cancelIdleExitCheck() {
        if (idleExitCheck == null) return;
        idleExitCheck.cancel(false);
        idleExitCheck = null;
    }

    /**
     * Decides the exit from fresh numbers. A request in flight is left to re-arm the check when it
     * finishes (every request ends in {@link #updateForegroundAfterOperation}); a chat load or
     * generation in progress likewise. A crash marker is only ever set inside a load, so an exit
     * that refuses to overlap one never leaves a marker behind.
     */
    private void checkIdleExit() {
        try {
            MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
            if (router == null || router.residency().hasModels()) return;
            TaiManager manager = TaiManager.getRuntimeProcessInstance(this);
            if (chatActive(manager.getRuntimeState())) return;
            List<TaiResidency.Entry> residents = router.residency().snapshot();
            if (!TaiPressureWatch.idleExitDue(residents, inFlight.get(), idleSinceMs(), System.currentTimeMillis(),
                lastActivityMs > 0L)) {
                if (inFlight.get() == 0) armIdleExitCheck();
                return;
            }
            announceIdleExit();
        } catch (Exception e) {
            Log.w(LOG_TAG, "idle exit check failed: " + message(e));
        }
    }

    /**
     * Asks the client to unbind. A bound service cannot end its own process — {@code stopSelf} does
     * nothing while the UI process holds a {@code BIND_AUTO_CREATE} binding — so the client that
     * spoke to us last is told, it unbinds when it has nothing pending, and {@link #onDestroy}
     * exits. A client that ignores the notice (a request of its own was in flight) sends that
     * request, which clears {@link #idleExitAnnounced}, and the timer starts over from it.
     */
    private void announceIdleExit() {
        Messenger client = lastClient;
        if (client == null) {
            Log.i(LOG_TAG, "idle exit due, but no client has spoken to this service; staying");
            return;
        }
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        long limitMs = router == null ? TaiPressureWatch.IDLE_EXIT_MS
            : TaiPressureWatch.idleExitAfterMs(router.residency().snapshot());
        Log.i(LOG_TAG, String.format(Locale.US,
            "idle exit: no model resident (baseline %d MB) past the %d s idle limit; asking the client to unbind",
            TaiResidency.RUNTIME_BASELINE_BYTES / MIB, limitMs / 1000L));
        idleExitAnnounced = true;
        TaiEventLog.log(this, TaiEventLog.IDLE_EXIT, "no model resident past the idle limit");
        try {
            client.send(Message.obtain(null, MSG_IDLE_EXIT));
        } catch (RemoteException e) {
            // The client's process is gone; its binding went with it, and Android decides the rest.
            idleExitAnnounced = false;
            lastClient = null;
            Log.i(LOG_TAG, "idle exit: the last client is gone (" + message(e) + "); staying");
        }
    }

    /**
     * A process whose last binding went and that no client is left to tell (it only answered the
     * start-up GPU probe for a one-off client) would stay as a cached process for good, baseline
     * and all. It exits once it has been idle as long as {@link TaiPressureWatch#idleExitAfterMs}
     * says, unless a service is created in it first ({@code mark} no longer current).
     */
    private void exitAfterLastUnbindIfIdle(int mark) {
        if (idleExitAnnounced) return;
        MultiBackendTaiRuntime router = MultiBackendTaiRuntime.processInstance();
        List<TaiResidency.Entry> residents = router == null ? Collections.<TaiResidency.Entry>emptyList()
            : router.residency().snapshot();
        if (!TaiPressureWatch.exitsAfterLastUnbind(residents, inFlight.get(), lastActivityMs > 0L,
            lastClient != null)) return;
        long delay = TaiPressureWatch.idleExitDelayMs(residents, idleSinceMs(), System.currentTimeMillis());
        Log.i(LOG_TAG, String.format(Locale.US,
            "idle exit: no client left; process exits in %d s unless a client binds", delay / 1000L));
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (lifecycle.get() != mark) return;
            Log.i(LOG_TAG, "idle exit: no client came back, process exiting");
            Process.killProcess(Process.myPid());
        }, delay);
    }

    /** What a held chat model is doing, for the notification; its {@code status} is for the CLI. */
    @StringRes
    private static int noticeOf(@NonNull TaiRuntimeState state) {
        if (state.activeGeneration) return R.string.tai_runtime_notice_generating;
        if ("loading".equals(state.state)) return R.string.tai_runtime_notice_loading;
        return R.string.tai_runtime_notice_ready;
    }

    private void ensureForeground(@StringRes int text) {
        ensureChannel();
        try {
            startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.tai_runtime_notice_title),
                getString(text)));
            foreground = true;
        } catch (RuntimeException e) {
            foreground = false;
        }
    }

    /** Where a tap on the runtime's notification goes: Settings. */
    @NonNull
    public static PendingIntent settingsTap(@NonNull Context context) {
        return PendingIntent.getActivity(context, com.termux.app.notice.NotificationTap.AI_RUNTIME.code(),
            com.termux.app.activities.SettingsDoor.plain(context),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private Notification buildNotification(@NonNull String title, @NonNull String text) {
        PendingIntent pendingIntent = settingsTap(this);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        // Made again each time: an existing channel only takes the name, in today's language.
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, getString(R.string.tai_runtime_notice_title), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.tai_runtime_channel_description));
        manager.createNotificationChannel(channel);
    }

    /** Answers a request. One whose answer cannot be sent is told so: the app waits minutes for a lost one. */
    private void sendResponse(@NonNull Messenger replyTo, @NonNull String requestId, @NonNull JSONObject result) {
        String resultFile = null;
        try {
            Bundle data = responseData(getCacheDir(), requestId, result);
            resultFile = data.getString(TaiRuntimeIpc.KEY_RESULT_FILE, null);
            sendOrThrow(replyTo, TaiRuntimeIpc.MSG_RESPONSE, data);
        } catch (IOException e) {
            TaiIpcText.delete(resultFile);
            Bundle data = new Bundle();
            data.putString(TaiRuntimeIpc.KEY_REQUEST_ID, requestId);
            data.putString(TaiRuntimeIpc.KEY_RESULT, error(500, "tai_runtime_reply_failed", message(e)).toString());
            send(replyTo, TaiRuntimeIpc.MSG_RESPONSE, data);
        }
    }

    /** The message that carries {@code result} back to the app process. */
    @NonNull
    static Bundle responseData(@NonNull File cacheDir, @NonNull String requestId, @NonNull JSONObject result) throws IOException {
        Bundle data = new Bundle();
        data.putString(TaiRuntimeIpc.KEY_REQUEST_ID, requestId);
        TaiIpcText.put(data, TaiRuntimeIpc.KEY_RESULT, TaiRuntimeIpc.KEY_RESULT_FILE, result.toString(),
            cacheDir, requestId + "-result.json");
        return data;
    }

    private void sendStreamEvent(@NonNull Messenger replyTo, @NonNull String requestId, @NonNull JSONObject event) throws IOException {
        Bundle data = new Bundle();
        data.putString(TaiRuntimeIpc.KEY_REQUEST_ID, requestId);
        data.putString(TaiRuntimeIpc.KEY_EVENT, event.toString());
        sendOrThrow(replyTo, TaiRuntimeIpc.MSG_STREAM_EVENT, data);
    }

    private void sendGenerationState(@NonNull Messenger replyTo, @NonNull String requestId, @NonNull String state) {
        Bundle data = new Bundle();
        data.putString(TaiRuntimeIpc.KEY_REQUEST_ID, requestId);
        data.putString(TaiRuntimeIpc.KEY_STATE, state);
        send(replyTo, TaiRuntimeIpc.MSG_GENERATION_STATE, data);
    }

    private void sendStreamDone(@NonNull Messenger replyTo, @NonNull String requestId) throws IOException {
        Bundle data = new Bundle();
        data.putString(TaiRuntimeIpc.KEY_REQUEST_ID, requestId);
        sendOrThrow(replyTo, TaiRuntimeIpc.MSG_STREAM_DONE, data);
    }

    private void send(@NonNull Messenger replyTo, int what, @NonNull Bundle data) {
        try {
            sendOrThrow(replyTo, what, data);
        } catch (IOException ignored) {
        }
    }

    private void sendOrThrow(@NonNull Messenger replyTo, int what, @NonNull Bundle data) throws IOException {
        Message message = Message.obtain(null, what);
        message.setData(data);
        try {
            replyTo.send(message);
        } catch (RemoteException e) {
            throw new IOException(e);
        }
    }

    @NonNull
    private JSONObject error(int statusCode, @NonNull String code, @NonNull String message) {
        JSONObject data = new JSONObject();
        try {
            data.put("ok", false);
            data.put("error", code);
            data.put("message", message);
            data.put("_statusCode", statusCode);
        } catch (JSONException ignored) {
        }
        return data;
    }

    @NonNull
    private String message(@NonNull Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.trim().isEmpty() ? throwable.getClass().getSimpleName() : message;
    }
}
