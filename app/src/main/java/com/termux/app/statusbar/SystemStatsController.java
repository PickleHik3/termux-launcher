package com.termux.app.statusbar;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.PowerManager;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.privileged.PrivilegedBackendManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Samples CPU load, memory breakdown, and a short top-process list for the CPU/RAM status widgets
 * and their shared mini-btop card. Sampling is throttled and only runs while at least one consumer
 * is active (the compact widgets when visible, or the open card at a faster cadence).
 *
 * Memory always comes from {@link ActivityManager} (no privilege needed). CPU ticks, the detailed
 * {@code /proc/meminfo} breakdown, and the top-process list are read through the privileged backend
 * (Shizuku or su/rish) when available, with a best-effort direct-read fallback for the world-
 * readable files. Anything unavailable is simply left blank in the snapshot.
 *
 * <p>Sampling runs on one shared background thread: the tick, the reads, the parsing and the CPU
 * delta all live there, and only a finished {@link Stats} snapshot is posted to the main thread.
 * {@link #start}, {@link #stop} and {@link #latest} are called from main.
 */
public final class SystemStatsController {

    public static final class Proc {
        public final int pid;
        @NonNull public final String name;
        /**
         * Percent of the whole device, on the same scale as {@link Stats#cpuPercent} — not top's
         * per-core percent. See {@link #deviceCpuPercent(double)}.
         */
        public final double cpu;
        public final long rssKb;
        public final boolean kernel;

        Proc(@NonNull String name, double cpu, long rssKb) {
            this(-1, name, cpu, rssKb, false);
        }

        Proc(int pid, @NonNull String name, double cpu, long rssKb, boolean kernel) {
            this.pid = pid;
            this.name = name;
            this.cpu = cpu;
            this.rssKb = rssKb;
            this.kernel = kernel;
        }
    }

    /**
     * Snapshot handed to the UI. Fields are -1 / empty when unknown. The controller samples into a
     * private working copy and hands out {@link #snapshot()}s, which nothing writes once they are
     * published.
     */
    public static final class Stats {
        public int cpuPercent = -1;
        @NonNull public int[] corePercent = new int[0];
        public int cores;
        public double load1 = -1;
        public long memTotalKb, memUsedKb, memAvailKb, memFreeKb, buffersKb, cachedKb;
        public long swapTotalKb, swapFreeKb;
        @NonNull public List<Proc> top = new ArrayList<>();
        /**
         * True when the most recent sample failed or timed out, so the values on screen are the last
         * good ones. Surfaced rather than hidden: blanking a reading is indistinguishable from a
         * reading of zero.
         */
        public boolean stale;
        /** GPU, clocks and temperatures; null unless a consumer asked for them (the open card). */
        @Nullable public HardwareStats hardware;
        /** Whether the app read {@code /proc/stat} itself: 0 not tried, 1 it did, -1 refused. */
        public int directCpu;
        /** Whether the GPU load reads, needs a backend, or is not there; unknown until probed. */
        @NonNull public StatusStatNeedsPolicy.Access gpuAccess = StatusStatNeedsPolicy.Access.UNKNOWN;

        /** A copy that shares nothing writable with this one. */
        @NonNull
        public Stats snapshot() {
            Stats copy = new Stats();
            copy.cpuPercent = cpuPercent;
            copy.corePercent = corePercent.clone();
            copy.cores = cores;
            copy.load1 = load1;
            copy.memTotalKb = memTotalKb;
            copy.memUsedKb = memUsedKb;
            copy.memAvailKb = memAvailKb;
            copy.memFreeKb = memFreeKb;
            copy.buffersKb = buffersKb;
            copy.cachedKb = cachedKb;
            copy.swapTotalKb = swapTotalKb;
            copy.swapFreeKb = swapFreeKb;
            copy.top = Collections.unmodifiableList(new ArrayList<>(top));
            copy.stale = stale;
            copy.hardware = hardware;   // immutable, so shared
            copy.directCpu = directCpu;
            copy.gpuAccess = gpuAccess;
            return copy;
        }
    }

    public interface Listener {
        void onStatsUpdated(@NonNull Stats stats);
    }

    private static final String LOG_TAG = "SystemStatsController";

    private static final String M_STAT = "@@STAT";
    private static final String M_MEM = "@@MEM";
    private static final String M_LOAD = "@@LOAD";
    private static final String M_TOP = "@@TOP";
    private static final String M_PS = "@@PS";
    private static final String M_HW = HardwareNodes.MARKER;
    private static final int MAX_PROCESS_BUFFER = 32;
    /** How long to wait between privileged-backend re-initialization attempts while it is down. */
    private static final long BACKEND_RETRY_INTERVAL_MS = 30_000L;

    /**
     * The fast cadence used while there is no CPU reading yet. CPU utilisation is a delta between
     * two tick reads, so after any (re)start the first reading only exists at the *second* sample —
     * at the resting cadence that put the first number 12 s out (36 s in lazy mode), which reads as
     * a dead widget, and the privileged backend usually finishes initializing well inside that
     * first interval. Priming is budgeted, not open-ended: a device where the read never succeeds
     * (no backend, hardened /proc) must fall back to the caller's cadence, not poll every second
     * forever.
     */
    static final long PRIME_INTERVAL_MS = StatsPollCadence.MIN_PERIOD_MS;
    /** How many fast ticks one priming episode may spend before falling back to the set cadence. */
    static final int PRIME_BUDGET_TICKS = 5;

    /** Files whose refused read has been logged once already; a hardened /proc refuses every tick. */
    private static final Set<String> LOGGED_REFUSED_READS = ConcurrentHashMap.newKeySet();

    private static final Object WORKER_LOCK = new Object();
    @Nullable private static Handler sWorker;

    /** The sampling thread, shared by every controller and started on first use. */
    @NonNull
    private static Handler worker() {
        synchronized (WORKER_LOCK) {
            if (sWorker == null) {
                HandlerThread thread = new HandlerThread("SystemStats",
                    Process.THREAD_PRIORITY_BACKGROUND);
                thread.start();
                sWorker = new Handler(thread.getLooper());
            }
            return sWorker;
        }
    }

    private final Context mContext;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final Handler mWorker = worker();
    @Nullable private final Listener mListener;

    // Set on main by start()/stop(), read by the tick on the worker.
    private volatile boolean mRunning;
    private volatile long mIntervalMs = 4000L;
    private volatile boolean mWantTop;
    private volatile boolean mWantHardware;
    /** What the last {@link #start} caller wished for hardware, before the slot's wish is added. */
    private volatile boolean mCallerHardware;
    /** The control bar's reading slot wants hardware read (GPU), whoever starts the sampler. */
    private volatile boolean mSlotHardware;
    /** Whether the start being posted switched the card's process list on; read by {@link #mStart}. */
    private volatile boolean mStartTopTurnedOn;
    /**
     * Whether whatever shows this sampler's readings is on screen. Defaults to true so an owner
     * that never reports visibility keeps the old behaviour; see {@link #setConsumerVisible}.
     */
    private volatile boolean mConsumerVisible = true;

    // Everything below up to mLatest is the sampler's own state: worker thread only.
    private boolean mInFlight;
    /** When the in-flight request was started, for the watchdog. */
    private long mInFlightStartedAtMs;
    /**
     * Bumped whenever a request is abandoned, so a late reply from a wedged command cannot corrupt
     * the CPU delta afterwards.
     */
    private int mSampleGeneration;
    /** Last privileged-backend re-initialization attempt, for {@link #requestPrivilegedBackendRetry}. */
    private long mLastBackendRetryAtMs;
    /** Remaining fast ticks in the current priming episode. */
    private int mPrimeTicksLeft = PRIME_BUDGET_TICKS;
    /** Whether the previous sample saw a privileged backend, to re-prime when one comes up. */
    private boolean mSawPrivilegedAvailable;
    /** When the last sample started (uptime), or 0 before the first; for the start delay. */
    private long mLastSampleAtMs;
    /**
     * Whether the app can read {@code /proc/stat} itself: 0 not tried yet, 1 it can, -1 refused.
     * Where it can, no privileged command runs at all unless the card wants its process list.
     */
    private int mDirectCpu;
    /** Discovered on the worker the first time hardware is wanted, then kept for the process. */
    @Nullable private static volatile HardwareNodes sHardwareNodes;
    /** The one privileged discovery has been started; it is never repeated. */
    private static volatile boolean sPrivilegedDiscoveryStarted;

    // Previous CPU tick totals per line ("cpu", "cpu0", ...) for delta-based utilisation.
    @Nullable private long[] mPrevTotal;
    @Nullable private long[] mPrevIdle;
    @NonNull private final Map<Integer, Double> mSmoothedProcessCpu = new HashMap<>();

    /** The working copy the sampler writes into; never handed out. */
    private final Stats mLatest = new Stats();
    /** The last snapshot published on main, which {@link #latest()} answers with. */
    @NonNull private volatile Stats mPublished;

    public SystemStatsController(@NonNull Context context, @Nullable Listener listener) {
        mContext = context.getApplicationContext();
        mListener = listener;
        mLatest.cores = Runtime.getRuntime().availableProcessors();
        mPublished = mLatest.snapshot();
    }

    @NonNull
    public Stats latest() {
        return mPublished;
    }

    /**
     * Start (or retune) sampling. {@code wantTop} enables the more expensive top-process read, used
     * only while the card is open.
     *
     * <p>Calling it again with the settings already running changes nothing: no extra sample and
     * no moved tick. The status bar calls this on every refresh of itself, and each call used to
     * sample at once, which turned the bar's six-second cadence into a privileged command per
     * refresh. A real change takes its first sample when {@link StatsPollCadence#firstDelayMs}
     * says, measured from the previous sample.
     */
    public void start(long intervalMs, boolean wantTop) {
        start(intervalMs, wantTop, false);
    }

    /**
     * As {@link #start(long, boolean)}; {@code wantHardware} also reads GPU load, clocks and
     * temperatures (the open stats card). With it false no hardware node is touched.
     */
    public void start(long intervalMs, boolean wantTop, boolean callerHardware) {
        mCallerHardware = callerHardware;
        boolean wantHardware = StatsPollCadence.hardwareWish(callerHardware, mSlotHardware);
        long period = Math.max(StatsPollCadence.MIN_PERIOD_MS, intervalMs);
        if (!StatsPollCadence.startChangesSchedule(mRunning, mIntervalMs, mWantTop, mWantHardware,
            period, wantTop, wantHardware)) {
            return;
        }
        mStartTopTurnedOn = (wantTop && !(mRunning && mWantTop))
            || (wantHardware && !(mRunning && mWantHardware));
        mIntervalMs = period;
        mWantTop = wantTop;
        mWantHardware = wantHardware;
        mRunning = true;
        mWorker.removeCallbacks(mTick);
        mWorker.removeCallbacks(mStart);
        mWorker.post(mStart);
    }

    /**
     * The control bar's reading slot wants hardware (GPU) read, or no longer does. It survives the
     * status bar restarting the sampler with its own wish; a running sampler is retuned now.
     */
    public void setSlotHardware(boolean wanted) {
        if (mSlotHardware == wanted) return;
        mSlotHardware = wanted;
        if (mRunning) start(mIntervalMs, mWantTop, mCallerHardware);
    }

    public void stop() {
        mRunning = false;
        mWorker.removeCallbacks(mStart);
        mWorker.removeCallbacks(mTick);
    }

    /**
     * Whether the readings this sampler feeds are on screen. While they are not (the status bar
     * hidden on this page, the widget scrolled away) the sampler stays started but takes no
     * samples, so it costs no privileged command; it resumes on its own once they show again.
     * The open stats card counts as on screen whatever this says.
     */
    public void setConsumerVisible(boolean visible) {
        if (mConsumerVisible == visible) return;
        mConsumerVisible = visible;
        if (visible && mRunning) {
            mStartTopTurnedOn = false;
            mWorker.removeCallbacks(mTick);
            mWorker.removeCallbacks(mStart);
            mWorker.post(mStart);
        }
    }

    /** {@link #start}'s half that touches sampler state, so it runs on the worker. */
    private final Runnable mStart = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            long now = SystemClock.uptimeMillis();
            long since = mLastSampleAtMs == 0L ? -1L : now - mLastSampleAtMs;
            long delay;
            if (mLatest.cpuPercent < 0) {
                // A start with no reading on screen opens a fresh priming episode, at the priming
                // cadence from the previous sample rather than at once.
                mPrimeTicksLeft = PRIME_BUDGET_TICKS;
                delay = StatsPollCadence.firstDelayMs(false, since,
                    Math.min(PRIME_INTERVAL_MS, mIntervalMs));
            } else {
                delay = StatsPollCadence.firstDelayMs(mStartTopTurnedOn, since, mIntervalMs);
            }
            mWorker.removeCallbacks(mTick);
            mWorker.postDelayed(mTick, delay);
        }
    };

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            long period = StatsPollCadence.periodMs(mConsumerVisible, mWantTop, isInteractive(),
                isForeground(), mIntervalMs);
            if (period == StatsPollCadence.PAUSED) {
                mWorker.postDelayed(this, StatsPollCadence.PAUSED_RECHECK_MS);
                return;
            }
            mLastSampleAtMs = SystemClock.uptimeMillis();
            sampleOnce();
            long delay = nextTickDelayMs(mLatest.cpuPercent >= 0, mPrimeTicksLeft, period);
            if (delay < period) mPrimeTicksLeft--;
            mWorker.postDelayed(this, delay);
        }
    };

    /** The screen is on. Unknown counts as on: a wrong pause blanks a widget the user is reading. */
    private boolean isInteractive() {
        try {
            PowerManager power = (PowerManager) mContext.getSystemService(Context.POWER_SERVICE);
            return power == null || power.isInteractive();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * The launcher is the app in front. Compared against IMPORTANCE_FOREGROUND, not VISIBLE: the
     * app's foreground service alone already ranks the process above VISIBLE while it is behind
     * another app.
     */
    private static boolean isForeground() {
        try {
            ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
            ActivityManager.getMyMemoryState(info);
            return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * The delay before the next sample: the priming cadence while there is still no CPU reading and
     * budget left for chasing one, the set cadence otherwise. Never longer than the set cadence.
     */
    static long nextTickDelayMs(boolean cpuKnown, int primeTicksLeft, long intervalMs) {
        if (!cpuKnown && primeTicksLeft > 0) return Math.min(PRIME_INTERVAL_MS, intervalMs);
        return intervalMs;
    }

    private void sampleOnce() {
        // Memory: always available and cheap.
        readActivityManagerMemory();
        long now = SystemClock.uptimeMillis();
        if (!shouldStartSample(mInFlight, now, mInFlightStartedAtMs, sampleTimeoutMs())) {
            publish();
            return;
        }
        if (mInFlight) {
            // The previous request is past its deadline. Abandon it — a new generation means its
            // reply, if it ever arrives, is ignored rather than folded into the CPU delta.
            mSampleGeneration++;
            mLatest.stale = true;
        }
        PrivilegedBackendManager manager = PrivilegedBackendManager.getInstance();
        boolean privilegedAvailable = manager.isPrivilegedAvailable();
        // A backend coming up re-arms priming: the ticks spent failing the direct read while it was
        // initializing are not held against the first readable samples.
        if (privilegedAvailable && !mSawPrivilegedAvailable && mLatest.cpuPercent < 0) {
            mPrimeTicksLeft = PRIME_BUDGET_TICKS;
        }
        mSawPrivilegedAvailable = privilegedAvailable;
        // Where the app may read /proc/stat itself, CPU, memory and load need no privileged
        // command at all; only the card's process list does.
        final boolean wantHardware = mWantHardware;
        HardwareNodes hardwareNodes = wantHardware ? hardwareNodes() : null;
        if (hardwareNodes != null && privilegedAvailable && !sPrivilegedDiscoveryStarted
            && hardwareNodes.needsPrivilegedDiscovery()) {
            // Once per process, as this poll's one privileged command: ask root what the app could
            // not list, then rediscover with the answer.
            sPrivilegedDiscoveryStarted = true;
            mInFlight = true;
            mInFlightStartedAtMs = now;
            final int generation = mSampleGeneration;
            manager.executeSharedReadCommand(HardwareNodes.privilegedDiscoveryCommand())
                .whenComplete((output, error) -> mWorker.post(() -> {
                    if (generation != mSampleGeneration) return;
                    mInFlight = false;
                    if (error == null && output != null) {
                        HardwareNodes found = HardwareNodes.discover(HARDWARE_FS,
                            HardwareNodes.parseDiscoveryOutput(output));
                        synchronized (HARDWARE_LOCK) {
                            sHardwareNodes = found;
                        }
                    }
                    publish();
                }));
            return;
        }
        if (!wantHardware) mLatest.hardware = null;
        if (!mWantTop && mDirectCpu >= 0) {
            if (readDirectFallback()) {
                mDirectCpu = 1;
                mLatest.stale = false;
                // The batch is this poll's one privileged command, and only when some node needs it.
                if (hardwareNodes != null && privilegedAvailable && hardwareNodes.needsPrivilege()) {
                    mInFlight = true;
                    mInFlightStartedAtMs = now;
                    final int generation = mSampleGeneration;
                    final HardwareNodes nodes = hardwareNodes;
                    manager.executeSharedReadCommand(nodes.privilegedReadCommand())
                        .whenComplete((output, error) -> mWorker.post(() -> {
                            if (generation != mSampleGeneration) return;
                            mInFlight = false;
                            mLatest.hardware = nodes.collect(HARDWARE_FS, output == null || error != null
                                ? null : parseHardwareOutput(output));
                            publish();
                        }));
                    return;
                }
                if (hardwareNodes != null) mLatest.hardware = hardwareNodes.collect(HARDWARE_FS, null);
                publish();
                return;
            }
            if (mDirectCpu == 0) mDirectCpu = -1;
        }
        if (privilegedAvailable) {
            mInFlight = true;
            mInFlightStartedAtMs = now;
            final boolean wantTop = mWantTop;
            final int generation = mSampleGeneration;
            final HardwareNodes nodes = hardwareNodes;
            manager.executeSharedReadCommand(buildCommand(wantTop,
                hardwareFragment(wantHardware, nodes))).whenComplete((output, error) -> {
                mWorker.post(() -> {
                    if (generation != mSampleGeneration) return;   // abandoned; do not corrupt state
                    mInFlight = false;
                    Map<String, String> hardwareValues = null;
                    if (error != null || output == null) {
                        mLatest.stale = true;
                        Log.w(LOG_TAG, "Privileged stats read failed", error);
                    } else {
                        mLatest.stale = !parsePrivileged(output, wantTop);
                        if (nodes != null) hardwareValues = parseHardwareOutput(output);
                    }
                    if (nodes != null) mLatest.hardware = nodes.collect(HARDWARE_FS, hardwareValues);
                    publish();
                });
            });
        } else {
            requestPrivilegedBackendRetry(manager, now);
            // Hardened builds deny the app's own /proc/stat read, so the fallback can fail
            // while ActivityManager memory keeps updating — mark that honestly instead of
            // presenting a frozen CPU reading and an old process list as fresh.
            mLatest.stale = !readDirectFallback();
            if (hardwareNodes != null) mLatest.hardware = hardwareNodes.collect(HARDWARE_FS, null);
            publish();
        }
    }

    /**
     * Asks the manager to (re)initialize when no privileged backend is up. Sampling is a read-only
     * consumer, so nothing else here would ever bring the backend back: on devices whose policy
     * denies the direct /proc reads that leaves the card permanently blank until the user opens
     * settings and connects by hand.
     *
     * <p>Rate limited because each attempt tears down and rebuilds the Shizuku backend, and a
     * genuinely absent Shizuku would otherwise be re-probed on every single sample.
     */
    private void requestPrivilegedBackendRetry(@NonNull PrivilegedBackendManager manager, long nowMs) {
        if (mLastBackendRetryAtMs != 0 && nowMs - mLastBackendRetryAtMs < BACKEND_RETRY_INTERVAL_MS) {
            return;
        }
        mLastBackendRetryAtMs = nowMs;
        // The manager's (re)initialization is driven from main everywhere else; keep it there.
        mMainHandler.post(() -> manager.initializeIfNeeded(mContext).exceptionally(throwable -> {
            Log.w(LOG_TAG, "Privileged backend retry failed: " + throwable);
            return false;
        }));
    }

    /**
     * Whether a new sample may start. A request that has outlived its deadline is treated as gone:
     * without this a single wedged privileged command left {@code mInFlight} true forever and the
     * card simply stopped updating.
     */
    static boolean shouldStartSample(boolean inFlight, long nowMs, long startedAtMs,
                                     long timeoutMs) {
        if (!inFlight) return true;
        return nowMs - startedAtMs >= timeoutMs;
    }

    private long sampleTimeoutMs() {
        // Three intervals, floored: long enough that a slow-but-working device is not cut off.
        return Math.max(6000L, mIntervalMs * 3);
    }

    /** Posts a snapshot of the working copy to main; worker thread. */
    private void publish() {
        mLatest.directCpu = mDirectCpu;
        HardwareNodes probed = sHardwareNodes;
        if (probed != null) mLatest.gpuAccess = probed.gpuAccess();
        Stats snapshot = mLatest.snapshot();
        mMainHandler.post(() -> {
            mPublished = snapshot;
            // Stopped meanwhile: the owner may be gone, so the listener is not called.
            if (!mRunning) return;
            if (mListener != null) mListener.onStatsUpdated(snapshot);
        });
    }

    /** The hardware batch for a poll: empty unless it is wanted and some node needs privilege. */
    @NonNull
    static String hardwareFragment(boolean wantHardware, @Nullable HardwareNodes nodes) {
        return wantHardware && nodes != null ? nodes.privilegedReadCommand() : "";
    }

    /** The batch's {@code path=value} lines out of a privileged reply. */
    @NonNull
    private static Map<String, String> parseHardwareOutput(@NonNull String output) {
        List<String> lines = new ArrayList<>();
        boolean in = false;
        for (String raw : output.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("@@")) { in = line.equals(M_HW); continue; }
            if (in) lines.add(line);
        }
        return HardwareNodes.parsePrivilegedLines(lines);
    }

    /**
     * Whether this phone lets the app read the GPU's load, before any sample: finds the hardware
     * nodes once per process if no sample has (a few directory listings).
     */
    @NonNull
    public static StatusStatNeedsPolicy.Access gpuAccessNow() {
        return hardwareNodes().gpuAccess();
    }

    /**
     * The nodes, found once: the main thread (the Dock editor's GPU question) and the worker may both
     * ask first, and only one discovery is kept, so a later privileged one is never overwritten.
     */
    @NonNull
    private static HardwareNodes hardwareNodes() {
        HardwareNodes nodes = sHardwareNodes;
        if (nodes != null) return nodes;
        synchronized (HARDWARE_LOCK) {
            if (sHardwareNodes == null) sHardwareNodes = HardwareNodes.discover(HARDWARE_FS);
            return sHardwareNodes;
        }
    }

    /** Guards writes to {@link #sHardwareNodes}. */
    private static final Object HARDWARE_LOCK = new Object();

    /** The app's own view of sysfs for {@link HardwareNodes}. */
    private static final HardwareNodes.Fs HARDWARE_FS = new HardwareNodes.Fs() {
        @Override public List<String> list(String dir) {
            String[] names = new File(dir).list();
            return names == null ? null : java.util.Arrays.asList(names);
        }

        @Override public String read(String path) {
            try (BufferedReader r = new BufferedReader(new FileReader(path))) {
                return r.readLine();
            } catch (Exception e) {
                return null;
            }
        }

        @Override public boolean exists(String path) {
            return new File(path).exists();
        }
    };

    @NonNull
    static String buildCommand(boolean wantTop, @NonNull String hardwareFragment) {
        StringBuilder sb = new StringBuilder();
        sb.append("echo ").append(M_STAT).append("; grep '^cpu' /proc/stat 2>/dev/null; ");
        sb.append("echo ").append(M_MEM).append("; cat /proc/meminfo 2>/dev/null; ");
        sb.append("echo ").append(M_LOAD).append("; cat /proc/loadavg 2>/dev/null; ");
        if (wantTop) {
            sb.append("echo ").append(M_PS)
                .append("; ps -A -o PID,NAME,RSS 2>/dev/null; ");
            // Android's toybox top takes its own scheduler sample and remains available on
            // hardened Android 16 builds where cross-process /proc/<pid>/stat is hidden.
            sb.append("echo ").append(M_TOP)
                .append("; top -b -n 1 -m 32 2>/dev/null; ");
        }
        sb.append(hardwareFragment);
        return sb.toString();
    }

    /**
     * @return true when the output actually contained something. Backends report failure as an
     *     "Error: ..." string, which parses to zero sections; treating that as a successful sample
     *     is how one failed read used to wipe good values.
     */
    private boolean parsePrivileged(@NonNull String output, boolean wantTop) {
        String section = "";
        List<String> statLines = new ArrayList<>();
        List<String> memLines = new ArrayList<>();
        List<String> topLines = new ArrayList<>();
        List<String> psLines = new ArrayList<>();
        String loadLine = null;
        for (String raw : output.split("\n")) {
            String line = raw.trim();
            if (line.equals(M_STAT)) { section = M_STAT; continue; }
            if (line.equals(M_MEM)) { section = M_MEM; continue; }
            if (line.equals(M_LOAD)) { section = M_LOAD; continue; }
            if (line.equals(M_TOP)) { section = M_TOP; continue; }
            if (line.equals(M_PS)) { section = M_PS; continue; }
            if (line.equals(M_HW)) { section = M_HW; continue; }
            if (line.isEmpty()) continue;
            switch (section) {
                case M_STAT: statLines.add(line); break;
                case M_MEM: memLines.add(line); break;
                case M_LOAD: if (loadLine == null) loadLine = line; break;
                case M_TOP: topLines.add(raw); break;
                case M_PS: psLines.add(raw); break;
                default: break;
            }
        }
        parseCpu(statLines);
        parseMeminfo(memLines);
        parseLoad(loadLine);
        if (wantTop) {
            parseProcessRows(psLines, topLines);
        }
        boolean parsedAnything = !statLines.isEmpty() || !memLines.isEmpty() || loadLine != null
            || !topLines.isEmpty() || !psLines.isEmpty();
        if (!parsedAnything) {
            Log.w(LOG_TAG, "Privileged stats read produced nothing: "
                + output.substring(0, Math.min(120, output.length())));
        }
        return parsedAnything;
    }

    private void parseCpu(@NonNull List<String> lines) {
        if (lines.isEmpty()) return;
        long[] totals = new long[lines.size()];
        long[] idles = new long[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            String[] f = lines.get(i).split("\\s+");
            // f[0] = "cpu"/"cpuN", then user nice system idle iowait irq softirq ...
            long total = 0, idle = 0;
            for (int c = 1; c < f.length; c++) {
                try {
                    long v = Long.parseLong(f[c]);
                    total += v;
                    if (c == 4 || c == 5) idle += v;   // idle + iowait
                } catch (NumberFormatException ignored) { }
            }
            totals[i] = total;
            idles[i] = idle;
        }
        if (mPrevTotal != null && mPrevTotal.length == totals.length) {
            int[] cores = new int[Math.max(0, totals.length - 1)];
            for (int i = 0; i < totals.length; i++) {
                long dt = totals[i] - mPrevTotal[i];
                long di = idles[i] - mPrevIdle[i];
                int pct = dt > 0 ? (int) Math.round(100.0 * (dt - di) / dt) : 0;
                pct = Math.max(0, Math.min(100, pct));
                if (i == 0) mLatest.cpuPercent = pct;
                else cores[i - 1] = pct;
            }
            mLatest.corePercent = cores;
        }
        mPrevTotal = totals;
        mPrevIdle = idles;
    }

    private void parseMeminfo(@NonNull List<String> lines) {
        for (String line : lines) {
            String[] f = line.split(":");
            if (f.length < 2) continue;
            long kb = parseLeadingKb(f[1]);
            switch (f[0].trim()) {
                case "MemTotal": mLatest.memTotalKb = kb; break;
                case "MemFree": mLatest.memFreeKb = kb; break;
                case "MemAvailable": mLatest.memAvailKb = kb; break;
                case "Buffers": mLatest.buffersKb = kb; break;
                case "Cached": mLatest.cachedKb = kb; break;
                case "SwapTotal": mLatest.swapTotalKb = kb; break;
                case "SwapFree": mLatest.swapFreeKb = kb; break;
                default: break;
            }
        }
        if (mLatest.memTotalKb > 0 && mLatest.memAvailKb > 0) {
            mLatest.memUsedKb = Math.max(0, mLatest.memTotalKb - mLatest.memAvailKb);
        }
    }

    private void parseLoad(@Nullable String line) {
        if (line == null) return;
        String[] f = line.trim().split("\\s+");
        if (f.length >= 1) {
            try { mLatest.load1 = Double.parseDouble(f[0]); } catch (NumberFormatException ignored) { }
        }
    }

    /**
     * Merge CPU-heavy rows from toybox top with memory-heavy rows from ps. Top already samples CPU
     * over an interval on Android; an EMA makes subsequent card updates settle instead of jumping.
     * The union is capped so both CPU and memory sorting stay useful without exposing every task.
     */
    private void parseProcessRows(@NonNull List<String> psLines,
                                  @NonNull List<String> topLines) {
        // Never wipe good data. Backends report failure as an "Error: ..." string, so a failed read
        // arrives here as two empty lists — and the tail of this method assigns mLatest.top
        // unconditionally, which is what made the whole process list disappear.
        if (psLines.isEmpty() && topLines.isEmpty()) return;
        List<Proc> sampledCpu = parseTopRows(topLines);
        Map<Integer, ProcessIdentity> identities = parseProcessIdentities(psLines);
        Set<Integer> seen = new HashSet<>();
        List<Proc> smoothedCpu = new ArrayList<>();
        for (Proc proc : sampledCpu) {
            if (proc.pid < 0) continue;
            seen.add(proc.pid);
            double sampled = deviceCpuPercent(proc.cpu, mLatest.cores);
            double previous = mSmoothedProcessCpu.containsKey(proc.pid)
                ? mSmoothedProcessCpu.get(proc.pid) : sampled;
            double smoothed = previous * .68d + sampled * .32d;
            mSmoothedProcessCpu.put(proc.pid, smoothed);
            ProcessIdentity identity = identities.get(proc.pid);
            String name = identity == null ? proc.name : identity.name;
            long rssKb = identity == null || identity.rssKb <= 0 ? proc.rssKb : identity.rssKb;
            smoothedCpu.add(new Proc(proc.pid, name, smoothed, rssKb,
                isKernelProcessName(name, rssKb)));
        }
        smoothedCpu.sort((a, b) -> Double.compare(b.cpu, a.cpu));

        List<Proc> memory = new ArrayList<>();
        for (Map.Entry<Integer, ProcessIdentity> entry : identities.entrySet()) {
            int pid = entry.getKey();
            ProcessIdentity identity = entry.getValue();
            if (identity.rssKb <= 0) continue;
            double decayed = mSmoothedProcessCpu.containsKey(pid)
                ? mSmoothedProcessCpu.get(pid) * .68d : 0d;
            memory.add(new Proc(pid, identity.name, decayed, identity.rssKb,
                isKernelProcessName(identity.name, identity.rssKb)));
        }
        memory.sort((a, b) -> Long.compare(b.rssKb, a.rssKb));

        LinkedHashMap<Integer, Proc> selected = new LinkedHashMap<>();
        int perMetric = MAX_PROCESS_BUFFER / 2;
        for (int i = 0; i < Math.min(perMetric, smoothedCpu.size()); i++) {
            Proc proc = smoothedCpu.get(i);
            selected.put(proc.pid, proc);
        }
        for (int i = 0; i < Math.min(perMetric, memory.size()); i++) {
            Proc proc = memory.get(i);
            if (!selected.containsKey(proc.pid)) selected.put(proc.pid, proc);
        }
        seen.addAll(selected.keySet());
        mSmoothedProcessCpu.keySet().retainAll(seen);
        mLatest.top = mergeProcessRows(mLatest.top, selected.values());
    }

    /**
     * Rescale one of top's percentages onto the whole device.
     *
     * <p>toybox {@code top} reports {@code %CPU} against a single core, so its scale runs to
     * {@code 100 × cores} — the same convention as its own {@code 800%cpu} header line. The widget and
     * the card header read {@code /proc/stat}'s aggregate, which is already 0–100 for the whole
     * device. Left alone, the two disagree by a factor of the core count: a process at "22%" of one
     * core sat in a card whose header said the device was at 10%, which reads as the card contradicting
     * itself. Everything on screen now means the same thing by a percent.
     */
    static double deviceCpuPercent(double topPercent, int cores) {
        return cores > 1 ? topPercent / cores : topPercent;
    }

    /**
     * The list to show: the freshly selected rows, or the previous ones when this sample produced
     * nothing. Static and Android-free so the "keep what we had" rule is unit-testable.
     */
    @NonNull
    static List<Proc> mergeProcessRows(@NonNull List<Proc> previous,
                                       @NonNull java.util.Collection<Proc> selected) {
        return selected.isEmpty() ? previous : new ArrayList<>(selected);
    }

    private static final class ProcessIdentity {
        @NonNull final String name;
        final long rssKb;

        ProcessIdentity(@NonNull String name, long rssKb) {
            this.name = name;
            this.rssKb = rssKb;
        }
    }

    @NonNull
    private static Map<Integer, ProcessIdentity> parseProcessIdentities(
            @NonNull List<String> lines) {
        Map<Integer, ProcessIdentity> result = new HashMap<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.toUpperCase(Locale.ROOT).startsWith("PID")) continue;
            String[] fields = trimmed.split("\\s+", 3);
            if (fields.length < 3) continue;
            try {
                int pid = Integer.parseInt(fields[0]);
                result.put(pid, new ProcessIdentity(fields[1], parseMemoryKb(fields[2])));
            } catch (NumberFormatException ignored) { }
        }
        return result;
    }

    static boolean isKernelProcessName(@NonNull String rawName, long rssKb) {
        String name = rawName.toLowerCase(Locale.ROOT);
        if (name.startsWith("[") && name.endsWith("]")) return true;
        if (rssKb > 0) return false;
        return name.startsWith("kworker") || name.startsWith("ksoftirqd")
            || name.startsWith("migration/") || name.startsWith("irq/")
            || name.startsWith("rcu") || name.contains("memlat")
            || name.endsWith("events") || name.endsWith("events_unbound");
    }

    /** Parse toybox top output, including Android 16's fused {@code S[%CPU]} header. */
    @NonNull
    static List<Proc> parseTopRows(@NonNull List<String> lines) {
        List<Proc> procs = new ArrayList<>();
        int pidCol = -1, cpuCol = -1, rssCol = -1, cmdCol = -1;
        boolean inTable = false;
        for (String raw : lines) {
            String line = raw.replaceFirst("^\\s+", "");
            if (line.isEmpty()) continue;
            String upper = line.toUpperCase(Locale.ROOT);
            if (!inTable) {
                if (upper.contains("PID") && (upper.contains("CPU") || upper.contains("%CPU"))) {
                    // Android 16 toybox prints state and CPU as one header token even though rows
                    // contain two fields: "S[%CPU]". Split it before deriving column indexes.
                    String normalized = line.replace("S[%CPU]", "S %CPU")
                        .replace("S[CPU]", "S CPU");
                    String[] cols = normalized.trim().split("\\s+");
                    for (int i = 0; i < cols.length; i++) {
                        String c = cols[i].toUpperCase(Locale.ROOT);
                        if (c.equals("PID")) pidCol = i;
                        else if (c.contains("CPU")) cpuCol = i;
                        else if (c.equals("RES") || c.equals("RSS")) rssCol = i;
                        else if (c.startsWith("CMD") || c.equals("COMMAND") || c.equals("NAME") || c.equals("ARGS")) cmdCol = i;
                    }
                    inTable = true;
                }
                continue;
            }
            String[] cols = line.trim().split("\\s+");
            if (cmdCol < 0 || cmdCol >= cols.length) continue;
            double cpu = cpuCol >= 0 && cpuCol < cols.length ? parseDouble(cols[cpuCol]) : 0;
            long rssKb = rssCol >= 0 && rssCol < cols.length ? parseMemoryKb(cols[rssCol]) : 0;
            int pid = -1;
            if (pidCol >= 0 && pidCol < cols.length) {
                try { pid = Integer.parseInt(cols[pidCol]); } catch (NumberFormatException ignored) { }
            }
            String name = cols[cmdCol];
            int slash = name.lastIndexOf('/');
            if (slash >= 0) name = name.substring(slash + 1);
            if (name.isEmpty() || "top".equals(name) || "head".equals(name)) continue;
            procs.add(new Proc(pid, name, cpu, rssKb, isKernelProcessName(name, rssKb)));
            if (procs.size() >= MAX_PROCESS_BUFFER) break;
        }
        return procs;
    }

    private void readActivityManagerMemory() {
        try {
            ActivityManager am = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            if (mLatest.memTotalKb == 0) mLatest.memTotalKb = mi.totalMem / 1024;
            if (mLatest.memAvailKb == 0) mLatest.memAvailKb = mi.availMem / 1024;
            if (mLatest.memTotalKb > 0 && mLatest.memAvailKb > 0) {
                mLatest.memUsedKb = Math.max(0, mLatest.memTotalKb - mLatest.memAvailKb);
            }
        } catch (Exception e) {
            Log.w(LOG_TAG, "ActivityManager memory read failed: " + e);
        }
    }

    /** @return true when the CPU read actually produced data; hardened builds EACCES it. */
    private boolean readDirectFallback() {
        parseMeminfo(readFileLines("/proc/meminfo"));
        List<String> load = readFileLines("/proc/loadavg");
        if (!load.isEmpty()) parseLoad(load.get(0));
        List<String> stat = new ArrayList<>();
        for (String l : readFileLines("/proc/stat")) {
            if (l.startsWith("cpu")) stat.add(l);
        }
        parseCpu(stat);
        return !stat.isEmpty();
    }

    @NonNull
    private static List<String> readFileLines(@NonNull String path) {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            String line;
            while ((line = r.readLine()) != null) out.add(line);
        } catch (Exception e) {
            if (LOGGED_REFUSED_READS.add(path)) {
                Log.w(LOG_TAG, "Cannot read " + path + " (logged once per process): " + e);
            }
        }
        return out;
    }

    private static long parseLeadingKb(@NonNull String value) {
        String[] f = value.trim().split("\\s+");
        if (f.length == 0) return 0;
        try { return Long.parseLong(f[0]); } catch (NumberFormatException e) { return 0; }
    }

    private static double parseDouble(@NonNull String value) {
        try { return Double.parseDouble(value.replace("%", "")); } catch (NumberFormatException e) { return 0; }
    }

    private static long parseMemoryKb(@NonNull String raw) {
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) return 0;
        double multiplier = 1d;
        char suffix = value.charAt(value.length() - 1);
        if (suffix == 'K' || suffix == 'M' || suffix == 'G' || suffix == 'T') {
            value = value.substring(0, value.length() - 1);
            if (suffix == 'M') multiplier = 1024d;
            else if (suffix == 'G') multiplier = 1024d * 1024d;
            else if (suffix == 'T') multiplier = 1024d * 1024d * 1024d;
        }
        try {
            return Math.max(0L, Math.round(Double.parseDouble(value) * multiplier));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
