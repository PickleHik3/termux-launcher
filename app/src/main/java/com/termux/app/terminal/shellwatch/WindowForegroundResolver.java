package com.termux.app.terminal.shellwatch;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.terminal.TerminalWindowBar;
import com.termux.privileged.PrivilegedBackendManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resolves, per shell pid, what is running in the foreground of that pane so the window pills can
 * label themselves with the open file, the foreground process, or (when idle) the directory.
 *
 * Detection reads {@code /proc/<pid>/stat} (field tpgid) to find the pane's foreground process
 * group, then {@code /proc/<tpgid>/cmdline} for its name and arguments and {@code /proc/<tpgid>/stat}
 * again for its CPU time. The shells and what runs in them belong to the app's own uid, so the app
 * reads those files itself ({@link #readDirect}); only a foreground it cannot see (a program of
 * another uid that hidepid hides) sends the same reads through the privileged backend (Shizuku or
 * su/rish), and then no more than once per {@link #PRIVILEGED_MIN_INTERVAL_MS}. On Shizuku every
 * privileged command is a remote process with its own binder proxy and death registration, which is
 * why the direct read comes first. Results are cached; refreshes are throttled to one per
 * {@link #MIN_INTERVAL_MS}.
 *
 * <p>A shebang-launched tool (npm's {@code codex}, pip's console-script entry points, ...) reports
 * as its interpreter, not itself: the kernel rewrites argv to put {@code node} or {@code python}
 * first. {@link #unwrapInterpreter} recovers the intended name from the script path that follows.
 */
public final class WindowForegroundResolver implements ShellWatch.Foreground {

    /** What a pane's foreground currently is. */
    public static final class ForegroundInfo {
        /** Shell itself is in the foreground — the pane is idle; label with the directory. */
        public final boolean idle;
        /** Kernel pid of the foreground process-group leader; -1 when idle/unknown. */
        public final int foregroundPid;
        /** Foreground process basename, e.g. {@code codex}, {@code nvim}. Null when idle/unknown. */
        @Nullable public final String processName;
        /** Open file basename for editors, e.g. {@code config.toml}. Null otherwise. */
        @Nullable public final String openFile;
        /** Full foreground argv as read from procfs. Empty for idle/unknown panes. */
        @NonNull public final List<String> command;
        /**
         * Whether the foreground process burned enough CPU since the previous poll to count as
         * actively working. False for the first poll of a process, when there is no delta yet.
         */
        public final boolean working;
        /** Its CPU use since the previous poll, as a fraction of one core; -1 when unknown. */
        public final double cpuFraction;
        /** When this reading was taken, on the caller's clock. See {@link #isWorkingAsOf(long)}. */
        public final long atMs;
        /**
         * When the stretch {@link #cpuFraction} was measured over began — the previous poll — or
         * -1 when there was no previous reading to take a delta from.
         */
        public final long cpuSinceMs;

        ForegroundInfo(boolean idle, int foregroundPid, @Nullable String processName,
                       @Nullable String openFile, @NonNull List<String> command,
                       double cpuFraction, long atMs) {
            this(idle, foregroundPid, processName, openFile, command, cpuFraction, -1L, atMs);
        }

        ForegroundInfo(boolean idle, int foregroundPid, @Nullable String processName,
                       @Nullable String openFile, @NonNull List<String> command,
                       double cpuFraction, long cpuSinceMs, long atMs) {
            this.idle = idle;
            this.foregroundPid = foregroundPid;
            this.processName = processName;
            this.openFile = openFile;
            this.command = Collections.unmodifiableList(new ArrayList<>(command));
            this.cpuFraction = cpuFraction;
            this.working = cpuFraction >= WORKING_CPU_FRACTION;
            this.cpuSinceMs = cpuSinceMs;
            this.atMs = atMs;
        }

        /**
         * Whether this reading still says the pane is working.
         *
         * <p>{@link #working} is a CPU delta between two polls, and it is only true until something
         * measures otherwise. A reading that has stopped being refreshed — the privileged backend
         * went away mid-poll, or the poll never came back — must not go on asserting that a command
         * is running: that is a window pill left turning its ring over a shell that finished long
         * ago. Past {@link #WORKING_TTL_MS} the answer is no.
         */
        public boolean isWorkingAsOf(long nowMs) {
            return working && nowMs - atMs <= WORKING_TTL_MS;
        }

        /**
         * {@link #isWorkingAsOf(long)}, discounting a reading the user typed during. The CPU a
         * process spends handling keystrokes — an ssh session encrypting them and decrypting the
         * remote's redraws, a TUI repainting for each — is not a command working, but it is spread
         * over the whole stretch between two polls, and a grace measured from the last keystroke
         * cannot see it once the typing stops. A keystroke anywhere inside the measured stretch
         * makes the reading no evidence either way.
         *
         * @param lastInputMs when the user last wrote to the pane; {@code 0} or less when never.
         */
        public boolean isWorkingAsOf(long nowMs, long lastInputMs) {
            if (!isWorkingAsOf(nowMs)) return false;
            boolean typedDuring = lastInputMs > 0L && cpuSinceMs >= 0L
                && lastInputMs >= cpuSinceMs && lastInputMs <= atMs;
            return !typedDuring;
        }
    }

    /**
     * How long a {@code working} reading stands without being refreshed. Several poll intervals, so
     * an ordinary late poll does not blink the ring, but bounded, so a poll that never returns
     * cannot leave it turning for ever.
     */
    public static final long WORKING_TTL_MS = 6000L;

    /**
     * How much of one core the pane's foreground process has to be using to read as working.
     *
     * <p>This is the line between "a command is running" and "a command is doing something". An idle
     * editor, a {@code sleep}, and a TUI clock repainting once a second all sit far below it; an agent
     * streaming output, a build, and a test run all sit far above. It is also above the cost of
     * redrawing a full-screen TUI for each keystroke, which is what keeps typing from reading as work.
     */
    private static final double WORKING_CPU_FRACTION = 0.10d;

    /** Kernel clock ticks per second, i.e. the unit of the utime/stime fields of /proc/pid/stat. */
    private static final double CLOCK_TICKS_PER_SECOND = clockTicksPerSecond();

    public interface Listener {
        /** Called on the main thread when cached foreground data changed. */
        void onForegroundResolved();
    }

    private static final long MIN_INTERVAL_MS = 1500L;

    /**
     * The fastest the privileged fallback runs. Only a pane whose foreground the app cannot read
     * itself needs it, and its label and ring can afford a few seconds.
     */
    static final long PRIVILEGED_MIN_INTERVAL_MS = 5000L;

    /** Direct procfs reads run here, off the main thread. */
    private static final java.util.concurrent.Executor READER =
        java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "WindowForeground");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });

    /** How long one poll may be outstanding before the next one is allowed to go anyway. */
    private static final long IN_FLIGHT_TIMEOUT_MS = 8000L;

    /** One CPU-time reading for a foreground process, so the next poll can take a delta. */
    private static final class CpuSample {
        final int pid;
        final long ticks;
        final long atMs;

        CpuSample(int pid, long ticks, long atMs) {
            this.pid = pid;
            this.ticks = ticks;
            this.atMs = atMs;
        }
    }

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final Map<Integer, ForegroundInfo> mCache = new HashMap<>();
    /** Previous CPU reading per shell pid, keyed by shell so a new foreground resets the delta. */
    private final Map<Integer, CpuSample> mCpuSamples = new HashMap<>();
    @Nullable private final Listener mListener;

    private long mLastRunAt;
    /** When the privileged fallback last ran; touched on the reader thread only. */
    private volatile long mLastPrivilegedAt = Long.MIN_VALUE / 2;
    private boolean mInFlight;
    private long mInFlightSince;
    /** The wait for the reading: named, so a poll that only ever ends on its backstop shows. */
    @Nullable private com.termux.app.window.Hold mInFlightHold;

    public WindowForegroundResolver(@Nullable Listener listener) {
        mListener = listener;
    }

    @Nullable @Override
    public ForegroundInfo get(int pid) {
        return mCache.get(pid);
    }

    /**
     * Request a refresh for the given shell pids. No-op when a refresh is already in flight or the
     * throttle window has not elapsed. On completion, on the main thread, the listener fires only
     * if any cached entry changed.
     */
    @Override
    public void refresh(@NonNull List<Integer> pids, long nowMs) {
        if (pids.isEmpty()) return;
        // A backend that dies mid-call never completes its future, and the flag it left set would
        // stop every later poll — freezing the pills on whatever the last reading said. After the
        // timeout the call is abandoned rather than waited on; a late reply still just updates the
        // cache.
        if (mInFlight && nowMs - mInFlightSince < IN_FLIGHT_TIMEOUT_MS) return;
        if (nowMs - mLastRunAt < MIN_INTERVAL_MS) return;

        // Here a poll still in flight has been past its timeout: it is abandoned, not waited on.
        if (mInFlightHold != null) mInFlightHold.release(com.termux.app.window.Hold.BACKSTOP, null);
        mInFlightHold = com.termux.app.window.Hold.takeQuiet("foreground-poll", IN_FLIGHT_TIMEOUT_MS);
        mLastRunAt = nowMs;
        mInFlight = true;
        mInFlightSince = nowMs;
        List<Integer> asked = new ArrayList<>(pids);
        READER.execute(() -> {
            DirectRead direct = readDirect(asked, ProcSource.SYSTEM);
            Route route = route(direct.complete, nowMs - mLastPrivilegedAt);
            if (route == Route.DIRECT) {
                deliver(direct.output, asked, nowMs);
                return;
            }
            if (route == Route.WAIT) {
                // An incomplete direct reading would drop the hidden pane's label until the next
                // privileged round brought it back: a pill that flickers. Keep the cache instead.
                deliver(null, asked, nowMs);
                return;
            }
            PrivilegedBackendManager manager = PrivilegedBackendManager.getInstance();
            if (!manager.isPrivilegedAvailable()) {
                // No backend at all: the direct reading is the best there is.
                deliver(direct.output, asked, nowMs);
                return;
            }
            mLastPrivilegedAt = nowMs;
            manager.executeSharedReadCommand(buildCommand(asked)).whenComplete(
                (output, error) -> deliver(error == null ? output : null, asked, nowMs));
        });
    }

    /** Applies a reading on the main thread, where the cache is read, and ends the poll. */
    private void deliver(@Nullable String output, @NonNull List<Integer> asked, long nowMs) {
        mMainHandler.post(() -> {
            if (mInFlightHold != null) mInFlightHold.signal();
            mInFlight = false;
            boolean changed = output != null && applyOutput(output, asked, nowMs);
            if (changed && mListener != null) mListener.onForegroundResolved();
        });
    }

    /**
     * The program running in the foreground of shell {@code pid} right now, as argv, or an empty
     * list when the pane is idle or its foreground cannot be read. Read from the system at the
     * call, never from a resolver's cache: a saved session keeps what runs when it is saved, not
     * what the pills last showed.
     */
    @NonNull
    public static List<String> captureCommand(int pid) {
        return captureCommand(pid, ProcSource.SYSTEM);
    }

    @NonNull
    @VisibleForTesting
    public static List<String> captureCommand(int pid, @NonNull ProcSource fs) {
        List<Integer> asked = Collections.singletonList(pid);
        WindowForegroundResolver once = new WindowForegroundResolver(null);
        once.applyOutput(readDirect(asked, fs).output, asked, System.currentTimeMillis());
        ForegroundInfo info = once.get(pid);
        return info == null || info.idle ? Collections.<String>emptyList() : info.command;
    }

    /** Where one poll gets its reading. */
    enum Route { DIRECT, PRIVILEGED, WAIT }

    /**
     * A complete direct reading is always used. One that could not see a pane's foreground goes to
     * the privileged backend, unless that ran within {@link #PRIVILEGED_MIN_INTERVAL_MS}, in which
     * case this poll keeps the cache as it is.
     */
    @NonNull
    @VisibleForTesting
    static Route route(boolean directComplete, long sincePrivilegedMs) {
        if (directComplete) return Route.DIRECT;
        return sincePrivilegedMs >= PRIVILEGED_MIN_INTERVAL_MS ? Route.PRIVILEGED : Route.WAIT;
    }

    /** procfs as the app sees it; a seam for tests. */
    public interface ProcSource {
        /** The file's contents, or null when it is missing or refused. */
        @Nullable String read(@NonNull String path);

        /** The numeric entries of /proc the app can see. */
        @NonNull int[] pids();

        ProcSource SYSTEM = new ProcSource() {
            @Nullable
            @Override
            public String read(@NonNull String path) {
                try (java.io.FileInputStream in = new java.io.FileInputStream(path)) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(256);
                    byte[] buffer = new byte[4096];
                    int n;
                    while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                    return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                } catch (java.io.IOException | RuntimeException e) {
                    return null;
                }
            }

            @NonNull
            @Override
            public int[] pids() {
                String[] names = new java.io.File("/proc").list();
                if (names == null) return new int[0];
                int[] out = new int[names.length];
                int count = 0;
                for (String name : names) {
                    if (name.isEmpty() || !Character.isDigit(name.charAt(0))) continue;
                    int pid = parseInt(name);
                    if (pid > 0) out[count++] = pid;
                }
                return Arrays.copyOf(out, count);
            }
        };
    }

    /** A direct reading in {@link #buildCommand}'s output format, and whether it saw everything. */
    static final class DirectRead {
        @NonNull final String output;
        /** False when some pane's foreground process could not be read from here. */
        final boolean complete;

        DirectRead(@NonNull String output, boolean complete) {
            this.output = output;
            this.complete = complete;
        }
    }

    /**
     * What {@link #buildCommand}'s script prints, read by the app itself: one {@code pid|x|},
     * {@code pid|idle|} or {@code pid|fg|tpgid|argv} row per shell, then one {@code g|pgrp|ticks}
     * row per visible process in any of those foreground groups. The output goes through the same
     * {@link #applyOutput}, so both routes label a pane the same way.
     *
     * <p>Incomplete when a shell names a foreground group whose leader's cmdline cannot be read:
     * the leader runs as another uid (su, sudo) and hidepid hides it, or a command just exited.
     */
    @NonNull
    @VisibleForTesting
    static DirectRead readDirect(@NonNull List<Integer> pids, @NonNull ProcSource fs) {
        StringBuilder out = new StringBuilder();
        Set<Integer> groups = new HashSet<>();
        boolean complete = true;
        for (int pid : pids) {
            if (pid < 1) continue;
            String[] fields = statFields(fs.read("/proc/" + pid + "/stat"));
            if (fields == null) {
                out.append(pid).append("|x|\n");
                continue;
            }
            int tpgid = fields.length > 5 ? parseInt(fields[5]) : -1;
            if (tpgid < 1 || tpgid == pid) {
                out.append(pid).append("|idle|\n");
                continue;
            }
            String cmdline = fs.read("/proc/" + tpgid + "/cmdline");
            if (cmdline == null || cmdline.isEmpty()) complete = false;
            String argv = cmdline == null ? "" : cmdline.replace('\0', '\t').trim();
            groups.add(tpgid);
            out.append(pid).append("|fg|").append(tpgid).append('|').append(argv).append('\n');
        }
        if (!groups.isEmpty()) {
            for (int pid : fs.pids()) {
                String[] fields = statFields(fs.read("/proc/" + pid + "/stat"));
                if (fields == null || fields.length < 13) continue;
                int group = parseInt(fields[2]);
                if (!groups.contains(group)) continue;
                long utime = parseLong(fields[11]);
                long stime = parseLong(fields[12]);
                if (utime < 0 || stime < 0) continue;
                out.append("g|").append(group).append('|').append(utime + stime).append('\n');
            }
        }
        return new DirectRead(out.toString(), complete);
    }

    /**
     * The fields after {@code (comm)}, state first, or null when there is no stat. Split after the
     * last ") ", as the script does, so a comm holding spaces or parentheses cannot shift columns.
     */
    @Nullable
    private static String[] statFields(@Nullable String stat) {
        if (stat == null) return null;
        int close = stat.lastIndexOf(") ");
        if (close < 0) return null;
        String rest = stat.substring(close + 2).trim();
        return rest.isEmpty() ? null : rest.split("\\s+");
    }

    public void clear() {
        mCache.clear();
        mCpuSamples.clear();
    }

    @NonNull
    @VisibleForTesting
    static String buildCommand(@NonNull List<Integer> pids) {
        StringBuilder list = new StringBuilder();
        for (int pid : pids) {
            if (pid < 1) continue;
            if (list.length() > 0) list.append(' ');
            list.append(pid);
        }
        // POSIX/mksh-compatible. stat field parsing strips the "(comm)" prefix so a comm containing
        // spaces cannot shift the columns. Positional parameters past the ninth are braced — "$12" is
        // "$1" followed by a literal 2 in every POSIX shell. cmdline nulls become tabs for a
        // single-line payload, and it stays last on the line so an argument containing "|" is safe.
        //
        // Two kinds of line come back: one "pid|fg|tpgid|cmdline" (or "idle"/"x") per shell, then one
        // "g|pgrp|ticks" per process belonging to any of the foreground groups just found. The CPU
        // figure is summed from those rows rather than read off the group leader, because a leader that
        // is only waiting — "sh build.sh" while its child does the work — has no CPU of its own and
        // reported every wrapped command as idle. cutime/cstime cannot stand in: they are only filled
        // in once a child has been reaped.
        //
        // The group rows come from one "cat" over every /proc/<pid>/stat and a shell-side filter, not a
        // read per process: the kernel here has no /proc/<pid>/task/<pid>/children, and other-uid task
        // directories are not listable by the shell uid the privileged backend runs as, so walking the
        // tree is not available. Matching on pgrp is also the exact definition of the process group,
        // with no depth limit.
        return "groups=' '; for p in " + list + "; do "
            + "st=$(cat /proc/$p/stat 2>/dev/null); "
            + "if [ -z \"$st\" ]; then printf '%s|x|\\n' \"$p\"; continue; fi; "
            + "rest=${st##*) }; set -- $rest; tpgid=$6; "
            + "case \"$tpgid\" in ''|*[!0-9]*) printf '%s|idle|\\n' \"$p\"; continue;; esac; "
            + "if [ \"$tpgid\" = \"$p\" ] || [ \"$tpgid\" -lt 1 ]; then printf '%s|idle|\\n' \"$p\"; continue; fi; "
            + "cl=$(cat /proc/$tpgid/cmdline 2>/dev/null | tr '\\0' '\\t'); "
            + "groups=\"$groups$tpgid \"; "
            + "printf '%s|fg|%s|%s\\n' \"$p\" \"$tpgid\" \"$cl\"; "
            + "done; "
            + "if [ -n \"${groups# }\" ]; then "
            + "cat /proc/[0-9]*/stat 2>/dev/null | while read -r line; do "
            + "lrest=${line##*) }; set -- $lrest; "
            + "case \"$groups\" in *\" $3 \"*) "
            + "printf 'g|%s|%s\\n' \"$3\" \"$(( ${12} + ${13} ))\";; esac; "
            + "done; fi";
    }

    /** Returns true if the cache changed. */
    @VisibleForTesting
    boolean applyOutput(@NonNull String output, @NonNull List<Integer> asked, long nowMs) {
        String[] lines = output.split("\n");
        // Group rows are emitted after every shell row, so they are collected first: a shell's CPU
        // figure is the sum over its whole foreground group.
        Map<Integer, Long> groupTicks = new HashMap<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("g|")) continue;
            String[] parts = trimmed.split("\\|", 3);
            if (parts.length < 3) continue;
            int group = parseInt(parts[1]);
            long ticks = parseLong(parts[2]);
            if (group < 1 || ticks < 0) continue;
            Long running = groupTicks.get(group);
            groupTicks.put(group, running == null ? ticks : running + ticks);
        }

        Map<Integer, ForegroundInfo> next = new HashMap<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("g|")) continue;
            String[] parts = trimmed.split("\\|", 4);
            if (parts.length < 2) continue;
            Integer pid;
            try {
                pid = Integer.parseInt(parts[0].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            String kind = parts[1];
            if ("idle".equals(kind)) {
                mCpuSamples.remove(pid);
                next.put(pid, new ForegroundInfo(true, -1, null, null,
                    Collections.emptyList(), -1d, nowMs));
            } else if ("fg".equals(kind) && parts.length == 4) {
                int foregroundPid = parseInt(parts[2]);
                Long ticks = groupTicks.get(foregroundPid);
                CpuDelta cpu = cpuDelta(pid, foregroundPid, ticks == null ? -1L : ticks, nowMs);
                ForegroundInfo info = parseForeground(parts[3], foregroundPid, cpu, nowMs);
                if (info != null) next.put(pid, info);
            }
            // "x" (unreadable) leaves no entry so callers fall back to title/cwd.
        }
        // Entries for pids that were asked about but produced nothing readable are dropped, and so are
        // any left over from a shell that has since exited: the kernel reuses pids, and a stale entry
        // would hand a brand-new shell the foreground process of a dead one. Pids absent from `asked`
        // are still preserved, since this round simply did not cover them.
        boolean changed = false;
        for (Map.Entry<Integer, ForegroundInfo> entry : next.entrySet()) {
            if (!equalInfo(mCache.get(entry.getKey()), entry.getValue())) changed = true;
        }
        for (Integer pid : asked) {
            if (next.containsKey(pid)) continue;
            if (mCache.remove(pid) != null) changed = true;
            mCpuSamples.remove(pid);
        }
        mCache.putAll(next);
        return changed;
    }

    @Nullable
    private static ForegroundInfo parseForeground(@NonNull String payload, int foregroundPid,
                                                  @NonNull CpuDelta cpu, long atMs) {
        if (payload.isEmpty()) return null;
        String[] argv = payload.split("\t");
        String process = processName(argv);
        if (process == null) return null;
        String openFile = null;
        if (TerminalWindowBar.isEditor(process)) {
            for (int i = argv.length - 1; i >= 1; i--) {
                String arg = argv[i];
                if (arg.isEmpty() || arg.startsWith("-") || arg.startsWith("+")) continue;
                openFile = basename(arg);
                break;
            }
        }
        List<String> command = new ArrayList<>();
        Collections.addAll(command, argv);
        return new ForegroundInfo(false, foregroundPid, process, openFile, command, cpu.fraction,
            cpu.sinceMs, atMs);
    }

    /**
     * The program an argv runs, as the window chips name it: argv[0]'s lowercase basename, or the
     * script behind an interpreter or the privileged-lane relay. Null for an empty argv.
     */
    @Nullable
    public static String processName(@NonNull String[] argv) {
        if (argv.length == 0) return null;
        String process = basename(argv[0]);
        if (process.isEmpty()) return null;
        process = process.toLowerCase(Locale.ROOT);
        String wrapped = unwrapInterpreter(process, argv);
        if (wrapped == null) wrapped = unwrapLane(process, argv);
        return wrapped != null ? wrapped : process;
    }

    /** A foreground process's CPU use since the previous poll, and when that poll was. */
    private static final class CpuDelta {
        static final CpuDelta NONE = new CpuDelta(-1d, -1L);
        final double fraction;
        final long sinceMs;

        CpuDelta(double fraction, long sinceMs) {
            this.fraction = fraction;
            this.sinceMs = sinceMs;
        }
    }

    /**
     * CPU use of {@code foregroundPid} since this shell's previous poll, as a fraction of one core, or
     * -1 when there is no comparable previous reading — a first sighting, a different foreground
     * process than last time, an unreadable stat, or a sum that fell because a descendant was reaped
     * between polls. Reported rather than assumed to be zero: the caller's threshold treats unknown as
     * not-working, and one poll of latency at the start of a command is better than a wrong number.
     */
    @NonNull
    private CpuDelta cpuDelta(int shellPid, int foregroundPid, long ticks, long nowMs) {
        if (foregroundPid < 1 || ticks < 0) {
            mCpuSamples.remove(shellPid);
            return CpuDelta.NONE;
        }
        CpuSample previous = mCpuSamples.get(shellPid);
        mCpuSamples.put(shellPid, new CpuSample(foregroundPid, ticks, nowMs));
        if (previous == null || previous.pid != foregroundPid) return CpuDelta.NONE;
        long elapsedMs = nowMs - previous.atMs;
        // A counter that went backwards means the pid was reused; treat it as a new process.
        if (elapsedMs <= 0L || ticks < previous.ticks) return CpuDelta.NONE;
        double seconds = elapsedMs / 1000d;
        return new CpuDelta((ticks - previous.ticks) / CLOCK_TICKS_PER_SECOND / seconds,
            previous.atMs);
    }

    private static long parseLong(@NonNull String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static int parseInt(@NonNull String value) {
        long parsed = parseLong(value);
        return parsed < 0L || parsed > Integer.MAX_VALUE ? -1 : (int) parsed;
    }

    private static double clockTicksPerSecond() {
        try {
            long ticks = android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK);
            if (ticks > 0L) return ticks;
        } catch (Throwable ignored) {
        }
        return 100d;
    }

    /**
     * Scripting runtimes whose own comm/argv[0] names nothing a user asked for: a shebang line
     * rewrites argv to put the interpreter first, so {@code codex} (a {@code #!/usr/bin/env node}
     * script) reports as plain {@code node} — same pill, same icon, for every such tool. Shells are
     * deliberately excluded: their own glyph already names them, and a shell's argv is at least as
     * often {@code -c "..."} as a script path. Electron counts too: an app run on a shared Electron
     * (tlstore's terminal-browser execs Termux's {@code electron} with its own
     * {@code terminal-browser/cli/dist/main.js}) is named by its script, not by the runtime.
     */
    private static final Set<String> INTERPRETERS = new HashSet<>(Arrays.asList(
        "node", "nodejs", "bun", "deno", "python", "python3", "python2", "ruby", "perl", "php",
        "electron"));

    /**
     * The one interpreter flag confidently parseable without knowing the rest of the command line:
     * Python's {@code -m}, whose value is a module name to run — the identity itself, never a path
     * to open. Every other flag (an interpreter's own {@code -c}/{@code -e}/{@code --eval}/
     * {@code -p}/{@code --print}, or anything not recognized at all) takes {@link #unwrapInterpreter}
     * straight to bailing out: its value could just as easily be a code string or an unrelated flag
     * argument as a script path, and a wrong guess mislabels the pill worse than the plain
     * interpreter name it would otherwise show.
     */
    private static final String MODULE_FLAG = "-m";

    /** Path segments and bare filenames too generic to stand in for the tool that owns them. */
    private static final Set<String> GENERIC_ENTRYPOINT_NAMES = new HashSet<>(Arrays.asList(
        "index", "cli", "main", "app", "run", "start", "server", "__main__", "entry"));

    private static final Set<String> GENERIC_PATH_SEGMENTS = new HashSet<>(Arrays.asList(
        "bin", "dist", "build", "lib", "libexec", "out", "src", "scripts", ".bin", "node_modules"));

    /**
     * The real program a scripting runtime was told to run, or null when {@code interpreter} is not
     * one of {@link #INTERPRETERS}, or the one confidently-parseable shape below does not match.
     * Recognizes exactly two shapes of {@code argv[1]}: a bare script path — climbed from its
     * basename toward the tool's own name, so a path whose last segment already names the tool
     * ({@code bin/codex.js}) resolves on the first try, and a generic entrypoint
     * ({@code bin/cli.js}, {@code bin/index.js}) climbs past it and past the generic
     * {@code bin}/{@code dist}-style directory to the package directory beside it — or
     * {@link #MODULE_FLAG} followed by a module name. Anything else starting with {@code -} bails
     * out rather than guessing: an eval flag's value is code, not a name, and an argument after an
     * unrecognized flag could just as easily be that flag's own value as a script path.
     */
    /**
     * The tool a privileged-lane client is running: {@code tl-priv run <path> [args]} relays a
     * catalog binary that runs as shell, so the chip should name {@code btop}, not the relay.
     */
    @Nullable
    @VisibleForTesting
    static String unwrapLane(@NonNull String process, @NonNull String[] argv) {
        if (!process.equals("tl-priv") || argv.length < 3 || !argv[1].equals("run")) return null;
        String name = basename(argv[2]).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._+-]", "");
        return name.isEmpty() ? null : name;
    }

    @Nullable
    @VisibleForTesting
    static String unwrapInterpreter(@NonNull String interpreter, @NonNull String[] argv) {
        if (!INTERPRETERS.contains(interpreter) || argv.length < 2) return null;
        String first = argv[1];
        if (first.isEmpty()) return null;
        if (first.equals(MODULE_FLAG)) {
            if (argv.length < 3 || argv[2].isEmpty() || argv[2].startsWith("-")) return null;
            String normalized = argv[2].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._+-]", "");
            return normalized.isEmpty() ? null : normalized;
        }
        if (first.startsWith("-")) return null;
        String[] segments = first.split("/");
        for (int i = segments.length - 1; i >= 0; i--) {
            String segment = segments[i];
            if (segment.isEmpty()) continue;
            String candidate = i == segments.length - 1 ? stripScriptExtension(segment) : segment;
            String normalized = candidate.toLowerCase(Locale.ROOT);
            if (normalized.equals(interpreter) || normalized.startsWith("@")
                || GENERIC_ENTRYPOINT_NAMES.contains(normalized)
                || GENERIC_PATH_SEGMENTS.contains(normalized)) continue;
            String sanitized = normalized.replaceAll("[^a-z0-9._+-]", "");
            if (!sanitized.isEmpty()) return sanitized;
        }
        return null;
    }

    @NonNull
    private static String stripScriptExtension(@NonNull String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0) return filename;
        switch (filename.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "js": case "mjs": case "cjs": case "ts": case "tsx": case "jsx":
            case "py": case "rb": case "pl": case "php":
                return filename.substring(0, dot);
            default:
                return filename;
        }
    }

    @NonNull
    private static String basename(@NonNull String path) {
        String value = path.trim();
        int slash = value.lastIndexOf('/');
        if (slash >= 0) value = value.substring(slash + 1);
        return value;
    }

    /**
     * Compares the states callers render, not every field: {@code cpuFraction} is a fresh measurement
     * every poll, so including it would report a change — and repaint the bar — on every single poll.
     * The {@code working} flag it feeds is what the pills actually show.
     */
    private static boolean equalInfo(@Nullable ForegroundInfo a, @Nullable ForegroundInfo b) {
        if (a == null || b == null) return a == b;
        return a.idle == b.idle
            && a.foregroundPid == b.foregroundPid
            && a.working == b.working
            && equalStr(a.processName, b.processName)
            && equalStr(a.openFile, b.openFile)
            && a.command.equals(b.command);
    }

    private static boolean equalStr(@Nullable String a, @Nullable String b) {
        return a == null ? b == null : a.equals(b);
    }
}
