package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.install.InstallJob;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.environment.ShellEnvironmentUtils;
import com.termux.shared.shell.command.environment.UnixShellEnvironment;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.TermuxShellUtils;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;

/**
 * The graphics test ({@code termux-x11-gpu-setup}): the job the install screen runs for it, and
 * the size estimate asked for before it. Stop interrupts the test as Ctrl-C would: the script
 * traps it and puts back what it installed, ignoring further signals while it does.
 */
public final class X11GpuBenchmarkRun {

    /** How long the size estimate may take; it may refresh the package lists first. */
    public static final long ESTIMATE_TIMEOUT_MS = 90_000L;
    private static final int ESTIMATE_MAX_BYTES = 64 * 1024;
    private static final String LOG_TAG = "X11GpuBenchmarkRun";

    private X11GpuBenchmarkRun() {}

    /**
     * The test of every profile in {@code tablePath}, as an install-screen job that Stop interrupts.
     * {@code --on-home}: under Wayland Display the launcher runs it with the home screen in front
     * ({@link GraphicsBenchmarkOnHome}), where the test windows get frames.
     */
    @NonNull
    public static InstallJob testJob(@NonNull String tablePath, boolean onHome) {
        return InstallJob.of(InstallJob.Kind.GRAPHICS_TEST,
            "bash " + quote(X11CliInstaller.GPU_SETUP_SCRIPT_PATH) + " --yes" + (onHome ? " --on-home" : "")
                + " --profiles=" + quote(tablePath))
            .interruptedToStop();
    }

    @NonNull
    private static String quote(@NonNull String path) {
        return "'" + path.replace("'", "'\\''") + "'";
    }

    /** The Termux environment a session shell gets, working in the home directory. File work. */
    @WorkerThread
    @NonNull
    static HashMap<String, String> environment(@NonNull Context context) {
        HashMap<String, String> env = new TermuxShellEnvironment().getEnvironment(context, false);
        env.put(UnixShellEnvironment.ENV_PWD, TermuxConstants.TERMUX_HOME_DIR_PATH);
        ShellEnvironmentUtils.createHomeDir(env);
        return env;
    }

    // ---- the size estimate ----

    /**
     * {@code termux-x11-gpu-setup --estimate}, run in the Termux environment and bounded by
     * {@link #ESTIMATE_TIMEOUT_MS}. One per confirmation; {@link #cancel} ends it early.
     */
    public static final class Estimate {
        @Nullable private volatile Process process;
        private volatile boolean cancelled;

        @WorkerThread
        @NonNull
        public X11GpuBenchmarkEstimate run(@NonNull Context context, @NonNull String script,
                                           @NonNull String tablePath) {
            if (cancelled) return X11GpuBenchmarkEstimate.NONE;
            Process started = null;
            try {
                String[] argv = TermuxShellUtils.setupShellCommandArguments(script,
                    new String[] {"--estimate", "--profiles=" + tablePath});
                ProcessBuilder builder = new ProcessBuilder(argv)
                    .directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH))
                    .redirectError(ProcessBuilder.Redirect.to(new File("/dev/null")));
                builder.environment().clear();
                builder.environment().putAll(environment(context));
                started = builder.start();
                process = started;
                if (cancelled) return X11GpuBenchmarkEstimate.NONE;
                started.getOutputStream().close();
                Reader reader = new Reader(started.getInputStream());
                reader.start();
                if (!started.waitFor(ESTIMATE_TIMEOUT_MS, TimeUnit.MILLISECONDS) || cancelled) {
                    return X11GpuBenchmarkEstimate.NONE;
                }
                reader.join(2_000L);
                return started.exitValue() == 0 ? X11GpuBenchmarkEstimate.parse(reader.text())
                    : X11GpuBenchmarkEstimate.NONE;
            } catch (IOException | RuntimeException e) {
                Logger.logWarn(LOG_TAG, "Could not work out the benchmark's sizes: " + e.getMessage());
                return X11GpuBenchmarkEstimate.NONE;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return X11GpuBenchmarkEstimate.NONE;
            } finally {
                if (started != null && started.isAlive()) started.destroy();
                process = null;
            }
        }

        /** Ends a running estimate; its answer is then nothing known. */
        public void cancel() {
            cancelled = true;
            Process p = process;
            if (p != null) p.destroy();
        }
    }

    /** Drains the estimate's output so a chatty script cannot fill the pipe and stall. */
    private static final class Reader extends Thread {
        @NonNull private final InputStream in;
        @NonNull private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Reader(@NonNull InputStream in) {
            super("x11-gpu-estimate");
            setDaemon(true);
            this.in = in;
        }

        @Override
        public void run() {
            byte[] buffer = new byte[4096];
            try {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    synchronized (out) {
                        if (out.size() < ESTIMATE_MAX_BYTES) out.write(buffer, 0, Math.min(read, ESTIMATE_MAX_BYTES - out.size()));
                    }
                }
            } catch (IOException ignored) {
                // The process was ended.
            }
        }

        @NonNull
        String text() {
            synchronized (out) {
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        }
    }
}
