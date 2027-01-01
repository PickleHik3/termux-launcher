package com.termux.app.install;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.StatFs;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.environment.ShellEnvironmentUtils;
import com.termux.shared.shell.command.environment.UnixShellEnvironment;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.TermuxShellUtils;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The one install that runs at a time, owned by the app process rather than any page: a page
 * starts a job, the install screen and the notification watch it, and leaving the screen changes
 * nothing. apt and pacman each hold one lock, so a job asked for while another runs waits in line.
 *
 * <p>A job is a bash script ({@link InstallScript}) in a process group of its own ({@code setsid}),
 * its output appended to one log file, stdin closed so a command that would ask fails instead of
 * waiting. {@link #stop} ends the whole group. The started job is stored, so a launcher that died
 * mid-run comes back {@link State#INTERRUPTED} with the log of what got done.
 *
 * <p>Main thread API; the run itself, the log reading and the checks happen on one worker thread.
 */
public final class InstallRun {

    public enum State {
        IDLE, RUNNING,
        /** Exited 0 and its check passed. */
        DONE,
        /** Exited with an error, or its check failed. */
        FAILED,
        /** Stopped from the screen. */
        STOPPED,
        /** The launcher ended while it ran (found on the next start). */
        INTERRUPTED;

        public boolean ended() {
            return this == DONE || this == FAILED || this == STOPPED || this == INTERRUPTED;
        }
    }

    /** Told on the main thread when anything changed: the state, the queue, new output. */
    public interface Listener {
        @MainThread
        void onInstallChanged();
    }

    /** What a finished run did, for the summary card; -1 where it is not known. */
    public static final class Summary {
        public final long downloadedBytes;
        public final long spaceUsedBytes;
        public final long elapsedMs;
        public final int packages;

        Summary(long downloadedBytes, long spaceUsedBytes, long elapsedMs, int packages) {
            this.downloadedBytes = downloadedBytes;
            this.spaceUsedBytes = spaceUsedBytes;
            this.elapsedMs = elapsedMs;
            this.packages = packages;
        }
    }

    /** A job that did not finish, kept when another took its place. */
    public static final class Unfinished {
        @NonNull public final InstallJob job;
        public final long startedAtMs;
        /** How it stands: it failed, or the launcher closed before it was through. */
        @NonNull final State state;

        @androidx.annotation.VisibleForTesting
        public Unfinished(@NonNull InstallJob job, long startedAtMs, @NonNull State state) {
            this.job = job;
            this.startedAtMs = startedAtMs;
            this.state = state;
        }
    }

    /** Everything the screen draws, copied at once. */
    public static final class Snapshot {
        @NonNull public final State state;
        @Nullable public final InstallJob job;
        @NonNull public final List<InstallLog.Line> lines;
        /** Lines read since the run started, dropped ones included. */
        public final long added;
        @NonNull public final InstallLog.Step step;
        @Nullable public final String subject;
        public final int done;
        /** The batch's count as the screen shows it: 0 under two ({@link InstallLog.Reader#shownTotal}). */
        public final int total;
        public final int percent;
        @NonNull public final InstallLog.Failure failure;
        @NonNull public final List<InstallJob> queued;
        public final long startedAtMs;
        @Nullable public final Summary summary;
        /** Stop was asked for and the run has not ended yet. */
        public final boolean stopping;

        Snapshot(@NonNull State state, @Nullable InstallJob job, @NonNull InstallLog.Reader reader,
                 @NonNull List<InstallJob> queued, long startedAtMs, @Nullable Summary summary,
                 boolean stopping) {
            this.state = state;
            this.job = job;
            this.lines = reader.lines();
            this.added = reader.added();
            this.step = reader.step();
            this.subject = reader.subject();
            // An ended run that did not finish counts what got through, not what it was on.
            this.done = state.ended() && state != State.DONE ? reader.finished() : reader.done();
            this.total = reader.shownTotal();
            this.percent = reader.percent();
            this.failure = reader.failure();
            this.queued = queued;
            this.startedAtMs = startedAtMs;
            this.summary = summary;
            this.stopping = stopping;
        }
    }

    private static final String LOG_TAG = "InstallRun";
    private static final String TMP = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH;
    static final String SCRIPT_PATH = TMP + "/launcher-install.sh";
    static final String LOG_PATH = TMP + "/launcher-install.log";
    static final String PID_PATH = TMP + "/launcher-install.pid";
    /** Android's setsid: the run gets a process group of its own, which a stop ends whole. */
    private static final String SETSID = "/system/bin/setsid";
    /** How often the log is read for new output while a run goes. */
    private static final long POLL_MS = 300L;
    /** How long a stop waits after SIGTERM before it kills. */
    private static final long STOP_GRACE_MS = 5000L;
    /** How long an interrupted job ({@link InstallJob#interrupts}) may take to put things back. */
    private static final long INTERRUPT_GRACE_MS = 3L * 60L * 1000L;
    /** After that SIGTERM (which its put-back may ignore), how long before the kill. */
    private static final long INTERRUPT_KILL_MS = 30_000L;

    /** The running job's kind and label, stored while it runs: found on a start means it was cut off. */
    static final String KEY_RUNNING_KIND = "launcher_install_running_kind";
    static final String KEY_RUNNING_LABEL = "launcher_install_running_label";
    /** Its command, so "Try again" works after a restart; never stored for a job with a password. */
    static final String KEY_RUNNING_COMMAND = "launcher_install_running_command";
    /** What else "Try again" needs to be the same job: its key, its time limit, its gentle stop. */
    static final String KEY_RUNNING_KEY = "launcher_install_running_key";
    static final String KEY_RUNNING_LIMIT = "launcher_install_running_limit";
    static final String KEY_RUNNING_INTERRUPTS = "launcher_install_running_interrupts";
    /** The jobs in line, stored while they wait: found on a start, they never ran and are said to be unfinished. */
    static final String KEY_WAITING = "launcher_install_waiting";

    @SuppressLint("StaticFieldLeak") // the application context only
    @Nullable private static volatile InstallRun instance;

    @NonNull private final Context app;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @NonNull private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "launcher-install");
        thread.setDaemon(true);
        return thread;
    });
    @NonNull private final List<Listener> listeners = new ArrayList<>();
    @NonNull private final ConcurrentLinkedDeque<InstallJob> queue = new ConcurrentLinkedDeque<>();
    /** Jobs that did not finish and were followed by another; {@link #recall} brings one back. */
    @NonNull private final List<Unfinished> unfinished = new ArrayList<>();
    /** What stood in line when Stop was pressed: Try again brings it back, anything else lets it go. */
    @NonNull private final List<InstallJob> stoppedLine = new ArrayList<>();
    /** Whether there is a terminal to run a job in; the terminal's installer says. */
    @NonNull private BooleanSupplier terminalReady = () -> true;
    private final Object lock = new Object();

    // Main thread state.
    /** Written on the main thread; read anywhere ({@link #busy}). */
    @NonNull private volatile State state = State.IDLE;
    @Nullable private volatile InstallJob job;
    private long startedAtMs;
    @Nullable private Summary summary;
    private boolean notifyPending;
    private int screens;
    /** The run's process group, once its script recorded it; 0 before. */
    private volatile int group;
    private volatile boolean stopRequested;

    /** Fed on the worker, copied on the main thread; guarded by {@link #lock}. */
    @NonNull private InstallLog.Reader reader = new InstallLog.Reader(null);

    private InstallRun(@NonNull Context app) {
        this.app = app;
        listeners.add(new InstallNotice(app, this));
        SharedPreferences store = store(app);
        InstallJob.Kind cut = store == null ? null : InstallJob.Kind.of(store.getString(KEY_RUNNING_KIND, null));
        if (store != null && store.contains(KEY_WAITING)) {
            // Each its own moment: Home tells one from another by it.
            long now = System.currentTimeMillis();
            for (InstallJob never : waitingFrom(store.getString(KEY_WAITING, null))) {
                unfinished.add(new Unfinished(never, now++, State.INTERRUPTED));
            }
            store.edit().remove(KEY_WAITING).apply();
        }
        if (cut != null) {
            String label = store.getString(KEY_RUNNING_LABEL, "");
            String command = store.getString(KEY_RUNNING_COMMAND, "");
            String key = store.getString(KEY_RUNNING_KEY, "");
            InstallJob cutJob = InstallJob.of(cut, command == null ? "" : command)
                .named(label == null ? "" : label, key == null ? "" : key)
                .limit(store.getLong(KEY_RUNNING_LIMIT, 0L));
            job = store.getBoolean(KEY_RUNNING_INTERRUPTS, false) ? cutJob.interruptedToStop() : cutJob;
            state = State.INTERRUPTED;
            forgetRunning(store);
            worker.execute(() -> {
                // The cut-off script may hold a password; nothing runs it again.
                new File(SCRIPT_PATH).delete();
                InstallLog.Reader read = new InstallLog.Reader(null);
                String text = readTail(new File(LOG_PATH), 512 * 1024);
                if (text != null) read.feed(text);
                read.finish();
                main.post(() -> {
                    // A run started meanwhile has its own reader (with its secret); keep that one.
                    if (state != State.INTERRUPTED) return;
                    synchronized (lock) {
                        reader = read;
                    }
                    changed();
                });
            });
        }
    }

    /** Stores the line as it stands; a job with a password keeps its name but not its command. */
    private void keepWaiting() {
        SharedPreferences store = store(app);
        if (store == null) return;
        if (queue.isEmpty()) {
            store.edit().remove(KEY_WAITING).apply();
            return;
        }
        org.json.JSONArray jobs = new org.json.JSONArray();
        try {
            for (InstallJob waiting : queue) {
                jobs.put(new org.json.JSONObject().put("kind", waiting.kind.name()).put("label", waiting.label)
                    .put("key", waiting.key).put("command", waiting.secret == null ? waiting.command : "")
                    .put("limit", waiting.limitMs).put("interrupts", waiting.interrupts));
            }
        } catch (org.json.JSONException e) {
            return;
        }
        store.edit().putString(KEY_WAITING, jobs.toString()).apply();
    }

    @NonNull
    private static List<InstallJob> waitingFrom(@Nullable String stored) {
        List<InstallJob> jobs = new ArrayList<>();
        try {
            org.json.JSONArray read = new org.json.JSONArray(stored == null ? "[]" : stored);
            for (int i = 0; i < read.length(); i++) {
                org.json.JSONObject one = read.getJSONObject(i);
                InstallJob.Kind kind = InstallJob.Kind.of(one.optString("kind"));
                if (kind == null) continue;
                InstallJob job = InstallJob.of(kind, one.optString("command"))
                    .named(one.optString("label"), one.optString("key")).limit(one.optLong("limit"));
                jobs.add(one.optBoolean("interrupts") ? job.interruptedToStop() : job);
            }
        } catch (org.json.JSONException e) {
            Logger.logWarn(LOG_TAG, "Could not read the waiting installs");
        }
        return jobs;
    }

    private static void forgetRunning(@NonNull SharedPreferences store) {
        store.edit().remove(KEY_RUNNING_KIND).remove(KEY_RUNNING_LABEL).remove(KEY_RUNNING_COMMAND)
            .remove(KEY_RUNNING_KEY).remove(KEY_RUNNING_LIMIT).remove(KEY_RUNNING_INTERRUPTS).apply();
    }

    @MainThread
    @NonNull
    public static InstallRun get(@NonNull Context context) {
        if (instance == null) {
            Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            instance = new InstallRun(app);
        }
        return instance;
    }

    /** Whether a run holds the package manager now (the queue waits on it, and so does Mesa's first setup). */
    @MainThread
    public boolean isRunning() {
        return state == State.RUNNING;
    }

    /** Whether a run holds the package manager now; any thread (Mesa's first setup checks it off the main thread). */
    public boolean busy() {
        return state == State.RUNNING;
    }

    /** {@link #busy} for a caller off the main thread that has no run in hand; false before the first {@link #get}. */
    public static boolean isBusy() {
        InstallRun run = instance;
        return run != null && run.busy();
    }

    @MainThread
    @NonNull
    public State state() {
        return state;
    }

    /** The job running or last run, or null. */
    @MainThread
    @Nullable
    public InstallJob job() {
        return job;
    }

    /** When the job running or last run started. */
    @MainThread
    public long startedAtMs() {
        return startedAtMs;
    }

    /** Whether {@code job} is running or waiting in line. One that was told to stop is not: started again, it comes after that. */
    @MainThread
    public boolean holds(@NonNull InstallJob other) {
        if (state == State.RUNNING && !stopRequested && other.sameAs(job)) return true;
        for (InstallJob queued : queue) if (queued.sameAs(other)) return true;
        return false;
    }

    /** Whether a job of {@code kind} is running or waiting in line. From any thread. */
    public boolean holdsKind(@NonNull InstallJob.Kind kind) {
        InstallJob now = job;
        if (state == State.RUNNING && now != null && now.kind == kind) return true;
        for (InstallJob queued : queue) if (queued.kind == kind) return true;
        return false;
    }

    /**
     * Runs {@code next}, or puts it in line behind the running one. Asking for a job that is
     * already running or waiting changes nothing. True when it runs or waits now.
     */
    @MainThread
    public boolean start(@NonNull InstallJob next) {
        if (holds(next)) return true;
        if (state == State.RUNNING || !terminalReady.getAsBoolean()) {
            queue.add(next);
            keepWaiting();
            changed();
            return true;
        }
        launch(next);
        return true;
    }

    /** Whether there is a terminal to run a job in. Until there is, every job waits in line. */
    @MainThread
    public void setTerminalReady(@NonNull BooleanSupplier ready) {
        terminalReady = ready;
    }

    /** The terminal's own setup ended: what waited in line for it starts. */
    @MainThread
    public void onTerminalSettled() {
        if (state == State.RUNNING || !terminalReady.getAsBoolean()) return;
        InstallJob next = queue.poll();
        if (next != null) launch(next);
    }

    /** Whether the line stands still because there is no terminal yet. */
    @MainThread
    public boolean waitsForTerminal() {
        return state != State.RUNNING && !queue.isEmpty() && !terminalReady.getAsBoolean();
    }

    /** Takes {@code other} out of the line, or stops it where it runs; the others go on. */
    @MainThread
    public void cancel(@NonNull InstallJob other) {
        // It may wait behind its own first run, which was stopped and has not ended.
        boolean waited = queue.removeIf(other::sameAs);
        if (state == State.RUNNING && !stopRequested && other.sameAs(job)) {
            List<InstallJob> line = new ArrayList<>(queue);
            stop();
            stoppedLine.clear();
            for (InstallJob waits : line) start(waits);
        } else if (waited) {
            keepWaiting();
            changed();
        }
    }

    /** Stops the running job and drops the line behind it. */
    @MainThread
    public void stop() {
        if (state != State.RUNNING || stopRequested) return;
        stoppedLine.clear();
        stoppedLine.addAll(queue);
        queue.clear();
        keepWaiting();
        stopRequested = true;
        signalStop();
        changed();
    }

    /**
     * Sends the stop to the run's group, then the later, harder signals. Before the script has
     * recorded its group this does nothing; the worker calls it again once it reads the group.
     */
    @MainThread
    private void signalStop() {
        int g = group;
        InstallJob running = job;
        boolean gentle = running != null && running.interrupts;
        if (g > 1 && state == State.RUNNING) {
            signal(-g, gentle ? android.system.OsConstants.SIGINT : android.system.OsConstants.SIGTERM);
            main.postDelayed(() -> {
                if (state != State.RUNNING || group != g) return;
                if (!gentle) {
                    signal(-g, android.system.OsConstants.SIGKILL);
                    return;
                }
                signal(-g, android.system.OsConstants.SIGTERM);
                // A put-back that hangs and ignores TERM must not hold every later install.
                main.postDelayed(() -> {
                    if (state == State.RUNNING && group == g) signal(-g, android.system.OsConstants.SIGKILL);
                }, INTERRUPT_KILL_MS);
            }, gentle ? INTERRUPT_GRACE_MS : STOP_GRACE_MS);
        }
    }

    /** Whether {@link #retry} can run the last job again: it ended badly and its command is known. */
    @MainThread
    public boolean canRetry() {
        return (state == State.FAILED || state == State.STOPPED || state == State.INTERRUPTED)
            && job != null && !job.command.isEmpty();
    }

    /** Runs the last job again (its first step finishes what the last one left half-done). */
    @MainThread
    public void retry() {
        InstallJob again = job;
        if (!canRetry() || again == null) return;
        boolean cut = state == State.INTERRUPTED;
        List<InstallJob> line = new ArrayList<>(stoppedLine);
        if (!terminalReady.getAsBoolean()) {
            start(again);
            return;
        }
        launch(again);
        for (InstallJob waited : line) start(waited);
        if (!cut) return;
        // The launcher closed over all of them at once: one Try again picks them all up, in line.
        for (Unfinished kept : new ArrayList<>(unfinished)) {
            if (kept.state != State.INTERRUPTED || kept.job.command.isEmpty()) continue;
            unfinished.remove(kept);
            start(kept.job);
        }
    }

    /** The jobs that did not finish and were followed by another, oldest first. */
    @MainThread
    @NonNull
    public List<Unfinished> unfinished() {
        return new ArrayList<>(unfinished);
    }

    /** The job that runs once the current one ends, or null. */
    @MainThread
    @Nullable
    public InstallJob next() {
        return queue.peek();
    }

    /** Puts the last job in {@link #unfinished} if it needs the user and another is taking its place. */
    private void keepUnfinished() {
        if (job != null && (state == State.FAILED || state == State.INTERRUPTED)) {
            unfinished.add(new Unfinished(job, startedAtMs, state));
        }
    }

    /** Makes {@code kept} the last job again, so the install screen offers it; not while one runs. */
    @MainThread
    public void recall(@NonNull Unfinished kept) {
        if (state == State.RUNNING || !unfinished.remove(kept)) return;
        stoppedLine.clear();
        keepUnfinished();
        job = kept.job;
        startedAtMs = kept.startedAtMs;
        state = kept.state;
        summary = null;
        synchronized (lock) {
            // What it wrote went with the next job's log.
            reader = new InstallLog.Reader(null);
        }
        changed();
    }

    /** The install screen is showing (counted: a screen behind another may still be up). */
    @MainThread
    public void screenShown(boolean shown) {
        screens = Math.max(0, screens + (shown ? 1 : -1));
        changed();
    }

    /** Whether an install screen shows now: the notification stays out of its way. */
    @MainThread
    public boolean isScreenShown() {
        return screens > 0;
    }

    /** Puts a finished run away: the screen empties and its log goes. */
    @MainThread
    public void dismiss() {
        if (state == State.RUNNING || state == State.IDLE) return;
        stoppedLine.clear();
        state = State.IDLE;
        job = null;
        summary = null;
        synchronized (lock) {
            reader = new InstallLog.Reader(null);
        }
        worker.execute(() -> {
            //noinspection ResultOfMethodCallIgnored
            new File(LOG_PATH).delete();
        });
        changed();
    }

    @MainThread
    public void addListener(@NonNull Listener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    @MainThread
    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    @MainThread
    @NonNull
    public Snapshot snapshot() {
        synchronized (lock) {
            return new Snapshot(state, job, reader, new ArrayList<>(queue), startedAtMs, summary,
                state == State.RUNNING && stopRequested);
        }
    }

    /** The run's process group for the meters, or 0 while unknown or after it ended. */
    public int group() {
        return group;
    }

    /** The whole log as written, the password hidden. File work: off the main thread. */
    @WorkerThread
    @NonNull
    public String rawLog() {
        String text = readTail(new File(LOG_PATH), 512 * 1024);
        InstallJob j = job;
        String secret = j == null ? null : j.secret;
        if (text == null) return "";
        return secret == null || secret.isEmpty() ? text : text.replace(secret, InstallLog.REDACTED);
    }

    /** Puts the run in {@code shown} with {@code log} read, for pictures of the screen. */
    @VisibleForTesting
    @MainThread
    public void showForTest(@NonNull State shown, @Nullable InstallJob shownJob, @NonNull String log,
                     @Nullable Summary shownSummary, @NonNull List<InstallJob> waiting) {
        state = shown;
        job = shownJob;
        summary = shownSummary;
        queue.clear();
        queue.addAll(waiting);
        InstallLog.Reader read = new InstallLog.Reader(shownJob == null ? null : shownJob.secret);
        read.feed(log);
        if (shown.ended()) read.finish();
        synchronized (lock) {
            reader = read;
        }
        changed();
    }

    @VisibleForTesting
    public static void forgetForTest() {
        instance = null;
    }

    @MainThread
    private void launch(@NonNull InstallJob next) {
        stoppedLine.clear();
        keepUnfinished();
        for (int i = unfinished.size() - 1; i >= 0; i--) {
            InstallJob kept = unfinished.get(i).job;
            if (kept != null && next.settles(kept)) unfinished.remove(i);
        }
        job = next;
        state = State.RUNNING;
        summary = null;
        stopRequested = false;
        group = 0;
        startedAtMs = System.currentTimeMillis();
        synchronized (lock) {
            reader = new InstallLog.Reader(next.secret);
        }
        SharedPreferences store = store(app);
        if (store != null) {
            SharedPreferences.Editor edit = store.edit().putString(KEY_RUNNING_KIND, next.kind.name())
                .putString(KEY_RUNNING_LABEL, next.label)
                .putString(KEY_RUNNING_KEY, next.key)
                .putLong(KEY_RUNNING_LIMIT, next.limitMs)
                .putBoolean(KEY_RUNNING_INTERRUPTS, next.interrupts);
            if (next.secret == null) edit.putString(KEY_RUNNING_COMMAND, next.command);
            else edit.remove(KEY_RUNNING_COMMAND);
            edit.apply();
        }
        keepWaiting();
        Logger.logInfo(LOG_TAG, "Starting " + next);
        changed();
        worker.execute(() -> run(next));
    }

    @WorkerThread
    private void run(@NonNull InstallJob running) {
        long rxBefore = rxBytes();
        long freeBefore = freeBytes();
        long t0 = System.currentTimeMillis();
        int exit = -1;
        boolean started = false;
        boolean timedOut = false;
        File log = new File(LOG_PATH);
        java.lang.Process process = null;
        long offset = 0;
        try {
            File script = new File(SCRIPT_PATH);
            File parent = script.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("no tmp");
            //noinspection ResultOfMethodCallIgnored
            new File(PID_PATH).delete();
            try (FileOutputStream out = new FileOutputStream(script)) {
                out.write(InstallScript.of(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", PID_PATH,
                    running.command).getBytes(StandardCharsets.UTF_8));
            }
            if (!script.setExecutable(true, true)) throw new IOException("script not executable");
            try (FileOutputStream truncate = new FileOutputStream(log)) {
                truncate.getChannel().truncate(0);
            }
            List<String> argv = new ArrayList<>();
            if (new File(SETSID).canExecute()) argv.add(SETSID);
            argv.addAll(Arrays.asList(TermuxShellUtils.setupShellCommandArguments(SCRIPT_PATH, null)));
            HashMap<String, String> env = new TermuxShellEnvironment().getEnvironment(app, false);
            env.put(UnixShellEnvironment.ENV_PWD, TermuxConstants.TERMUX_HOME_DIR_PATH);
            ShellEnvironmentUtils.createHomeDir(env);
            ProcessBuilder builder = new ProcessBuilder(argv)
                .directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log));
            builder.environment().clear();
            builder.environment().putAll(env);
            process = builder.start();
            started = true;
            process.getOutputStream().close();
            long deadline = running.limitMs > 0 ? t0 + running.limitMs : Long.MAX_VALUE;
            while (!process.waitFor(POLL_MS, TimeUnit.MILLISECONDS)) {
                if (group == 0) {
                    group = readGroup();
                    // A Stop asked before the group was known sent nothing: send it now.
                    if (group > 1 && stopRequested) main.post(this::signalStop);
                }
                offset = readNew(log, offset);
                if (System.currentTimeMillis() > deadline && !timedOut) {
                    timedOut = true;
                    appendLine(log, "error: stopped after " + (running.limitMs / 60_000) + " minutes");
                    int g = group;
                    if (g > 1) signal(-g, android.system.OsConstants.SIGKILL);
                    else process.destroyForcibly();
                }
            }
            readNew(log, offset);
            exit = process.exitValue();
            // A stopped run's script is gone, but what it started (apt, dpkg) may still hold the
            // package lock; Try again right after must find it free. A job that puts things back
            // on Stop ends its own children.
            int g = group;
            if (stopRequested && !running.interrupts && g > 1) signal(-g, android.system.OsConstants.SIGKILL);
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Install could not run: " + e.getMessage());
            appendLine(log, "error: " + e.getMessage());
            // The screen says the log tells why: it has to show that line.
            readNew(log, offset);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (process != null && process.isAlive()) process.destroy();
        }
        synchronized (lock) {
            reader.finish();
        }
        boolean worked = started && exit == 0 && !stopRequested && !timedOut;
        if (worked && running.check != null) {
            try {
                worked = running.check.worked();
            } catch (RuntimeException e) {
                worked = false;
            }
        }
        long rxAfter = rxBytes();
        long freeAfter = freeBytes();
        int packages;
        synchronized (lock) {
            packages = reader.doneAll();
        }
        Summary done = new Summary(rxBefore < 0 || rxAfter < rxBefore ? -1 : rxAfter - rxBefore,
            freeBefore < 0 || freeAfter < 0 ? -1 : Math.max(0, freeBefore - freeAfter),
            System.currentTimeMillis() - t0, packages);
        //noinspection ResultOfMethodCallIgnored
        new File(SCRIPT_PATH).delete();
        boolean ok = worked;
        int code = exit;
        main.post(() -> ended(running, ok, code, done));
    }

    @MainThread
    private void ended(@NonNull InstallJob running, boolean worked, int exit, @NonNull Summary done) {
        state = stopRequested ? State.STOPPED : worked ? State.DONE : State.FAILED;
        summary = done;
        group = 0;
        SharedPreferences store = store(app);
        if (store != null) {
            forgetRunning(store);
        }
        Logger.logInfo(LOG_TAG, running + " ended " + state + " (exit " + exit + ")");
        if (running.effect != null) {
            try {
                running.effect.ended(worked);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "An install's follow-up failed", e);
            }
        }
        changed();
        InstallJob next = queue.poll();
        if (next != null) launch(next);
    }

    /** Reads what the log gained since {@code offset} into the reader; returns the new offset. */
    @WorkerThread
    private long readNew(@NonNull File log, long offset) {
        long length = log.length();
        if (length <= offset) return offset;
        try (RandomAccessFile in = new RandomAccessFile(log, "r")) {
            in.seek(offset);
            byte[] bytes = new byte[(int) Math.min(length - offset, 1024 * 1024)];
            in.readFully(bytes);
            // A UTF-8 sequence cut at the end waits for its rest.
            int end = utf8Boundary(bytes);
            String text = new String(bytes, 0, end, StandardCharsets.UTF_8);
            synchronized (lock) {
                reader.feed(text);
            }
            postChanged();
            return offset + end;
        } catch (IOException | RuntimeException e) {
            return offset;
        }
    }

    /** How many of {@code bytes} end on a whole UTF-8 character. */
    static int utf8Boundary(@NonNull byte[] bytes) {
        int n = bytes.length;
        for (int back = 1; back <= 3 && back <= n; back++) {
            int b = bytes[n - back] & 0xff;
            if ((b & 0xc0) == 0x80) continue; // a continuation byte: look further back
            int need = b >= 0xf0 ? 4 : b >= 0xe0 ? 3 : b >= 0xc0 ? 2 : 1;
            return need > back ? n - back : n;
        }
        return n;
    }

    /** New output: listeners hear of it at most once a {@link #POLL_MS}. Any thread. */
    private void postChanged() {
        main.post(() -> {
            if (notifyPending) return;
            notifyPending = true;
            main.postDelayed(() -> {
                notifyPending = false;
                changed();
            }, POLL_MS);
        });
    }

    @MainThread
    private void changed() {
        for (Listener listener : new ArrayList<>(listeners)) listener.onInstallChanged();
    }

    private static int readGroup() {
        try {
            String text = new String(Files.readAllBytes(new File(PID_PATH).toPath()), StandardCharsets.UTF_8).trim();
            int pid = Integer.parseInt(text);
            return pid > 1 ? pid : 0;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static void signal(int target, int sig) {
        try {
            android.system.Os.kill(target, sig);
        } catch (android.system.ErrnoException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not signal the install: " + e.getMessage());
        }
    }

    private static void appendLine(@NonNull File log, @NonNull String line) {
        try (FileOutputStream out = new FileOutputStream(log, true)) {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
            // Nowhere to say it.
        }
    }

    /** Bytes the app has received, all networks; -1 where the counter is not offered. */
    private static long rxBytes() {
        long rx = TrafficStats.getUidRxBytes(Process.myUid());
        return rx == TrafficStats.UNSUPPORTED ? -1 : rx;
    }

    /** Free bytes on the prefix's disk; -1 when it cannot be read. */
    private static long freeBytes() {
        try {
            return new StatFs(TermuxConstants.TERMUX_PREFIX_DIR_PATH).getAvailableBytes();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** The last {@code max} bytes of {@code file} as text, or null. */
    @Nullable
    static String readTail(@NonNull File file, int max) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            int size = (int) Math.min(length, max);
            byte[] bytes = new byte[size];
            in.seek(length - size);
            in.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static SharedPreferences store(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        return prefs == null ? null : prefs.getSharedPreferences();
    }
}
