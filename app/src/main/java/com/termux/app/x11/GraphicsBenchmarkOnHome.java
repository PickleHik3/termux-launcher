package com.termux.app.x11;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.notice.AppNotice;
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
 * has left), and when the run ends says in one line what Linux apps draw with now ({@link #tell}):
 * Automatic follows the results by itself ({@link GraphicsEvidence}). The script drops the window and less-battery
 * results of a run that found home left, and says so in {@code tl-bench-interrupted}, which is
 * what the notice follows. It also tells the graphics guard that the home screen is there.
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

    /** The guard looks at what the last boot left a moment after the first home screen, not during the start. */
    private static final long GUARD_LOOK_MS = 3_000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean sHomeInFront;
    private static boolean sGuardLooked;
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
        boolean front = sHomeInFront;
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
    @MainThread
    public static void onHome(@NonNull Context context, boolean front) {
        sHomeInFront = front;
        if (front && !sGuardLooked) {
            sGuardLooked = true;
            Context app = context.getApplicationContext();
            MAIN.postDelayed(() -> FILES.execute(() -> GraphicsGuard.get(app).atHome()), GUARD_LOOK_MS);
        }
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
        End end = end(
            run.holdsKind(InstallJob.Kind.GRAPHICS_TEST),
            job != null && job.kind == InstallJob.Kind.GRAPHICS_TEST,
            run.state() == InstallRun.State.DONE);
        if (end == End.GOING) return;
        sRunning = false;
        if (sScreen != null) sScreen.keepScreenOn(false);
        boolean finished = end == End.FINISHED;
        run.removeListener(sListener);
        sListener = null;
        FILES.execute(() -> {
            boolean interrupted = new File(INTERRUPTED_FILE).exists();
            clearFiles();
            try {
                tell(app, finished, interrupted);
            } catch (RuntimeException e) {
                Logger.logWarn(LOG_TAG, "Could not say what the benchmark found: " + e);
            }
        });
    }

    /** Where the benchmark stands: still running or waiting, ended well, or ended without a result. */
    enum End { GOING, FINISHED, NOT_FINISHED }

    /**
     * Whether the benchmark is over. {@code held}: the run still has a benchmark running or in line.
     * Not held means it ended, or was dropped from the line before it ran (an install ahead of it
     * was stopped); only a last job that was the benchmark and ended DONE counts as finished. Pure.
     */
    @NonNull
    static End end(boolean held, boolean lastWasBenchmark, boolean lastDone) {
        if (held) return End.GOING;
        return lastWasBenchmark && lastDone ? End.FINISHED : End.NOT_FINISHED;
    }

    /** One sentence on the home screen: what Linux apps draw with now, or that nothing changed. */
    @WorkerThread
    private static void tell(@NonNull Context app, boolean finished, boolean interrupted) {
        if (finished && interrupted) {
            AppNotice.show(app, R.string.settings_x11_gpu_bench_interrupted, true);
            return;
        }
        boolean automatic = X11GpuProfileStore.AUTO.equals(new X11GpuProfileStore(app).pick());
        X11GpuProbe.Profile now = null;
        if (finished && automatic) {
            X11GpuProbe.Result gpu = X11GpuProbe.probe(app);
            GraphicsEvidence evidence = GraphicsGuard.get(app).evidence(gpu);
            // The part in windows could not run: no driver has passed or failed there.
            if (evidence.tested()) now = evidence.automatic(gpu).profile;
        }
        if (now == null) {
            AppNotice.show(app, R.string.settings_x11_gpu_bench_unchanged, true);
        } else if (now == X11GpuProbe.Profile.SOFTWARE) {
            AppNotice.show(app, R.string.settings_x11_gpu_bench_software, true);
        } else {
            AppNotice.show(app, app.getString(R.string.settings_x11_gpu_bench_picked, app.getString(name(now))), true);
        }
    }

    /** The phone froze with {@code profile} at work, and Linux apps no longer use it. Main thread. */
    @MainThread
    static void froze(@NonNull Context app, @NonNull String profile) {
        X11GpuProbe.Profile known = X11GpuProbe.Profile.of(profile);
        if (known == null) return;
        AppNotice.show(app, app.getString(R.string.settings_x11_gpu_froze_notice, app.getString(name(known))), true);
    }

    /** A profile by the name the Graphics page gives it. */
    @StringRes
    public static int name(@NonNull X11GpuProbe.Profile profile) {
        switch (profile) {
            case TURNIP_ZINK: return R.string.settings_x11_gpu_profile_turnip_zink;
            case VIRGL: return R.string.settings_x11_gpu_profile_virgl;
            case VIRGL_ANGLE: return R.string.settings_x11_gpu_profile_virgl_angle;
            case VULKAN_WRAPPER: return R.string.settings_x11_gpu_profile_vulkan_wrapper;
            default: return R.string.settings_x11_gpu_profile_software;
        }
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
