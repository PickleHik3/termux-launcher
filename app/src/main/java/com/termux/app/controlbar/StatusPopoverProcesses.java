package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ReadingKind;
import com.termux.app.statusbar.SystemStatsController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The status popover's More page (CPU and Memory tabs), pure: the processes the last sample listed,
 * busiest first by the tab's measure, each with its share of the busiest one for its meter. The
 * sampler lists them only while this page is open ({@link ReadingSlot#setProcessesOpen}); a list
 * that stays empty once a sample has come means the phone keeps it from the launcher.
 */
public final class StatusPopoverProcesses {

    /** One process: its raw name (the view turns an app's package into its label), value and meter. */
    public static final class Row {
        public final int pid;
        @NonNull public final String name;
        public final boolean kernel;
        @NonNull public final String value;
        /** Its measure over the busiest one's, 0..1. */
        public final float fraction;

        Row(int pid, @NonNull String name, boolean kernel, @NonNull String value, float fraction) {
            this.pid = pid;
            this.name = name;
            this.kernel = kernel;
            this.value = value;
            this.fraction = fraction;
        }
    }

    private StatusPopoverProcesses() {}

    /** {@code stats}' processes for {@code tab} (CPU by share, otherwise memory by resident size). */
    @NonNull
    public static List<Row> rank(@Nullable SystemStatsController.Stats stats, @NonNull ReadingKind tab) {
        if (stats == null || stats.top.isEmpty()) return Collections.emptyList();
        boolean cpu = tab == ReadingKind.CPU;
        List<SystemStatsController.Proc> sorted = new ArrayList<>(stats.top);
        Comparator<SystemStatsController.Proc> busiest = cpu
            ? Comparator.comparingDouble((SystemStatsController.Proc p) -> p.cpu)
            : Comparator.comparingLong((SystemStatsController.Proc p) -> p.rssKb);
        sorted.sort(busiest.reversed().thenComparing(p -> p.name, String.CASE_INSENSITIVE_ORDER));
        double top = cpu ? sorted.get(0).cpu : sorted.get(0).rssKb;
        List<Row> rows = new ArrayList<>(sorted.size());
        for (SystemStatsController.Proc p : sorted) {
            double measure = cpu ? p.cpu : p.rssKb;
            float fraction = top > 0 ? (float) Math.max(0d, Math.min(1d, measure / top)) : 0f;
            rows.add(new Row(p.pid, p.name, p.kernel,
                cpu ? String.format(Locale.ROOT, "%.1f%%", p.cpu) : memory(p.rssKb), fraction));
        }
        return rows;
    }

    /** The system's total beside the list: CPU in use, or memory used; null while unknown. */
    @Nullable
    public static String total(@Nullable SystemStatsController.Stats stats, @NonNull ReadingKind tab) {
        if (stats == null) return null;
        if (tab == ReadingKind.CPU) return stats.cpuPercent >= 0 ? StatusPopoverPage.percent(stats.cpuPercent) : null;
        return stats.memTotalKb > 0 ? StatusPopoverPage.gigabytes(stats.memUsedKb) : null;
    }

    /** "820 MB" under a gigabyte, "1.2 GB" from one up. */
    @NonNull
    static String memory(long kb) {
        if (kb >= 1024L * 1024L) return StatusPopoverPage.gigabytes(kb);
        return String.format(Locale.ROOT, "%d MB", Math.round(kb / 1024d));
    }
}
