package com.termux.app.x11;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;

import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Graphics page benchmark under Wayland Display: it runs with the launcher's home screen in
 * front, because a test window that Settings hides gets no frames and scores near zero. The
 * launcher goes home as it starts and keeps the screen on while the run lasts, keeps files in
 * Termux's {@code $TMPDIR} for the script ({@code --on-home}: {@code tl-bench-tracking} while it
 * watches, {@code tl-bench-home-front} while home is in front, {@code tl-bench-home-left} once it
 * has left), and when the run ends sets the pick (automatic only) and says what happened in one
 * line ({@link GuiAppsGraphicsCheck#afterBenchmark}). The script drops the window and less-battery
 * results of a run that found home left, and says so in {@code tl-bench-interrupted}, which is
 * what the notice follows.
 */
public final class GraphicsBenchmarkOnHome {

    private static final String LOG_TAG = "GraphicsBenchmarkOnHome";
    static final String FRONT_FILE = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/tl-bench-home-front";
    static final String LEFT_FILE = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/tl-bench-home-left";
    static final String TRACK_FILE = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/tl-bench-tracking";
    static final String INTERRUPTED_FILE = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/tl-bench-interrupted";

    /** The home window's keep-screen-on flag, set through the activity's one host (ScreenOnReasons). */
    public interface ScreenHost {
        void keepScreenOn(boolean on);
    }

    private static ScreenHost sScreen;
    private static boolean sCleaned;

    private static final ExecutorService FILES = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "graphics-bench-home-files");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile boolean sRunning;
    private static InstallRun.Listener sListener;

    private GraphicsBenchmarkOnHome() {}

    /**
     * Starts the benchmark for the table at {@code tablePath}: under Wayland Display on the home
     * screen ({@link #run}), otherwise on the install screen as before. Main thread.
     */
    @MainThread
    public static void start(@NonNull Context context, @NonNull String tablePath) {
        if (X11GpuProfileStore.opensInWindows(context)) {
            run(context, X11GpuBenchmarkRun.testJob(tablePath, true));
        } else {
            com.termux.app.fragments.settings.termux.InstallRunFragment.run(context,
                X11GpuBenchmarkRun.testJob(tablePath, false));
        }
    }

    /**
     * The home activity is up: it takes the keep-screen-on host (the first time in a process it
     * also clears the files a process that died mid-run left). Main thread.
     */
    @MainThread
    public static void attach(@NonNull ScreenHost screen) {
        sScreen = screen;
        if (!sCleaned) {
            sCleaned = true;
            FILES.execute(GraphicsBenchmarkOnHome::clearFiles);
        }
        screen.keepScreenOn(sRunning);
    }

    /** The home activity is going away: the host must not keep it. */
    @MainThread
    public static void detach() {
        sScreen = null;
    }

    /** Starts {@code job} and goes to the home screen. Main thread. */
    @MainThread
    public static void run(@NonNull Context context, @NonNull InstallJob job) {
        Context app = context.getApplicationContext();
        boolean front = GuiAppsGraphicsCheck.homeInFront();
        sRunning = true;
        sCleaned = true;
        if (sScreen != null) sScreen.keepScreenOn(true);
        FILES.execute(() -> {
            clearFiles();
            touch(TRACK_FILE);
            setFront(front);
        });
        InstallRun run = InstallRun.get(app);
        if (sListener == null) {
            sListener = () -> ended(app);
            run.addListener(sListener);
        }
        run.start(job);
        // Already home (the setup flow's Display card is part of it): going there again would close the card.
        if (front) return;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setPackage(app.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(home);
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not go to the home screen: " + e);
        }
    }

    /** The home screen came to the front or left it (TermuxActivity's resume and pause). */
    static void onHome(@NonNull Context app, boolean front) {
        if (!sRunning) return;
        FILES.execute(() -> {
            setFront(front);
            if (!front) touch(LEFT_FILE);
        });
    }

    @MainThread
    private static void ended(@NonNull Context app) {
        InstallRun run = InstallRun.get(app);
        if (!sRunning) return;
        InstallJob job = run.job();
        GraphicsCheckPolicy.BenchmarkEnd end = GraphicsCheckPolicy.benchmarkEnd(
            run.holdsKind(InstallJob.Kind.GRAPHICS_TEST),
            job != null && job.kind == InstallJob.Kind.GRAPHICS_TEST,
            run.state() == InstallRun.State.DONE);
        if (end == GraphicsCheckPolicy.BenchmarkEnd.GOING) return;
        sRunning = false;
        if (sScreen != null) sScreen.keepScreenOn(false);
        boolean finished = end == GraphicsCheckPolicy.BenchmarkEnd.FINISHED;
        run.removeListener(sListener);
        sListener = null;
        FILES.execute(() -> {
            boolean interrupted = new File(INTERRUPTED_FILE).exists();
            clearFiles();
            GuiAppsGraphicsCheck.afterBenchmark(app, finished, interrupted);
        });
    }

    private static void clearFiles() {
        new File(LEFT_FILE).delete();
        new File(FRONT_FILE).delete();
        new File(TRACK_FILE).delete();
        new File(INTERRUPTED_FILE).delete();
    }

    private static void setFront(boolean front) {
        if (front) touch(FRONT_FILE);
        else new File(FRONT_FILE).delete();
    }

    private static void touch(String path) {
        try {
            File file = new File(path);
            File dir = file.getParentFile();
            if (dir != null) dir.mkdirs();
            file.createNewFile();
        } catch (java.io.IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not write " + path + ": " + e);
        }
    }
}
