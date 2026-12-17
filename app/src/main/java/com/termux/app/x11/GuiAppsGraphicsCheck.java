package com.termux.app.x11;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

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

    /** The last finished answer; null until one has been given. */
    @Nullable private static volatile GraphicsCheckPolicy.Answer sLast;
    private static volatile boolean sRunning;

    private GuiAppsGraphicsCheck() {}

    @Nullable
    public static GraphicsCheckPolicy.Answer last() {
        return sLast;
    }

    public static boolean isRunning() {
        return sRunning;
    }

    /** Forgets the last answer: a new look at the Graphics step checks again. */
    public static void forget() {
        if (!sRunning) sLast = null;
    }

    /**
     * Checks in the background and calls {@code done} on the main thread with the answer; a check
     * already running is not started twice ({@code done} is then not called). Main thread.
     */
    @MainThread
    public static void start(@NonNull Context context, @NonNull Consumer<GraphicsCheckPolicy.Answer> done) {
        if (sRunning) return;
        sRunning = true;
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            LinuxDisplayBackend display = LinuxDisplayBackend.current(app);
            List<String> ranked = rankedIds(app);
            if (!GraphicsCheckPolicy.shouldRun(display, LinuxLentCheck.ready(app))) {
                finish(app, GraphicsCheckPolicy.decide(display, ranked, Collections.emptySet()), done);
                return;
            }
            MAIN.post(() -> WaylandAppRunner.shared(app).launch(new WaylandAppRunner.Launch() {
                @Override
                public void run(@NonNull String waylandDisplay, @Nullable String xDisplay) {
                    EXECUTOR.execute(() -> {
                        runScript(app);
                        Set<String> proven = provenNow(app);
                        finish(app, GraphicsCheckPolicy.decide(display, ranked, proven), done);
                    });
                }

                @Override
                public void failed() {
                    EXECUTOR.execute(() -> finish(app,
                        GraphicsCheckPolicy.decide(display, ranked, Collections.emptySet()), done));
                }
            }));
        });
    }

    /** Sets the pick when a way proved itself, then reports on the main thread. */
    private static void finish(@NonNull Context app, @NonNull GraphicsCheckPolicy.Answer answer,
                               @NonNull Consumer<GraphicsCheckPolicy.Answer> done) {
        try {
            if (answer.kind == GraphicsCheckPolicy.Kind.PICKED && answer.profile != null) {
                new X11GpuProfileStore(app).setPick(answer.profile);
            }
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not set the pick: " + e.getMessage());
        }
        sLast = answer;
        sRunning = false;
        MAIN.post(() -> done.accept(answer));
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
