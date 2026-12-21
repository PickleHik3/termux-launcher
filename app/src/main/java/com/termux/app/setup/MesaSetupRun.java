package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallLog;
import com.termux.app.install.InstallRun;
import com.termux.app.wayland.MesaWaylandOverlay;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs {@link MesaFirstSetup} on the phone. Every start reports whether it installed the
 * bootstrap ({@link #start}); only such a start arms the step, and a final phase (done, given up)
 * is never left, so an app update or a later start never installs anything. Off the main thread it
 * checks the add-on and, when due, hands Mesa and the add-on to the install screen's runner
 * ({@link InstallRun}), whose notification shows it. Offline it waits for a network to come back;
 * while another install holds the package manager it checks again shortly. The Setup card reads
 * only what is stored, never the package database.
 */
public final class MesaSetupRun {

    private static final String LOG_TAG = "MesaSetupRun";

    /** The step's {@link MesaFirstSetup.Phase} name; absent for an install never armed. */
    static final String KEY_PHASE = "terl_mesa_setup_phase";
    /** The overlay's state at the last check ({@link MesaWaylandOverlay.State} name). */
    static final String KEY_OVERLAY = "terl_mesa_setup_overlay";
    /** When the last try failed, or absent. */
    static final String KEY_FAILED_AT = "terl_mesa_setup_failed_at";
    /** How many tries failed. */
    static final String KEY_TRIES = "terl_mesa_setup_tries";

    /** The longest a try may run: Mesa and its libraries are large on a slow line. */
    private static final long TIMEOUT_MS = 45L * 60L * 1000L;
    /** How soon to look again while another install holds the package manager. */
    private static final long BUSY_RECHECK_MS = 20_000L;

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final AtomicBoolean WATCHING = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "terl-mesa-setup");
        thread.setDaemon(true);
        return thread;
    });

    private MesaSetupRun() {}

    /**
     * A launcher start: arms the step when this start installed the bootstrap
     * ({@code installedBootstrapNow}), then checks. Cheap and silent for every install not armed.
     */
    public static void start(@NonNull Context context, boolean installedBootstrapNow) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (AppEdition.of(app.getPackageName()) != AppEdition.TERMUX) return;
        InstallRun runner = InstallRun.get(app);
        EXECUTOR.execute(() -> {
            SharedPreferences store = store(app);
            if (store == null) return;
            MesaFirstSetup.Phase stored = MesaFirstSetup.phaseOf(store.getString(KEY_PHASE, null));
            MesaFirstSetup.Phase phase = MesaFirstSetup.onStart(stored, installedBootstrapNow);
            if (phase != stored) store.edit().putString(KEY_PHASE, phase.name()).commit();
            if (phase == MesaFirstSetup.Phase.PENDING) checkAndTell(app, runner);
        });
    }

    /**
     * Asks for the graphics packages: the First time setup card's GUI apps row, once the flow has
     * finished. Arms a step never armed (or given up) and checks; a step already pending or done
     * is left as it is. Cheap and silent off the Termux edition. Main thread.
     */
    public static void arm(@NonNull Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (AppEdition.of(app.getPackageName()) != AppEdition.TERMUX) return;
        InstallRun runner = InstallRun.get(app);
        EXECUTOR.execute(() -> {
            SharedPreferences store = store(app);
            if (store == null) return;
            MesaFirstSetup.Phase stored = MesaFirstSetup.phaseOf(store.getString(KEY_PHASE, null));
            if (stored == MesaFirstSetup.Phase.NOT_ARMED || stored == MesaFirstSetup.Phase.GAVE_UP)
                store.edit().putString(KEY_PHASE, MesaFirstSetup.Phase.PENDING.name())
                    .remove(KEY_FAILED_AT).putInt(KEY_TRIES, 0).commit();
            checkAndTell(app, runner);
        });
    }

    /** What the Setup card says now, from what is stored; cheap enough for the main thread. */
    @NonNull
    public static MesaFirstSetup.CardState cardState(@NonNull Context context) {
        SharedPreferences store = store(context);
        return MesaFirstSetup.card(AppEdition.of(context.getPackageName()),
            MesaFirstSetup.phaseOf(store == null ? null : store.getString(KEY_PHASE, null)),
            RUNNING.get(), overlayOf(store == null ? null : store.getString(KEY_OVERLAY, null)));
    }

    /** What the running try downloads ("123 MB"), when its output said; null otherwise. Main thread. */
    @Nullable
    public static String downloadSize(@NonNull Context context) {
        if (!RUNNING.get()) return null;
        InstallRun runner = InstallRun.get(context);
        InstallJob job = runner.job();
        if (!runner.isRunning() || job == null || job.kind != InstallJob.Kind.GRAPHICS) return null;
        StringBuilder text = new StringBuilder();
        for (InstallLog.Line line : runner.snapshot().lines) text.append(line.text).append('\n');
        return MesaFirstSetup.downloadSize(text.toString());
    }

    /** Whoever shows what setup still has going looks again after it. */
    private static void checkAndTell(@NonNull Context app, @NonNull InstallRun runner) {
        try {
            check(app, runner);
        } finally {
            com.termux.app.setup.progress.SetupProgress.checkSoon(app);
        }
    }

    private static void recheck(@NonNull Context app, @NonNull InstallRun runner) {
        if (!RUNNING.get()) EXECUTOR.execute(() -> checkAndTell(app, runner));
    }

    private static void check(@NonNull Context app, @NonNull InstallRun runner) {
        SharedPreferences store = store(app);
        if (store == null || RUNNING.get()) return;
        MesaFirstSetup.Phase phase = MesaFirstSetup.phaseOf(store.getString(KEY_PHASE, null));
        if (phase != MesaFirstSetup.Phase.PENDING) return;
        MesaWaylandOverlay.Answer answer = MesaWaylandOverlay.check();
        store.edit().putString(KEY_OVERLAY, answer.state.name()).apply();
        boolean online = isOnline(app);
        boolean busy = runner.busy();
        MesaFirstSetup.Step step = MesaFirstSetup.next(AppEdition.of(app.getPackageName()), phase,
            prefixReady(), busy, answer.state, online, System.currentTimeMillis(),
            store.getLong(KEY_FAILED_AT, 0L));
        switch (step) {
            case DONE:
                store.edit().putString(KEY_PHASE, MesaFirstSetup.Phase.DONE.name()).apply();
                return;
            case WAIT:
                if (!online) watchNetwork(app, runner);
                else if (busy) EXECUTOR.schedule(() -> checkAndTell(app, runner), BUSY_RECHECK_MS, TimeUnit.MILLISECONDS);
                return;
            case INSTALL:
                break;
            default:
                return;
        }
        if (!RUNNING.compareAndSet(false, true)) return;
        MAIN.post(() -> {
            // Another install may have started since the check: wait behind it rather than queue.
            if (runner.isRunning()) {
                RUNNING.set(false);
                EXECUTOR.schedule(() -> checkAndTell(app, runner), BUSY_RECHECK_MS, TimeUnit.MILLISECONDS);
                return;
            }
            runner.start(InstallJob.of(InstallJob.Kind.GRAPHICS, MesaFirstSetup.command())
                .limit(TIMEOUT_MS)
                .then(ok -> EXECUTOR.execute(() -> afterTry(app, runner, store, ok))));
        });
    }

    /** Stores how a try went and what comes next. */
    private static void afterTry(@NonNull Context app, @NonNull InstallRun runner,
                                 @NonNull SharedPreferences store, boolean ok) {
        try {
            MesaWaylandOverlay.Answer after = MesaWaylandOverlay.check();
            int tries = store.getInt(KEY_TRIES, 0) + (ok && after.state == MesaWaylandOverlay.State.USE ? 0 : 1);
            MesaFirstSetup.Phase next = MesaFirstSetup.afterTry(ok, after.state, tries);
            SharedPreferences.Editor edit = store.edit()
                .putString(KEY_OVERLAY, after.state.name())
                .putString(KEY_PHASE, next.name())
                .putInt(KEY_TRIES, tries);
            // A try that left versions apart rests too: tlstore's next add-on may match.
            if (next == MesaFirstSetup.Phase.PENDING) edit.putLong(KEY_FAILED_AT, System.currentTimeMillis());
            else edit.remove(KEY_FAILED_AT);
            edit.commit();
            Logger.logInfo(LOG_TAG, "Mesa setup " + (ok ? "ran" : "failed") + "; add-on " + after.state
                + "; now " + next);
            if (next == MesaFirstSetup.Phase.PENDING && !isOnline(app)) watchNetwork(app, runner);
        } finally {
            RUNNING.set(false);
        }
    }

    /** The prefix's package manager can run: the bootstrap is in. */
    private static boolean prefixReady() {
        File bin = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        return new File(bin, "bash").canExecute()
            && (new File(bin, "pkg").canExecute() || new File(bin, "pacman").canExecute());
    }

    /** Some network reaches the internet: any kind, metered or not (the developer's decision). */
    private static boolean isOnline(@NonNull Context app) {
        ConnectivityManager connectivity = app.getSystemService(ConnectivityManager.class);
        if (connectivity == null) return true;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                NetworkCapabilities caps = connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
                return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            android.net.NetworkInfo info = connectivity.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Tries again once a network comes back; one watch at a time, dropped when it fires. */
    private static void watchNetwork(@NonNull Context app, @NonNull InstallRun runner) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        ConnectivityManager connectivity = app.getSystemService(ConnectivityManager.class);
        if (connectivity == null || !WATCHING.compareAndSet(false, true)) return;
        try {
            connectivity.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(@NonNull Network network) {
                    try {
                        connectivity.unregisterNetworkCallback(this);
                    } catch (RuntimeException ignored) {
                        // Already gone.
                    }
                    WATCHING.set(false);
                    recheck(app, runner);
                }
            });
        } catch (RuntimeException e) {
            WATCHING.set(false);
        }
    }

    @Nullable
    private static SharedPreferences store(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        return prefs == null ? null : prefs.getSharedPreferences();
    }

    /** A stored state name; never checked means missing. */
    @NonNull
    static MesaWaylandOverlay.State overlayOf(@Nullable String name) {
        if (name != null) {
            for (MesaWaylandOverlay.State state : MesaWaylandOverlay.State.values())
                if (state.name().equals(name)) return state;
        }
        return MesaWaylandOverlay.State.MISSING;
    }
}
