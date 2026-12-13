package com.termux.app.install;

import android.net.TrafficStats;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The install screen's meters, read once a second and only while the screen shows: the app's
 * download counter, the running install's processes' CPU ticks, and the phone's free memory.
 * Started and stopped by the screen; nothing runs when it is closed. The arithmetic is
 * {@link InstallMeters}'.
 */
final class InstallSampler {

    /** One second's reading; -1 for a value not known. */
    static final class Reading {
        final long downloadPerSecond;
        final int cpuPercent;
        final long freeBytes;
        final long totalBytes;

        Reading(long downloadPerSecond, int cpuPercent, long freeBytes, long totalBytes) {
            this.downloadPerSecond = downloadPerSecond;
            this.cpuPercent = cpuPercent;
            this.freeBytes = freeBytes;
            this.totalBytes = totalBytes;
        }
    }

    interface Listener {
        @MainThread
        void onReading(@NonNull Reading reading);
    }

    static final long PERIOD_MS = 1000L;

    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @NonNull private final InstallRun run;
    @NonNull private final Listener listener;
    @Nullable private volatile HandlerThread thread;
    @Nullable private volatile Handler handler;
    private final long ticksPerSecond = clockTicks();
    private final int cores = Math.max(1, Runtime.getRuntime().availableProcessors());

    // Worker-thread state.
    private long lastAt = -1;
    private long lastRx = -1;
    private long lastTicks = -1;
    private int lastGroup;

    InstallSampler(@NonNull InstallRun run, @NonNull Listener listener) {
        this.run = run;
        this.listener = listener;
    }

    @MainThread
    void start() {
        if (thread != null) return;
        HandlerThread t = new HandlerThread("install-meters", Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        thread = t;
        Handler h = new Handler(t.getLooper());
        handler = h;
        h.post(this::tick);
    }

    @MainThread
    void stop() {
        HandlerThread t = thread;
        thread = null;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        handler = null;
        if (t != null) t.quitSafely();
    }

    @WorkerThread
    private void tick() {
        Handler h = handler;
        if (h == null) return;
        long now = SystemClock.elapsedRealtime();
        long rx = TrafficStats.getUidRxBytes(Process.myUid());
        int group = run.group();
        long ticks = group > 1 ? groupTicks(group) : -1;
        String meminfo = read("/proc/meminfo");
        long download = -1;
        int cpu = -1;
        if (lastAt >= 0) {
            long elapsed = now - lastAt;
            if (rx != TrafficStats.UNSUPPORTED && lastRx >= 0) download = InstallMeters.ratePerSecond(lastRx, rx, elapsed);
            if (ticks >= 0 && lastTicks >= 0 && group == lastGroup) {
                cpu = InstallMeters.cpuPercent(lastTicks, ticks, elapsed, cores, ticksPerSecond);
            }
        }
        lastAt = now;
        lastRx = rx == TrafficStats.UNSUPPORTED ? -1 : rx;
        lastTicks = ticks;
        lastGroup = group;
        Reading reading = new Reading(download, cpu, InstallMeters.memAvailableBytes(meminfo),
            InstallMeters.memTotalBytes(meminfo));
        main.post(() -> {
            if (thread != null) listener.onReading(reading);
        });
        h.postDelayed(this::tick, PERIOD_MS);
    }

    /** The ticks of every process in {@code group} the app can see (its own uid's); -1 when none. */
    private static long groupTicks(int group) {
        String[] names = new File("/proc").list();
        if (names == null) return -1;
        long sum = 0;
        boolean any = false;
        for (String name : names) {
            if (name.isEmpty() || !Character.isDigit(name.charAt(0))) continue;
            long[] gt = InstallMeters.groupAndTicks(read("/proc/" + name + "/stat"));
            if (gt == null || gt[0] != group) continue;
            sum += gt[1];
            any = true;
        }
        return any ? sum : -1;
    }

    @Nullable
    private static String read(@NonNull String path) {
        try {
            return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static long clockTicks() {
        try {
            long t = Os.sysconf(OsConstants._SC_CLK_TCK);
            return t > 0 ? t : 100;
        } catch (RuntimeException e) {
            return 100;
        }
    }
}
