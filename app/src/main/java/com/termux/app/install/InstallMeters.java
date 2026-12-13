package com.termux.app.install;

import androidx.annotation.Nullable;

/**
 * The install screen's three meters, as arithmetic on what the sampler read: the download rate
 * from the app's traffic counter, the run's CPU share from its processes' tick counts, the free
 * memory from {@code /proc/meminfo}. Pure; {@link InstallSampler} reads the files.
 */
public final class InstallMeters {

    private InstallMeters() {}

    /** Samples a meter keeps for its line: a minute at one a second. */
    public static final int HISTORY = 60;

    /** Bytes a second between two counter readings; 0 for a counter that went backwards or no time. */
    public static long ratePerSecond(long bytesBefore, long bytesNow, long elapsedMs) {
        if (elapsedMs <= 0 || bytesNow < bytesBefore || bytesBefore < 0) return 0;
        return (bytesNow - bytesBefore) * 1000L / elapsedMs;
    }

    /**
     * The run's share of the whole phone, 0..100: the processes' ticks over the time every core
     * had. {@code ticksPerSecond} is the kernel's clock rate ({@code _SC_CLK_TCK}).
     */
    public static int cpuPercent(long ticksBefore, long ticksNow, long elapsedMs, int cores, long ticksPerSecond) {
        if (elapsedMs <= 0 || cores <= 0 || ticksPerSecond <= 0 || ticksNow < ticksBefore) return 0;
        double used = (ticksNow - ticksBefore) / (double) ticksPerSecond;
        double had = elapsedMs / 1000.0 * cores;
        return (int) Math.max(0, Math.min(100, Math.round(used * 100 / had)));
    }

    /**
     * One {@code /proc/<pid>/stat} line: its process group and its ticks, the process's own and its
     * finished children's ({@code utime stime cutime cstime}), so a child's time stays counted
     * after it ends and its parent collects it. The name in brackets may hold spaces and brackets
     * of its own, so fields are counted from the last one. Null for a line that does not parse.
     */
    @Nullable
    public static long[] groupAndTicks(@Nullable String stat) {
        if (stat == null) return null;
        int close = stat.lastIndexOf(')');
        if (close < 0 || close + 2 > stat.length()) return null;
        String[] f = stat.substring(close + 2).trim().split("\\s+");
        // After the name: state(0) ppid(1) pgrp(2) session(3) tty(4) tpgid(5) flags(6) minflt(7)
        // cminflt(8) majflt(9) cmajflt(10) utime(11) stime(12) cutime(13) cstime(14).
        if (f.length < 15) return null;
        try {
            long ticks = Long.parseLong(f[11]) + Long.parseLong(f[12])
                + Long.parseLong(f[13]) + Long.parseLong(f[14]);
            return new long[] {Long.parseLong(f[2]), ticks};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {@code MemAvailable} from {@code /proc/meminfo}, in bytes; -1 when it is not there. */
    public static long memAvailableBytes(@Nullable String meminfo) {
        return meminfoBytes(meminfo, "MemAvailable:");
    }

    /** {@code MemTotal} from {@code /proc/meminfo}, in bytes; -1 when it is not there. */
    public static long memTotalBytes(@Nullable String meminfo) {
        return meminfoBytes(meminfo, "MemTotal:");
    }

    private static long meminfoBytes(@Nullable String meminfo, String key) {
        if (meminfo == null) return -1;
        for (String line : meminfo.split("\n")) {
            if (!line.startsWith(key)) continue;
            String[] parts = line.substring(key.length()).trim().split("\\s+");
            try {
                return Long.parseLong(parts[0]) * 1024L;
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                return -1;
            }
        }
        return -1;
    }

    /** A fixed ring of samples, oldest first when copied out. */
    public static final class History {
        private final float[] values = new float[HISTORY];
        private int count;
        private int next;

        public void add(float value) {
            values[next] = value;
            next = (next + 1) % HISTORY;
            if (count < HISTORY) count++;
        }

        public int count() { return count; }

        public void clear() {
            count = 0;
            next = 0;
        }

        /** The samples, oldest first, into {@code out} (at least {@link #HISTORY} long); returns how many. */
        public int copyTo(float[] out) {
            int start = (next - count + HISTORY) % HISTORY;
            for (int i = 0; i < count; i++) out[i] = values[(start + i) % HISTORY];
            return count;
        }

        /** The largest sample, or 0 with none. */
        public float max() {
            float max = 0;
            for (int i = 0; i < count; i++) max = Math.max(max, values[i]);
            return max;
        }
    }
}
