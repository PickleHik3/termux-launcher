package com.termux.app.x11;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.LinuxLentCheck;
import com.termux.app.wayland.WaylandAppRunner;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.environment.UnixShellEnvironment;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.TermuxShellUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The short graphics check that ends "Set up Linux apps": the graphics test script's
 * {@code --lent-only} run (no installs, no scored test), then the best-ranked way that proved
 * itself becomes the pick ({@link GraphicsCheckPolicy}). It runs in the background, one at a time,
 * and every failure is quiet: the answer is then "nothing proved itself" and the pick stays.
 */
public final class GuiAppsGraphicsCheck {

    private static final String LOG_TAG = "GuiAppsGraphicsCheck";
    /** Three ways at about half a minute each, with the window host starting first. */
    static final long TIMEOUT_MS = 240_000L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "gui-apps-graphics-check");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean sRunning;

    private GuiAppsGraphicsCheck() {}

    private static volatile boolean sArmed;
    private static volatile long sArmedAt;
    private static volatile boolean sHomeInFront;
    private static final long RETRY_MS = 10_000L;

    /**
     * Done was tapped: the check runs once the home screen is in front and the install is done
     * (a running benchmark counts as an install: it keeps the home screen to itself).
     */
    @MainThread
    public static void arm(@NonNull Context context) {
        sArmed = true;
        sArmedAt = android.os.SystemClock.elapsedRealtime();
        poke(context.getApplicationContext());
    }

    /** The home screen came to the front or left it (TermuxActivity's resume and pause). */
    @MainThread
    public static void onHome(@NonNull Context context, boolean front) {
        sHomeInFront = front;
        GraphicsBenchmarkOnHome.onHome(context.getApplicationContext(), front);
        if (front && sArmed) poke(context.getApplicationContext());
    }

    @MainThread
    private static void poke(@NonNull Context app) {
        InstallRun run = InstallRun.get(app);
        // Running or waiting behind another job: the check waits for both.
        boolean installing = run.holdsKind(InstallJob.Kind.LINUX_APPS)
            || run.holdsKind(InstallJob.Kind.GRAPHICS_TEST);
        long now = android.os.SystemClock.elapsedRealtime();
        sArmedAt = GraphicsCheckPolicy.armedAt(sArmedAt, now, installing);
        if (sArmed && GraphicsCheckPolicy.armLapsed(sArmedAt, now)) sArmed = false;
        switch (GraphicsCheckPolicy.next(sArmed, sHomeInFront, sRunning, installing)) {
            case RUN:
                sArmed = false;
                start(app, answer -> {
                    try {
                        notice(app, answer);
                    } catch (RuntimeException e) {
                        Logger.logWarn(LOG_TAG, "The notice did not show: " + e);
                    }
                });
                break;
            case RETRY:
                MAIN.postDelayed(() -> poke(app), RETRY_MS);
                break;
            default:
                // Still installing with Settings in front: keep the window fresh until it is done.
                if (sArmed && installing) MAIN.postDelayed(() -> poke(app), RETRY_MS);
                break;
        }
    }

    /** Whether the home screen is in front now. */
    @MainThread
    static boolean homeInFront() {
        return sHomeInFront;
    }

    /**
     * A Graphics page benchmark ended on the home screen: sets the pick when a way proved itself and
     * the pick is automatic, and says what happened in one plain line. Quiet on any failure.
     */
    static void afterBenchmark(@NonNull Context context, boolean finished, boolean interrupted) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            GraphicsCheckPolicy.Answer answer = GraphicsCheckPolicy.nothing();
            try {
                answer = GraphicsCheckPolicy.afterBenchmark(finished, interrupted, LinuxDisplayBackend.current(app),
                    rankedIds(app), provenNow(app));
            } catch (Throwable e) {
                Logger.logWarn(LOG_TAG, "The benchmark's answer could not be read: " + e);
            }
            finish(app, answer, told -> {
                try {
                    notice(app, told, true);
                } catch (RuntimeException e) {
                    Logger.logWarn(LOG_TAG, "The notice did not show: " + e);
                }
            });
        });
    }

    /** One plain sentence on the home screen; nothing when the check had nothing to say. */
    private static void notice(@NonNull Context app, @NonNull GraphicsCheckPolicy.Answer answer) {
        notice(app, answer, false);
    }

    /** {@code benchmark}: a Graphics page benchmark ended, which also says when graphics stay as they were. */
    private static void notice(@NonNull Context app, @NonNull GraphicsCheckPolicy.Answer answer, boolean benchmark) {
        if (answer.kind == GraphicsCheckPolicy.Kind.PICKED) {
            X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(answer.profile);
            if (profile == null) return;
            int name;
            switch (profile) {
                case TURNIP_ZINK: name = R.string.settings_x11_gpu_profile_turnip_zink; break;
                case VIRGL: name = R.string.settings_x11_gpu_profile_virgl; break;
                case VIRGL_ANGLE: name = R.string.settings_x11_gpu_profile_virgl_angle; break;
                default: name = R.string.settings_x11_gpu_profile_vulkan_wrapper; break;
            }
            com.termux.app.notice.AppNotice.show(app, app.getString(R.string.settings_gui_apps_check_picked,
                app.getString(name), app.getString(R.string.settings_x11_gpu_battery_pill)), benchmark);
        } else if (answer.kind == GraphicsCheckPolicy.Kind.NOTHING) {
            com.termux.app.notice.AppNotice.show(app, R.string.settings_gui_apps_check_nothing);
        } else if (answer.kind == GraphicsCheckPolicy.Kind.INTERRUPTED) {
            com.termux.app.notice.AppNotice.show(app, R.string.settings_x11_gpu_bench_interrupted, true);
        } else if (benchmark && answer.kind == GraphicsCheckPolicy.Kind.QUIET) {
            com.termux.app.notice.AppNotice.show(app, R.string.settings_x11_gpu_bench_unchanged, true);
        }
    }

    /**
     * Runs the check in the background and calls {@code done} on the main thread with the answer; a
     * check already running is not started twice ({@code done} is then not called). Main thread.
     */
    @MainThread
    private static void start(@NonNull Context context, @NonNull Consumer<GraphicsCheckPolicy.Answer> done) {
        if (sRunning) return;
        sRunning = true;
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                begin(app, done);
            } catch (Throwable e) {
                Logger.logWarn(LOG_TAG, "The graphics check stopped: " + e);
                finish(app, GraphicsCheckPolicy.nothing(), done);
            }
        });
    }

    @WorkerThread
    private static void begin(@NonNull Context app, @NonNull Consumer<GraphicsCheckPolicy.Answer> done) {
            LinuxDisplayBackend display = LinuxDisplayBackend.current(app);
            List<String> ranked = rankedIds(app);
            if (!GraphicsCheckPolicy.shouldRun(display, LinuxLentCheck.ready(app))) {
                finish(app, GraphicsCheckPolicy.decide(display, ranked, Collections.emptySet()), done);
                return;
            }
            MAIN.post(() -> {
              try {
                WaylandAppRunner.shared(app).launch(new WaylandAppRunner.Launch() {
                @Override
                public void run(@NonNull String waylandDisplay, @Nullable String xDisplay) {
                    EXECUTOR.execute(() -> {
                        try {
                            runScript(app);
                            Set<String> proven = provenNow(app);
                            finish(app, GraphicsCheckPolicy.decide(display, ranked, proven), done);
                        } catch (Throwable e) {
                            Logger.logWarn(LOG_TAG, "The graphics check stopped: " + e);
                            finish(app, GraphicsCheckPolicy.nothing(), done);
                        }
                    });
                }

                @Override
                public void failed() {
                    EXECUTOR.execute(() -> finish(app,
                        GraphicsCheckPolicy.decide(display, ranked, Collections.emptySet()), done));
                }
                });
              } catch (Throwable e) {
                Logger.logWarn(LOG_TAG, "The window host would not start: " + e);
                EXECUTOR.execute(() -> finish(app, GraphicsCheckPolicy.nothing(), done));
              }
            });
    }

    /**
     * Sets the pick when a way proved itself and the pick is still automatic, then reports on the
     * main thread. Never throws: whatever goes wrong, the check ends and the pick stays.
     */
    private static void finish(@NonNull Context app, @NonNull GraphicsCheckPolicy.Answer answer,
                               @NonNull Consumer<GraphicsCheckPolicy.Answer> done) {
        GraphicsCheckPolicy.Answer told = GraphicsCheckPolicy.nothing();
        try {
            X11GpuProfileStore store = new X11GpuProfileStore(app);
            told = GraphicsCheckPolicy.forPick(answer, store.pick(), X11GpuProfileStore.AUTO);
            if (told.kind == GraphicsCheckPolicy.Kind.PICKED && told.profile != null) {
                store.setPick(told.profile);
            }
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not set the pick: " + e.getMessage());
        }
        sRunning = false;
        GraphicsCheckPolicy.Answer result = told;
        MAIN.post(() -> done.accept(result));
    }

    @WorkerThread
    @NonNull
    private static List<String> rankedIds(@NonNull Context app) {
        List<String> ids = new ArrayList<>();
        try {
            for (X11GpuProbe.Recommendation r : X11GpuProbe.probe(app).ranked) ids.add(r.profile.id);
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not read the ranking: " + e.getMessage());
        }
        return ids;
    }

    /** What the results file now says is proven; the page's results are updated with it. */
    @WorkerThread
    @NonNull
    private static Set<String> provenNow(@NonNull Context app) {
        try {
            X11GpuProfileStore store = new X11GpuProfileStore(app);
            store.importResults(new File(X11GpuProfileStore.RESULTS_FILE_PATH));
            X11GpuProfileStore.Results results = store.results();
            return results == null ? Collections.emptySet() : new HashSet<>(results.batteryProven());
        } catch (RuntimeException e) {
            return Collections.emptySet();
        }
    }

    /** {@code termux-x11-gpu-setup --lent-only} in the Termux environment, bounded by {@link #TIMEOUT_MS}. */
    @WorkerThread
    private static void runScript(@NonNull Context app) {
        Process started = null;
        try {
            String[] argv = TermuxShellUtils.setupShellCommandArguments(
                X11CliInstaller.GPU_SETUP_SCRIPT_PATH, new String[] {"--lent-only"});
            ProcessBuilder builder = new ProcessBuilder(argv)
                .directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(new File("/dev/null")));
            HashMap<String, String> env = X11GpuBenchmarkRun.environment(app);
            env.put(UnixShellEnvironment.ENV_PWD, TermuxConstants.TERMUX_HOME_DIR_PATH);
            builder.environment().clear();
            builder.environment().putAll(env);
            started = builder.start();
            started.getOutputStream().close();
            started.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "The graphics check did not run: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (started != null && started.isAlive()) started.destroy();
        }
    }
}
