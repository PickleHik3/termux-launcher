package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decides how a model is loaded from the memory the phone has free right now: which accelerator,
 * how large a context window, which idle residents to evict for it, or that it cannot be loaded
 * without starving the home screen.
 *
 * <p>Every load goes through here, because a model that does not fit does not fail — it takes the
 * phone down with it. On a Nothing Phone 2 (11 GiB, about 5.8 GB free) gemma-4-e4b at the 32k
 * window the RAM tier used to pick drove free memory from 5.7 GB to 1.4 GB in twelve seconds and
 * kept going: the system killed everything else, thrashed swap, and the launcher stopped
 * answering. At 4k the same load fit with 2.6–3 GB to spare. A context window is the one knob that
 * turns a freeze into a working model, so the budget spends it.
 *
 * <p><b>The estimate.</b> When {@link TaiRuntimeHistory} holds measured drops for this model
 * file, accelerator and modality, the estimate is the typical recent drop (the median of the
 * ring) at the smallest measured window at or above the wanted one, plus 10% ({@code "measured"});
 * with samples only below it, a fit or the seed slope carries them up. It used to be the largest
 * drop, which on pong sat at the worst of a 2.1–3.2 GB spread for E4B on the GPU at 2048 and
 * refused it with 3.8–4.1 GB free. A load that runs past a typical estimate is stopped by the
 * runtime's watch at {@link #CRITICAL_FLOOR_BYTES}, not refused up front. Otherwise the estimate
 * is a seed from the model file ({@code "ratio"}): a fixed part plus a per-token part (the KV
 * cache), per accelerator, split into what the kernel can reclaim and what it cannot. With no
 * measurement to go on it errs high; fitted on pong:
 * <ul>
 *   <li>LiteRT GPU holds about three quarters of the file resident (weights uploaded to GPU
 *       buffers, which are ordinary RAM on a phone), none of it reclaimable. Measured: 2.4–4.2 GB
 *       at 4k for a 3.66 GB file across four runs; ~3.2 GB after LiteRT-LM 0.17.1.</li>
 *   <li>LiteRT CPU: 0.6 of the file (E4B's card puts its CPU RSS at 0.9 of the file at 2048
 *       tokens, E2B's at 0.67). The kernel can reclaim the mapped weights, but a CPU load
 *       allocates its KV cache and buffers at the first prefill, so the seed counts the resident
 *       figure and the meter keeps measuring until the first token.</li>
 *   <li>MNN loads its weights outright, none of it reclaimable.</li>
 *   <li>Per token: the file size divided by 19000 (some 190 KB for gemma-4-e4b, which matches
 *       its measured GPU slope); for MNN the architecture's own KV, layers x kv heads x head dim
 *       x 2 x 2 bytes, when {@code config.json} says what they are.</li>
 * </ul>
 *
 * <p><b>The floor.</b> What stays free for everything else is the user's choice of memory limits
 * ({@link MemoryMode}, carried on {@link Conditions}; see {@link #floorBytes}):
 * <ul>
 *   <li>{@link MemoryMode#RELAXED}, the default: a hold floor of {@link #HOLD_FLOOR_BYTES} for a
 *       load that stays resident and a peak floor of {@link #PEAK_FLOOR_BYTES} for a momentary one
 *       the runtime itself unloads within {@link #MOMENTARY_DEADLINE_MS}, the same on every RAM
 *       class. The 2026-10-04 E4B GPU director run on pong was admitted at an effective 512 MiB
 *       and did not freeze. The strict table this replaced (1 to 2 GiB by RAM class, swap and
 *       background penalties on top, a quarter margin on every seed estimate) refused E4B on the
 *       GPU on pong with "needs 5160 MB, 3552 available", where it was measured at ~3.2 GB.</li>
 *   <li>{@link MemoryMode#UNRESTRICTED}: no floor. The ladder still runs, so idle residents are
 *       evicted and the window shrinks first; where nothing fits, the load goes ahead anyway on the
 *       first accelerator tried at the floor window, and Android closes background apps to make
 *       room.</li>
 * </ul>
 * Neither mode adds a margin to the estimate beyond a measured one's 10% headroom. The
 * preflight's low-memory block applies in both.
 *
 * <p><b>The guard.</b> Admission plans on the typical load, so the runtime's watch
 * ({@link TaiPressureWatch}, polled in {@code :tai_runtime} only while something is resident, fast
 * while a model loads or generates) stops the model when MemAvailable falls under
 * {@link #CRITICAL_FLOOR_BYTES} or Android reports low memory: a generation is cancelled and the
 * model unloaded, and a native load, which cannot be interrupted, ends with the runtime process.
 * Unrestricted keeps only Android's signal.
 *
 * <p><b>The ladder.</b> At each step — first the requested accelerator at the wanted window, then
 * halving down to a 4k floor, then the next accelerator at the floor only — a load that fits with
 * what is free is taken as is; one that does not is retried with idle residents evicted in the
 * order the caller lists them (embeddings, then STT, then idle chat; never a busy one), taking the
 * shortest prefix that covers the shortfall; only then does the window shrink. The next
 * accelerator is tried only if it has a measured cost lower than the one just refused, or the
 * device has no GPU: for gemma-4 the CPU saves little or nothing in memory and costs 3-4 times
 * the time, so the answer to "does not fit" is a smaller model, which the caller walks. A LiteRT
 * file over 3 GB is never taken to the CPU as a fallback. The next accelerator is held to the
 * floor window, and a larger CPU window was the one configuration the calibration could not
 * survive (it took the phone's network down). An automatic GPU load is capped at 4k as well: 8k
 * cost ~0.8 GB more on pong and slowed decode from 10.5 to 9.8 tok/s, and both LiteRT-LM and
 * Gallery default GPU to 4096; an explicit window above that is honoured, subject to the budget.
 * An automatic LiteRT CPU load is capped at the floor too, because its runtime buffers are
 * allocated at the first prefill. A load whose process was killed last time is not repeated as it
 * was: that accelerator is held to half the window it died at. A load the runtime's watch stopped
 * for memory is not a crash: its accelerator is skipped for a short cooldown on automatic loads
 * ({@link Request#withHeldBack}), and its window is left alone.
 *
 * <p>Pure on purpose: no Android, so the numbers above are pinned by {@code TaiLoadBudgetTest}.
 */
public final class TaiLoadBudget {

    private static final long MIB = 1024L * 1024L;
    private static final long GIB = 1024L * MIB;

    /** The smallest window a chat model is loaded with; below it a load is refused instead. */
    public static final int FLOOR_CONTEXT = 4096;
    /** The largest window an automatic GPU load gets; an explicit setting may go above it. */
    public static final int GPU_AUTO_CONTEXT = 4096;
    /**
     * Relaxed peak floor: what a momentary load (the director, the reader, a cleanup pass) keeps
     * free. The runtime unloads it within {@link #MOMENTARY_DEADLINE_MS}, so it holds its memory for
     * about forty seconds and never grows; the 2026-10-04 E4B GPU director run was admitted at
     * an effective 512 MiB and did not freeze.
     */
    public static final long PEAK_FLOOR_BYTES = 512L * MIB;
    /** Relaxed hold floor: what a load that stays resident keeps free, a quarter gigabyte above the peak floor. */
    public static final long HOLD_FLOOR_BYTES = 768L * MIB;
    /**
     * How long a crash record left by Android's low-memory killer holds an accelerator off for automatic
     * loads: memory storms are transient, so a kill at the full window is retried once after this long,
     * and a second kill leaves a fresh record that re-arms the wait.
     */
    public static final long LOW_MEMORY_RECOVERY_MS = 5L * 60L * 1000L;
    /**
     * The hold floor is at least this share of physical RAM, one sixth: on the 11.68 GB Solana Saga a
     * 3.84 GB GPU load admitted at 5.55 GB available (the fixed floor needed 4.64) was followed by the
     * low-memory killer taking the runtime and the launcher, so it now keeps 1.95 GB free and needs 5.78.
     */
    public static final long HOLD_FLOOR_DIVISOR = 6L;
    /** The peak floor's share of physical RAM, one ninth (1.30 GB on the Saga), the hold floor's 2:3 ratio. */
    public static final long PEAK_FLOOR_DIVISOR = 9L;
    /**
     * Relaxed critical floor: where the runtime's watch stops a model that is loading or generating
     * ({@link TaiPressureWatch}). Under the peak floor, so idle residents are given up first; and one
     * fast poll ({@link TaiPressureWatch#POLL_BUSY_MS}) at the fastest load pong has shown — 5.7 to
     * 1.4 GB in twelve seconds, about 90 MB a poll — still stops it above Android's own low-memory
     * line there (315 MB), where the system starts killing apps to make room.
     */
    public static final long CRITICAL_FLOOR_BYTES = 448L * MIB;
    /** How long the runtime lets a momentary load live, counted from its start, before it unloads it itself. */
    public static final long MOMENTARY_DEADLINE_MS = 3L * 60L * 1000L;
    /** A LiteRT file larger than this is not taken to the CPU as a fallback accelerator. */
    public static final long LITERT_CPU_FALLBACK_MAX_FILE_BYTES = 3L * GIB;
    /** Added to the typical measured drop before it is used as the estimate. */
    public static final int MEASURED_HEADROOM_PERCENT = 10;
    /** File bytes per context token of KV cache. */
    static final long FILE_BYTES_PER_TOKEN_DIVISOR = 19_000L;
    /** The fixed part of a LiteRT CPU load, as a share of the file: E4B's card is 0.9 at 2048 tokens, E2B's 0.67. */
    static final int LITERT_CPU_FIXED_PERCENT = 60;

    public static final String SOURCE_MEASURED = "measured";
    public static final String SOURCE_RATIO = "ratio";

    private TaiLoadBudget() {
    }

    /**
     * Measured load costs by accelerator and window; {@code 0} when nothing was recorded. The
     * implementation owns the lookup ({@link TaiRuntimeHistory#lookup}): the nearest measured
     * window at or above the one asked, else a fit or the seed slope carried up from below.
     */
    public interface History {
        long measuredBytes(@NonNull String accelerator, int contextTokens);
    }

    public static final History NO_HISTORY = (accelerator, contextTokens) -> 0L;

    /** The user's memory limits (Settings, TAI, Advanced); see the class comment. */
    public enum MemoryMode {
        RELAXED("relaxed"),
        UNRESTRICTED("unrestricted");

        /** How the mode is stored and reported. */
        @NonNull public final String id;

        MemoryMode(@NonNull String id) {
            this.id = id;
        }

        /** The mode {@code id} names; anything else, {@code null} included, is {@link #RELAXED}. */
        @NonNull
        public static MemoryMode fromId(@Nullable String id) {
            return id != null && UNRESTRICTED.id.equals(id.trim()) ? UNRESTRICTED : RELAXED;
        }
    }

    /** What a floor depends on, read by the caller; see {@link #floorBytes}. */
    public static final class Conditions {
        public static final Conditions RELAXED = new Conditions(MemoryMode.RELAXED);
        public static final Conditions UNRESTRICTED = new Conditions(MemoryMode.UNRESTRICTED);

        @NonNull final MemoryMode mode;

        private Conditions(@NonNull MemoryMode mode) {
            this.mode = mode;
        }

        @NonNull
        public static Conditions of(@NonNull MemoryMode mode) {
            return mode == MemoryMode.UNRESTRICTED ? UNRESTRICTED : RELAXED;
        }
    }

    /**
     * What stays free for the rest of the phone: in {@link MemoryMode#RELAXED} the peak floor for a
     * momentary load and the hold floor for everything else; in {@link MemoryMode#UNRESTRICTED}
     * nothing. Each is a share of {@code physicalBytes} ({@link #HOLD_FLOOR_DIVISOR},
     * {@link #PEAK_FLOOR_DIVISOR}) with the fixed value as the minimum, which is also what an unknown
     * ({@code <= 0}) physical size gives. Policy values, not derived limits.
     */
    public static long floorBytes(boolean momentary, @NonNull Conditions conditions, long physicalBytes) {
        if (conditions.mode == MemoryMode.UNRESTRICTED) return 0L;
        long fixed = momentary ? PEAK_FLOOR_BYTES : HOLD_FLOOR_BYTES;
        if (physicalBytes <= 0L) return fixed;
        return Math.max(fixed, physicalBytes / (momentary ? PEAK_FLOOR_DIVISOR : HOLD_FLOOR_DIVISOR));
    }

    /**
     * Where the runtime's watch stops a busy model: {@link #CRITICAL_FLOOR_BYTES} with relaxed
     * limits; {@code 0} unrestricted, which leaves the watch only Android's low-memory signal.
     */
    public static long criticalFloorBytes(@NonNull Conditions conditions) {
        return conditions.mode == MemoryMode.UNRESTRICTED ? 0L : CRITICAL_FLOOR_BYTES;
    }

    /**
     * The comparison a plan made, as the event log and refusals quote it, in MiB:
     * {@code "needs 3482 MB + 768 MB floor = 4250 MB free, 4138 MB available"}.
     */
    @NonNull
    public static String needText(long estimatedBytes, long reserveBytes, long availableBytes) {
        return "needs " + estimatedBytes / MIB + " MB + " + reserveBytes / MIB + " MB floor = "
            + (estimatedBytes + reserveBytes) / MIB + " MB free, " + availableBytes / MIB + " MB available";
    }

    /** The cost of one load: what it adds to memory pressure, what it maps reclaimably, and where the figure came from. */
    public static final class Estimate {
        /** Bytes the load takes away from MemAvailable for as long as it is resident. */
        public final long nonReclaimableBytes;
        /** File-backed bytes the kernel can drop and MemAvailable already counts; informational. */
        public final long reclaimableBytes;
        /** {@link #SOURCE_MEASURED} or {@link #SOURCE_RATIO}. */
        @NonNull public final String source;

        Estimate(long nonReclaimableBytes, long reclaimableBytes, @NonNull String source) {
            this.nonReclaimableBytes = nonReclaimableBytes;
            this.reclaimableBytes = reclaimableBytes;
            this.source = source;
        }

        /** A typical recorded drop plus its headroom. */
        @NonNull
        public static Estimate measured(long typicalMeasuredBytes) {
            return new Estimate(typicalMeasuredBytes + typicalMeasuredBytes * MEASURED_HEADROOM_PERCENT / 100L, 0L, SOURCE_MEASURED);
        }

        @NonNull
        public static Estimate ratio(long nonReclaimableBytes, long reclaimableBytes) {
            return new Estimate(nonReclaimableBytes, reclaimableBytes, SOURCE_RATIO);
        }

        public boolean isMeasured() {
            return SOURCE_MEASURED.equals(source);
        }
    }

    /** The estimate for a load: the typical measured drop when history has one for this accelerator and window, else the seed. */
    @NonNull
    public static Estimate estimate(@NonNull String backend, @NonNull String accelerator, long fileBytes,
                                    boolean encoders, int contextTokens, @NonNull History history) {
        return estimate(backend, accelerator, fileBytes, encoders, contextTokens, history, 0L);
    }

    /** {@link #estimate(String, String, long, boolean, int, History)} with the architecture's KV bytes per token ({@code 0}: unknown). */
    @NonNull
    public static Estimate estimate(@NonNull String backend, @NonNull String accelerator, long fileBytes,
                                    boolean encoders, int contextTokens, @NonNull History history,
                                    long kvBytesPerToken) {
        long measured = history.measuredBytes(accelerator, contextTokens);
        if (measured > 0L) return Estimate.measured(measured);
        return Estimate.ratio(estimateBytes(backend, accelerator, fileBytes, encoders, contextTokens, kvBytesPerToken),
            reclaimableBytes(backend, accelerator, fileBytes));
    }

    /** The seed estimate of a load's new, non-reclaimable memory pressure, in bytes. */
    public static long estimateBytes(@NonNull String backend, @NonNull String accelerator, long fileBytes,
                                     boolean encoders, int contextTokens) {
        return estimateBytes(backend, accelerator, fileBytes, encoders, contextTokens, 0L);
    }

    /** {@link #estimateBytes(String, String, long, boolean, int)} with the architecture's KV bytes per token ({@code 0}: unknown). */
    public static long estimateBytes(@NonNull String backend, @NonNull String accelerator, long fileBytes,
                                     boolean encoders, int contextTokens, long kvBytesPerToken) {
        return seedFixedBytes(backend, accelerator, fileBytes, encoders)
            + seedSlopeBytes(backend, fileBytes, kvBytesPerToken) * Math.max(0, contextTokens);
    }

    /** The seed's window-independent part: weights and buffers, plus the encoders' share when there are any. */
    public static long seedFixedBytes(@NonNull String backend, @NonNull String accelerator, long fileBytes,
                                      boolean encoders) {
        long fixed;
        if (TaiModelSpec.BACKEND_MNN_LLM.equals(backend)) {
            fixed = fileBytes;
        } else if ("cpu".equals(accelerator)) {
            fixed = fileBytes / 100L * LITERT_CPU_FIXED_PERCENT;
        } else {
            fixed = fileBytes * 3L / 4L;
        }
        if (encoders) fixed += fileBytes / 10L;
        return fixed;
    }

    /**
     * The seed's bytes per context token: the architecture's KV for MNN when it is known, else the
     * file size divided by 19000, never less than one byte.
     */
    public static long seedSlopeBytes(@NonNull String backend, long fileBytes, long kvBytesPerToken) {
        if (TaiModelSpec.BACKEND_MNN_LLM.equals(backend) && kvBytesPerToken > 0L) return kvBytesPerToken;
        return Math.max(1L, fileBytes / FILE_BYTES_PER_TOKEN_DIVISOR);
    }

    /**
     * KV-cache bytes per token from an MNN model's architecture:
     * layers x kv heads x head dim x 2 (K and V) x 2 bytes (fp16), halved for {@code attention_mode}
     * 10 or 2 (8-bit KV). {@code 0} when the layers, heads or head size are not stated.
     */
    public static long kvBytesPerToken(@Nullable JSONObject config) {
        if (config == null) return 0L;
        long layers = firstLong(config, "num_hidden_layers", "layer_nums", "n_layer", "num_layers");
        long attentionHeads = firstLong(config, "num_attention_heads", "attention_heads", "n_head");
        long kvHeads = firstLong(config, "num_key_value_heads", "kv_heads", "key_value_heads", "n_kv_head");
        if (kvHeads <= 0L) kvHeads = attentionHeads;
        long headDim = firstLong(config, "head_dim", "attention_head_dim");
        if (headDim <= 0L) {
            long hidden = firstLong(config, "hidden_size", "n_embd");
            if (hidden > 0L && attentionHeads > 0L) headDim = hidden / attentionHeads;
        }
        if (layers <= 0L || kvHeads <= 0L || headDim <= 0L) return 0L;
        long bytes = layers * kvHeads * headDim * 2L * 2L;
        int mode = config.optInt("attention_mode", 8);
        return mode == 10 || mode == 2 ? bytes / 2L : bytes;
    }

    private static long firstLong(@NonNull JSONObject json, @NonNull String... names) {
        for (String name : names) {
            long value = json.optLong(name, 0L);
            if (value > 0L) return value;
        }
        return 0L;
    }

    /**
     * {@link #kvBytesPerToken(JSONObject)} for the package a model path points at: its
     * {@code config.json} (or the package directory), with {@code llm_config.json} beside it when
     * the architecture lives there. {@code 0} when neither is readable, which keeps {@code file/19000}.
     */
    public static long mnnKvBytesPerToken(@Nullable String modelPath) {
        if (modelPath == null || modelPath.trim().isEmpty()) return 0L;
        File path = new File(modelPath);
        File dir = path.isDirectory() ? path : path.getParentFile();
        if (dir == null) return 0L;
        for (String name : new String[] {"config.json", "llm_config.json"}) {
            File file = new File(dir, name);
            if (!file.isFile() || !file.canRead()) continue;
            try {
                long bytes = kvBytesPerToken(new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)));
                if (bytes > 0L) return bytes;
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    /** The file-backed part of a load the kernel can reclaim: the mapped weights of a LiteRT CPU load, nothing else. */
    public static long reclaimableBytes(@NonNull String backend, @NonNull String accelerator, long fileBytes) {
        if (TaiModelSpec.BACKEND_MNN_LLM.equals(backend)) return 0L;
        return "cpu".equals(accelerator) ? fileBytes : 0L;
    }

    public static final class Request {
        @NonNull final String backend;
        final long fileBytes;
        final boolean encoders;
        final long physicalBytes;
        final long availableBytes;
        @NonNull final List<String> accelerators;
        final int capContext;
        @Nullable final String crashedAccelerator;
        final int crashedContext;
        final boolean explicitContext;
        @NonNull final History history;
        @NonNull final List<TaiResidency.Entry> evictable;
        /** The runtime unloads this load itself within {@link #MOMENTARY_DEADLINE_MS}, so it keeps the peak floor. */
        final boolean momentary;
        /** The memory limits, which set the floors; {@link Conditions#RELAXED} unless the caller read them. */
        @NonNull final Conditions conditions;
        /** The architecture's KV bytes per token for an MNN model; {@code 0} keeps the file-size slope. */
        final long kvBytesPerToken;
        /** The device has no GPU path, so the other accelerator needs no measurement to be tried. */
        final boolean gpuless;
        /**
         * An accelerator this load may not use: a memory stop of this model on it is recent
         * ({@link TaiPressureWatch#heldBackAfterStop}). Skipped like one a load died on, but not
         * counted as one: the next accelerator still needs its own measured reason.
         */
        @Nullable final String heldBackAccelerator;
        /** How long ago that memory stop was, in ms; {@code 0} when unknown. Only reported with a skip. */
        final long heldBackAgeMs;
        /**
         * The caller named the accelerator rather than leaving it to the ladder. A crash record does
         * not skip it: it gets one try at the floor window.
         */
        final boolean explicitAccelerator;
        /**
         * The crash record is a low-memory kill ({@code exitReason} "low_memory"), and how long ago it was
         * in ms; {@code 0} when unknown. Once {@link #LOW_MEMORY_RECOVERY_MS} old, an automatic load sets it aside.
         */
        final boolean lowMemoryCrash;
        final long lowMemoryAgeMs;

        /**
         * @param accelerators       in the order to try them; one entry when the caller chose
         * @param capContext         the largest window wanted: the setting, the request, the RAM tier
         *                           and the model's own limit already applied
         * @param crashedAccelerator the accelerator of a load of this model whose process was killed
         *                           mid-load, or {@code null}
         * @param crashedContext     the window that load asked for; {@code 0} when unknown
         */
        public Request(@NonNull String backend, long fileBytes, boolean encoders, long physicalBytes,
                       long availableBytes, @NonNull List<String> accelerators, int capContext,
                       @Nullable String crashedAccelerator, int crashedContext) {
            this(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, false, NO_HISTORY, Collections.<TaiResidency.Entry>emptyList());
        }

        /**
         * @param explicitContext whether the user or the request set the window; an automatic one
         *                        is capped at {@link #GPU_AUTO_CONTEXT} on the GPU
         * @param history         measured load costs for this model on this device
         * @param evictable       idle residents this load may close, in eviction order; the caller
         *                        leaves out what the load replaces anyway (already credited to
         *                        {@code availableBytes}) and anything busy
         */
        public Request(@NonNull String backend, long fileBytes, boolean encoders, long physicalBytes,
                       long availableBytes, @NonNull List<String> accelerators, int capContext,
                       @Nullable String crashedAccelerator, int crashedContext, boolean explicitContext,
                       @NonNull History history, @NonNull List<TaiResidency.Entry> evictable) {
            this(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, false);
        }

        /** @param momentary whether the runtime unloads this load within {@link #MOMENTARY_DEADLINE_MS}, so it keeps the peak floor */
        public Request(@NonNull String backend, long fileBytes, boolean encoders, long physicalBytes,
                       long availableBytes, @NonNull List<String> accelerators, int capContext,
                       @Nullable String crashedAccelerator, int crashedContext, boolean explicitContext,
                       @NonNull History history, @NonNull List<TaiResidency.Entry> evictable, boolean momentary) {
            this(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                Conditions.RELAXED, 0L, false, null, 0L, false, false, 0L);
        }

        private Request(@NonNull String backend, long fileBytes, boolean encoders, long physicalBytes,
                        long availableBytes, @NonNull List<String> accelerators, int capContext,
                        @Nullable String crashedAccelerator, int crashedContext, boolean explicitContext,
                        @NonNull History history, @NonNull List<TaiResidency.Entry> evictable,
                        boolean momentary, @NonNull Conditions conditions, long kvBytesPerToken, boolean gpuless,
                        @Nullable String heldBackAccelerator, long heldBackAgeMs, boolean explicitAccelerator,
                        boolean lowMemoryCrash, long lowMemoryAgeMs) {
            this.momentary = momentary;
            this.backend = backend;
            this.fileBytes = fileBytes;
            this.encoders = encoders;
            this.physicalBytes = physicalBytes;
            this.availableBytes = availableBytes;
            this.accelerators = Collections.unmodifiableList(accelerators);
            this.capContext = capContext;
            this.crashedAccelerator = crashedAccelerator;
            this.crashedContext = crashedContext;
            this.explicitContext = explicitContext;
            this.history = history;
            this.evictable = Collections.unmodifiableList(evictable);
            this.conditions = conditions;
            this.kvBytesPerToken = kvBytesPerToken;
            this.gpuless = gpuless;
            this.heldBackAccelerator = heldBackAccelerator;
            this.heldBackAgeMs = heldBackAgeMs;
            this.explicitAccelerator = explicitAccelerator;
            this.lowMemoryCrash = lowMemoryCrash;
            this.lowMemoryAgeMs = lowMemoryAgeMs;
        }

        /** This request with the memory limits the caller read ({@link TaiMemInfo#conditions}), which set the floors. */
        @NonNull
        public Request withConditions(@NonNull Conditions newConditions) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                newConditions, kvBytesPerToken, gpuless, heldBackAccelerator, heldBackAgeMs, explicitAccelerator, lowMemoryCrash, lowMemoryAgeMs);
        }

        /** This request with an MNN model's architecture KV bytes per token ({@code 0}: unknown). */
        @NonNull
        public Request withKvBytesPerToken(long newKvBytesPerToken) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                conditions, newKvBytesPerToken, gpuless, heldBackAccelerator, heldBackAgeMs, explicitAccelerator, lowMemoryCrash, lowMemoryAgeMs);
        }

        /** This request with whether the device lacks a GPU path, which lets the other accelerator be tried unmeasured. */
        @NonNull
        public Request withGpuless(boolean newGpuless) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                conditions, kvBytesPerToken, newGpuless, heldBackAccelerator, heldBackAgeMs, explicitAccelerator, lowMemoryCrash, lowMemoryAgeMs);
        }

        /** This request with {@code accelerator} held back after a memory stop; {@code null} holds nothing back. */
        @NonNull
        public Request withHeldBack(@Nullable String accelerator) {
            return withHeldBack(accelerator, 0L);
        }

        /** {@link #withHeldBack(String)} with how long ago the memory stop was, which a refusal reports. */
        @NonNull
        public Request withHeldBack(@Nullable String accelerator, long ageMs) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                conditions, kvBytesPerToken, gpuless, accelerator, ageMs, explicitAccelerator, lowMemoryCrash, lowMemoryAgeMs);
        }

        /** This request with whether the crash record is a low-memory kill and how long ago it happened. */
        @NonNull
        public Request withLowMemoryCrash(boolean lowMemory, long ageMs) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                conditions, kvBytesPerToken, gpuless, heldBackAccelerator, heldBackAgeMs, explicitAccelerator,
                lowMemory, Math.max(0L, ageMs));
        }

        /**
         * This request with whether the caller named the accelerator. A named one is not skipped for
         * a crash record: it is tried once at the floor window.
         */
        @NonNull
        public Request withExplicitAccelerator(boolean explicit) {
            return new Request(backend, fileBytes, encoders, physicalBytes, availableBytes, accelerators, capContext,
                crashedAccelerator, crashedContext, explicitContext, history, evictable, momentary,
                conditions, kvBytesPerToken, gpuless, heldBackAccelerator, heldBackAgeMs, explicit, lowMemoryCrash, lowMemoryAgeMs);
        }
    }

    /** An accelerator the ladder passed over without comparing it, and why. */
    public static final class Skipped {
        public static final String HELD_BACK = "held_back";
        public static final String CRASHED = "crashed";
        /** A {@link #CRASHED} skip whose kill was Android's low-memory killer; automatic loads retry it later. */
        public static final String CRASHED_LOW_MEMORY = "crashed_low_memory";

        @NonNull public final String accelerator;
        /** {@link #HELD_BACK} or {@link #CRASHED}. */
        @NonNull public final String reason;
        /** For {@link #HELD_BACK}, how long ago the memory stop was in ms; {@code 0} when unknown. */
        public final long stoppedAgeMs;
        /** For {@link #CRASHED}, the window the killed load asked for. */
        public final int crashedContext;
        /** For {@link #CRASHED}, the smallest window a load may be given. */
        public final int floorContext;

        Skipped(@NonNull String accelerator, @NonNull String reason, long stoppedAgeMs, int crashedContext, int floorContext) {
            this.accelerator = accelerator;
            this.reason = reason;
            this.stoppedAgeMs = stoppedAgeMs;
            this.crashedContext = crashedContext;
            this.floorContext = floorContext;
        }

        /** The skip as a sentence for the log, e.g. "gpu skipped, killed while loading at 4096, half is under the 4096 floor". */
        @NonNull
        public String text() {
            if (HELD_BACK.equals(reason)) {
                return accelerator + " skipped, stopped for memory " + stoppedAgeMs / 1000L + " s ago";
            }
            if (CRASHED_LOW_MEMORY.equals(reason)) {
                return accelerator + " skipped, Android closed the runtime for memory while loading at "
                    + crashedContext + "; automatic loads try it again after "
                    + LOW_MEMORY_RECOVERY_MS / 60_000L + " min";
            }
            return accelerator + " skipped, killed while loading at " + crashedContext + ", half is under the "
                + floorContext + " floor";
        }
    }

    public static final class Plan {
        public final boolean fits;
        /**
         * The accelerator to load with. For a refusal, the one whose need it reports: of the
         * accelerators the ladder tried, the one that needed least at the floor window; the first
         * listed when none could be tried.
         */
        @Nullable public final String accelerator;
        /** The window the plan chose; for a refusal, the smallest window it tried. */
        public final int contextWindow;
        /** Non-reclaimable bytes the load is expected to take from MemAvailable. */
        public final long estimatedBytes;
        /** Where {@link #estimatedBytes} came from: {@link #SOURCE_MEASURED} or {@link #SOURCE_RATIO}. */
        @NonNull public final String estimateSource;
        /** File-backed bytes the load maps that the kernel can reclaim; not counted against the floor. */
        public final long reclaimableBytes;
        public final long availableBytes;
        /** What stays free for the rest of the phone: the peak or hold floor, {@code 0} when unrestricted. */
        public final long reserveBytes;
        /** Whether free memory was known; without it the plan is the floor, unmeasured. */
        public final boolean measured;
        /** Idle residents to close before this load, in order; empty when it fits as is. */
        @NonNull public final List<TaiResidency.Entry> evicted;
        /** It goes ahead only because the limits are unrestricted: free memory and evictions do not cover it. */
        public final boolean overcommitted;
        /** The accelerators the ladder passed over without comparing, in the order it met them. */
        @NonNull public final List<Skipped> skipped;
        /** Whether any rung was compared against free memory; {@code false} when every listed accelerator was skipped. */
        public final boolean compared;

        Plan(boolean fits, @Nullable String accelerator, int contextWindow, @NonNull Estimate estimate,
             long availableBytes, long reserveBytes, boolean measured, @NonNull List<TaiResidency.Entry> evicted) {
            this(fits, accelerator, contextWindow, estimate, availableBytes, reserveBytes, measured, evicted, false);
        }

        Plan(boolean fits, @Nullable String accelerator, int contextWindow, @NonNull Estimate estimate,
             long availableBytes, long reserveBytes, boolean measured, @NonNull List<TaiResidency.Entry> evicted,
             boolean overcommitted) {
            this(fits, accelerator, contextWindow, estimate, availableBytes, reserveBytes, measured, evicted,
                overcommitted, Collections.<Skipped>emptyList(), true);
        }

        Plan(boolean fits, @Nullable String accelerator, int contextWindow, @NonNull Estimate estimate,
             long availableBytes, long reserveBytes, boolean measured, @NonNull List<TaiResidency.Entry> evicted,
             boolean overcommitted, @NonNull List<Skipped> skipped, boolean compared) {
            this.fits = fits;
            this.accelerator = accelerator;
            this.contextWindow = contextWindow;
            this.estimatedBytes = estimate.nonReclaimableBytes;
            this.estimateSource = estimate.source;
            this.reclaimableBytes = estimate.reclaimableBytes;
            this.availableBytes = availableBytes;
            this.reserveBytes = reserveBytes;
            this.measured = measured;
            this.evicted = Collections.unmodifiableList(evicted);
            this.overcommitted = overcommitted;
            this.skipped = Collections.unmodifiableList(skipped);
            this.compared = compared;
        }

        /**
         * The crash record of this accelerator was a low-memory kill old enough to set aside, and this plan
         * loads that accelerator again.
         */
        public boolean retriedAfterLowMemory;

        @NonNull
        Plan withRetried(boolean retried) {
            retriedAfterLowMemory = retried;
            return this;
        }

        /** This plan with the rungs the ladder skipped and whether it compared any. */
        @NonNull
        Plan withSkips(@NonNull List<Skipped> newSkipped, boolean newCompared) {
            return new Plan(fits, accelerator, contextWindow,
                new Estimate(estimatedBytes, reclaimableBytes, estimateSource), availableBytes, reserveBytes, measured,
                evicted, overcommitted, newSkipped, newCompared);
        }

        /** Free memory a load of {@link #estimatedBytes} would need with nothing evicted: the floor included. */
        public long neededFreeBytes() {
            return estimatedBytes + reserveBytes;
        }

        /** {@link TaiLoadBudget#needText} for this plan: the estimate, the floor and what was free. */
        @NonNull
        public String needText() {
            return TaiLoadBudget.needText(estimatedBytes, reserveBytes, availableBytes);
        }

        /** Bytes the chosen evictions give back. */
        public long evictedBytes() {
            long total = 0L;
            for (TaiResidency.Entry entry : evicted) total += entry.bytes();
            return total;
        }
    }

    /** The smallest window this request may be given: the floor, or the model's own limit below it. */
    static int floor(int capContext) {
        return capContext > 0 ? Math.min(FLOOR_CONTEXT, capContext) : FLOOR_CONTEXT;
    }

    @NonNull
    public static Plan plan(@NonNull Request r) {
        int floor = floor(r.capContext);
        int cap = Math.max(floor, r.capContext);
        long reserve = floorBytes(r.momentary, r.conditions, r.physicalBytes);
        String first = r.accelerators.isEmpty() ? null : r.accelerators.get(0);
        List<TaiResidency.Entry> none = Collections.emptyList();
        if (r.availableBytes <= 0L || r.physicalBytes <= 0L || r.fileBytes <= 0L) {
            Estimate estimate = first == null ? Estimate.ratio(0L, 0L)
                : estimate(r.backend, first, r.fileBytes, r.encoders, floor, r.history, r.kvBytesPerToken);
            return new Plan(first != null, first, floor, estimate, r.availableBytes, reserve, false, none);
        }
        long spendable = r.availableBytes - reserve;
        // What the previous accelerator needed at its smallest window; the next one is held to beat it.
        long refusedNeed = Long.MAX_VALUE;
        boolean previousCrashed = false;
        // The first accelerator the ladder actually tried: where an unrestricted load goes when nothing fits.
        String firstTried = null;
        // Of the rungs refused at the floor, the one that needed least: what a refusal reports. Only
        // rungs the ladder tried count. Quoting one it skipped (E4B's CPU seed, which the 3 GB rule
        // never lets it reach) told the user a figure that was never the one compared.
        String refusedAccelerator = null;
        Estimate refusedEstimate = null;
        List<Skipped> skipped = new ArrayList<>();
        // A low-memory kill says nothing about the accelerator, only that memory was short then: once it
        // has recovered an automatic load evaluates that accelerator as if there were no record.
        boolean setAside = !r.explicitAccelerator && r.lowMemoryCrash && r.crashedAccelerator != null
            && r.lowMemoryAgeMs >= LOW_MEMORY_RECOVERY_MS;
        for (int i = 0; i < r.accelerators.size(); i++) {
            String accelerator = r.accelerators.get(i);
            if (accelerator.equals(r.heldBackAccelerator)) {
                skipped.add(new Skipped(accelerator, Skipped.HELD_BACK, r.heldBackAgeMs, 0, floor));
                continue;
            }
            if (i > 0 && !otherAcceleratorAllowed(r, accelerator, floor, refusedNeed, previousCrashed)) continue;
            previousCrashed = false;
            int limit = i == 0 ? cap : floor;
            if ("gpu".equals(accelerator) && !r.explicitContext) limit = Math.min(limit, GPU_AUTO_CONTEXT);
            // The CPU allocates its KV cache at the first prefill, past anything the budget sees at
            // load time: without a window someone chose, it gets the floor rather than the RAM tier.
            if ("cpu".equals(accelerator) && !r.explicitContext && TaiModelSpec.BACKEND_LITERT_LM.equals(r.backend)) {
                limit = Math.min(limit, FLOOR_CONTEXT);
            }
            if (!setAside && accelerator.equals(r.crashedAccelerator)) {
                int crashedAt = r.crashedContext > 0 ? r.crashedContext : cap;
                // A named accelerator is not walked past on a crash record: it gets one try at the floor.
                limit = r.explicitAccelerator ? Math.max(floor, Math.min(limit, crashedAt / 2))
                    : Math.min(limit, crashedAt / 2);
                if (limit < floor) {
                    previousCrashed = true;
                    skipped.add(new Skipped(accelerator, r.lowMemoryCrash ? Skipped.CRASHED_LOW_MEMORY : Skipped.CRASHED,
                        0L, crashedAt, floor));
                    continue;
                }
            }
            if (firstTried == null) firstTried = accelerator;
            for (int context = limit; ; context = Math.max(floor, context / 2)) {
                Estimate estimate = estimate(r.backend, accelerator, r.fileBytes, r.encoders, context, r.history, r.kvBytesPerToken);
                long need = estimate.nonReclaimableBytes;
                if (need <= spendable) {
                    return new Plan(true, accelerator, context, estimate, r.availableBytes, reserve, true, none)
                        .withSkips(skipped, true).withRetried(setAside && accelerator.equals(r.crashedAccelerator));
                }
                List<TaiResidency.Entry> evicted = evictions(need - spendable, r.evictable);
                if (evicted != null) {
                    return new Plan(true, accelerator, context, estimate, r.availableBytes, reserve, true, evicted)
                        .withSkips(skipped, true).withRetried(setAside && accelerator.equals(r.crashedAccelerator));
                }
                if (context == floor) {
                    refusedNeed = need;
                    if (refusedEstimate == null || need < refusedEstimate.nonReclaimableBytes) {
                        refusedAccelerator = accelerator;
                        refusedEstimate = estimate;
                    }
                    break;
                }
            }
        }
        // Unrestricted: nothing fits, so every idle resident goes and Android makes the rest of the room.
        // A crash record still holds: a load killed at the floor is not repeated, and with every
        // accelerator held back by one the load is refused.
        if (r.conditions.mode == MemoryMode.UNRESTRICTED && firstTried != null) {
            Estimate estimate = estimate(r.backend, firstTried, r.fileBytes, r.encoders, floor, r.history, r.kvBytesPerToken);
            return new Plan(true, firstTried, floor, estimate, r.availableBytes, reserve, true, allIdle(r.evictable), true)
                .withSkips(skipped, true).withRetried(setAside && firstTried.equals(r.crashedAccelerator));
        }
        if (refusedEstimate != null) {
            return new Plan(false, refusedAccelerator, floor, refusedEstimate, r.availableBytes, reserve, true, none)
                .withSkips(skipped, true);
        }
        Estimate untried = first == null ? Estimate.ratio(0L, 0L)
            : estimate(r.backend, first, r.fileBytes, r.encoders, floor, r.history, r.kvBytesPerToken);
        // Every listed accelerator was skipped: this estimate was never compared, and the plan says so.
        return new Plan(false, first, floor, untried, r.availableBytes, reserve, true, none)
            .withSkips(skipped, false);
    }

    /**
     * Whether the ladder may step to {@code accelerator} after the one before it was refused. Not
     * for a LiteRT file over 3 GB on the CPU (the caller walks its fallback model instead). Not
     * unless the device has no GPU, or the one before it could not be tried at all (a load killed
     * there), or this accelerator has a measured cost below the refused one's: the CPU is not the
     * cheaper rung for gemma-4, and an unmeasured guess is what kept choosing it.
     */
    private static boolean otherAcceleratorAllowed(@NonNull Request r, @NonNull String accelerator, int floor,
                                                   long refusedNeed, boolean previousCrashed) {
        if (TaiModelSpec.BACKEND_LITERT_LM.equals(r.backend) && "cpu".equals(accelerator)
                && r.fileBytes > LITERT_CPU_FALLBACK_MAX_FILE_BYTES) {
            return false;
        }
        if (r.gpuless || previousCrashed) return true;
        Estimate candidate = estimate(r.backend, accelerator, r.fileBytes, r.encoders, floor, r.history, r.kvBytesPerToken);
        return candidate.isMeasured() && candidate.nonReclaimableBytes < refusedNeed;
    }

    /**
     * The plan for a load with no window to shrink and no accelerator ladder — an embedding
     * interpreter, a speech model, an image run: it fits when its whole estimate leaves the hold
     * floor free, with idle residents evicted if that is what it takes. Otherwise it is refused, or,
     * unrestricted, goes ahead with every idle resident evicted. Unknown free memory gives the same unmeasured
     * go-ahead as {@link #plan}.
     */
    @NonNull
    public static Plan planFixed(@NonNull Estimate estimate, @NonNull String accelerator, long physicalBytes,
                                 long availableBytes, @NonNull List<TaiResidency.Entry> evictable,
                                 @NonNull Conditions conditions) {
        return planFixed(estimate, accelerator, physicalBytes, availableBytes, evictable, conditions, false);
    }

    /**
     * {@link #planFixed(Estimate, String, long, long, List, Conditions)} for a load that is unloaded within
     * {@link #MOMENTARY_DEADLINE_MS} of its last use when {@code momentary}: it leaves the peak floor free.
     */
    @NonNull
    public static Plan planFixed(@NonNull Estimate estimate, @NonNull String accelerator, long physicalBytes,
                                 long availableBytes, @NonNull List<TaiResidency.Entry> evictable,
                                 @NonNull Conditions conditions, boolean momentary) {
        long reserve = floorBytes(momentary, conditions, physicalBytes);
        List<TaiResidency.Entry> none = Collections.emptyList();
        if (availableBytes <= 0L || physicalBytes <= 0L) {
            return new Plan(true, accelerator, 0, estimate, availableBytes, reserve, false, none);
        }
        long need = estimate.nonReclaimableBytes;
        long spendable = availableBytes - reserve;
        if (need <= spendable) return new Plan(true, accelerator, 0, estimate, availableBytes, reserve, true, none);
        List<TaiResidency.Entry> evicted = evictions(need - spendable, evictable);
        if (evicted != null) return new Plan(true, accelerator, 0, estimate, availableBytes, reserve, true, evicted);
        boolean unrestricted = conditions.mode == MemoryMode.UNRESTRICTED;
        return new Plan(unrestricted, accelerator, 0, estimate, availableBytes, reserve, true,
            unrestricted ? allIdle(evictable) : none, unrestricted);
    }

    /** {@link #planFixed} with a seed estimate, nothing to evict and relaxed limits. */
    @NonNull
    public static Plan planFixed(long needBytes, @NonNull String accelerator, long physicalBytes, long availableBytes) {
        return planFixed(Estimate.ratio(needBytes, 0L), accelerator, physicalBytes, availableBytes,
            Collections.<TaiResidency.Entry>emptyList(), Conditions.RELAXED);
    }

    /**
     * The shortest prefix of {@code evictable} that gives back at least {@code shortfall}, or
     * {@code null} when the whole list would not. Busy residents are skipped even if listed.
     */
    @Nullable
    static List<TaiResidency.Entry> evictions(long shortfall, @NonNull List<TaiResidency.Entry> evictable) {
        if (shortfall <= 0L) return Collections.emptyList();
        ArrayList<TaiResidency.Entry> chosen = new ArrayList<>();
        long reclaimed = 0L;
        for (TaiResidency.Entry entry : evictable) {
            if (entry.busy || entry.kind == TaiResidency.Kind.RUNTIME) continue;
            chosen.add(entry);
            reclaimed += entry.bytes();
            if (reclaimed >= shortfall) return chosen;
        }
        return null;
    }

    /** Every resident in {@code evictable} that may be closed: what an unrestricted load past the budget gives up first. */
    @NonNull
    static List<TaiResidency.Entry> allIdle(@NonNull List<TaiResidency.Entry> evictable) {
        ArrayList<TaiResidency.Entry> idle = new ArrayList<>();
        for (TaiResidency.Entry entry : evictable) {
            if (!entry.busy && entry.kind != TaiResidency.Kind.RUNTIME) idle.add(entry);
        }
        return idle;
    }

    /** Standard phone RAM sizes, in GiB; a device is the smallest one its usable RAM fits under. */
    private static final int[] RAM_CLASSES_GIB = {2, 3, 4, 6, 8, 10, 12, 16, 18, 20, 24, 32, 48, 64};

    /**
     * The RAM a phone is sold with, from the RAM the kernel reports. The kernel keeps a carve-out,
     * so a 12 GB phone reports about 11 GiB and would fail a "12 GB" recommendation it meets.
     * Android's advertisedMem answers the same question but counts swap sold as RAM (RAM Booster),
     * which is how a 12 GB phone came to be sized as 16 GB.
     */
    public static long ramClassBytes(long totalMemBytes) {
        if (totalMemBytes <= 0L) return 0L;
        for (int gib : RAM_CLASSES_GIB) {
            if (totalMemBytes <= gib * GIB) return gib * GIB;
        }
        return totalMemBytes;
    }
}
