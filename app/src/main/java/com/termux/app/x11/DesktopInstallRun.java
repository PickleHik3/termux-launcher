package com.termux.app.x11;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.DesktopsPage.RunKind;
import com.termux.app.x11.DesktopsPage.RunPhase;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/**
 * A desktop's install ({@link DesktopInstallScript}) or removal ({@link DesktopRemoveScript}),
 * handed to the install screen's runner ({@link InstallRun}): one job a desktop, named by its id,
 * so asking twice runs once. The Desktops page reads how its desktop's job stands from the runner
 * ({@link #phase}, {@link #kind}, {@link #desktopId}).
 */
public final class DesktopInstallRun {

    private static final String LOG_TAG = "DesktopInstallRun";

    private DesktopInstallRun() {}

    /**
     * Installs {@code desktop}: the script is worked out off the main thread, then the job starts
     * (or waits in line) and {@code started} runs on the main thread.
     */
    @MainThread
    public static void start(@NonNull Context context, @NonNull DesktopCatalogue.Desktop desktop,
                             @Nullable Runnable started) {
        begin(context, desktop, RunKind.INSTALL, false, started);
    }

    /** Removes {@code desktop}, with its settings folders when {@code alsoSettings}; as {@link #start}. */
    @MainThread
    public static void startRemoval(@NonNull Context context, @NonNull DesktopCatalogue.Desktop desktop,
                                    boolean alsoSettings, @Nullable Runnable started) {
        begin(context, desktop, RunKind.REMOVE, alsoSettings, started);
    }

    /** The desktop the runner's job installs or removes, or null for any other job or none. */
    @MainThread
    @Nullable
    public static String desktopId(@NonNull InstallRun run) {
        InstallJob job = run.job();
        return job != null && isDesktop(job) ? job.key : null;
    }

    /** Whether the runner's desktop job installs or removes. */
    @MainThread
    @NonNull
    public static RunKind kind(@NonNull InstallRun run) {
        InstallJob job = run.job();
        return job != null && job.kind == InstallJob.Kind.DESKTOP_REMOVE ? RunKind.REMOVE : RunKind.INSTALL;
    }

    /** How the runner's desktop job stands; idle for any other job. */
    @MainThread
    @NonNull
    public static RunPhase phase(@NonNull InstallRun run) {
        InstallJob job = run.job();
        if (job == null || !isDesktop(job)) return RunPhase.IDLE;
        switch (run.state()) {
            case RUNNING: return RunPhase.RUNNING;
            case DONE: return RunPhase.FINISHED;
            case FAILED:
            case STOPPED:
            case INTERRUPTED: return RunPhase.FAILED;
            default: return RunPhase.IDLE;
        }
    }

    private static boolean isDesktop(@NonNull InstallJob job) {
        return job.kind == InstallJob.Kind.DESKTOP_INSTALL || job.kind == InstallJob.Kind.DESKTOP_REMOVE;
    }

    /** A desktop run being worked out: a second tap meanwhile does nothing. Main thread. */
    private static boolean sPreparing;

    @MainThread
    private static void begin(@NonNull Context context, @NonNull DesktopCatalogue.Desktop desktop,
                              @NonNull RunKind runKind, boolean alsoSettings, @Nullable Runnable started) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        InstallRun run = InstallRun.get(app);
        Handler main = new Handler(Looper.getMainLooper());
        if (sPreparing) return;
        sPreparing = true;
        new Thread(() -> {
            String command;
            try {
                command = runKind == RunKind.REMOVE
                    ? DesktopRemoveScript.body(desktop, removalPlan(desktop), alsoSettings)
                    : DesktopInstallScript.body(desktop, com.termux.app.wayland.LinuxDisplayScale.current(app));
            } catch (Throwable e) {
                // Any failure still ends in a job, so the in-flight flag clears.
                Logger.logStackTraceWithMessage(LOG_TAG, "The desktop's script could not be worked out", e);
                command = "echo 'error: the steps could not be worked out'; exit 1";
            }
            InstallJob job = InstallJob.of(runKind == RunKind.REMOVE
                    ? InstallJob.Kind.DESKTOP_REMOVE : InstallJob.Kind.DESKTOP_INSTALL, command)
                .named(desktop.name, desktop.id)
                .checkedBy(() -> {
                    boolean present = desktop.state(DesktopInstallRun::inPrefix, file -> false)
                        == DesktopCatalogue.State.INSTALLED;
                    return runKind == RunKind.REMOVE ? !present : present;
                });
            main.post(() -> {
                sPreparing = false;
                run.start(job);
                if (started != null) started.run();
            });
        }, "desktop-install-prepare").start();
    }

    /** The packages {@link DesktopRemoveScript} takes, from the manifests and files on disk. File work. */
    @WorkerThread
    @NonNull
    private static List<String> removalPlan(@NonNull DesktopCatalogue.Desktop desktop) {
        Set<String> claimed = DesktopRemoveScript.claimed(desktop,
            DesktopInstallRun::readManifest,
            other -> other.state(DesktopInstallRun::inPrefix, file -> false)
                == DesktopCatalogue.State.INSTALLED,
            GuiAppsSetup.termuxSetupPackages());
        return DesktopRemoveScript.packagesToRemove(desktop, readManifest(desktop), claimed);
    }

    private static boolean inPrefix(@NonNull String file) {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, file).exists();
    }

    /** The desktop's manifest, or null when no install through the page left one. */
    @Nullable
    private static List<String> readManifest(@NonNull DesktopCatalogue.Desktop desktop) {
        File file = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/" + DesktopCatalogue.MANIFEST_DIR,
            DesktopCatalogue.manifestFileName(desktop));
        if (!file.isFile()) return null;
        try {
            return DesktopRemoveScript.parseManifest(
                new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The manifest could not be read", e);
            return null;
        }
    }
}
