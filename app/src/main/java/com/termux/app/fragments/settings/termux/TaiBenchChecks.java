package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.ai.TaiBenchGuardRules;
import com.termux.ai.TaiDeviceConditions;
import com.termux.ai.TaiDownloadHub;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The checks before a run starts (spec Screens, Run: Ready), as the run screen's signed lines: the
 * battery, the heat, battery saver, other downloads, the warning that the phone gets warm, keeping
 * the screen open, and the downloads with what they need. A blocker (×) says what to do and keeps
 * Start off. Read off the main thread: the conditions are binder calls.
 */
final class TaiBenchChecks {
    /** The run screen reads the checks again this often while it shows Ready. */
    static final long POLL_MS = 3_000L;

    /** The lines, and whether any of them blocks Start. */
    static final class Result {
        @NonNull final List<TaiBenchRunScreen.Line> lines;
        final boolean blocked;

        Result(@NonNull List<TaiBenchRunScreen.Line> lines, boolean blocked) {
            this.lines = lines;
            this.blocked = blocked;
        }
    }

    private TaiBenchChecks() {
    }

    /** Reads the phone and words the lines for {@code models}. */
    @WorkerThread
    @NonNull
    static Result read(@NonNull Context app, @NonNull List<TaiBenchSession.Model> models) {
        TaiBenchGuardRules.Snapshot snapshot;
        try {
            snapshot = new TaiDeviceConditions(app).snapshot();
        } catch (RuntimeException e) {
            snapshot = TaiBenchGuardRules.Snapshot.UNKNOWN;
        }
        long needed = 0L;
        Set<String> own = new HashSet<>();
        for (TaiBenchSession.Model model : models) {
            own.add(model.modelId);
            if (!model.installed) needed += Math.max(0L, model.sizeBytes);
        }
        long shortfall = 0L;
        int others = 0;
        try {
            if (needed > 0L) shortfall = TaiBenchGuardRules.storageShortfallBytes(needed, app.getFilesDir().getUsableSpace());
            for (TaiDownloadHub.Snapshot download : TaiDownloadHub.get(app).snapshot()) {
                if (download.isLive() && !own.contains(download.modelId)) others++;
            }
        } catch (RuntimeException ignored) {
            // The storage and the other downloads are advice; an unreadable one is left out.
        }
        return lines(app, snapshot, models, shortfall, others);
    }

    /** The lines for what was read. Pure but for the strings. */
    @NonNull
    static Result lines(@NonNull Context context, @NonNull TaiBenchGuardRules.Snapshot snapshot,
                        @NonNull List<TaiBenchSession.Model> models, long shortfall, int others) {
        List<TaiBenchRunScreen.Line> lines = new ArrayList<>();
        String reason = TaiBenchGuardRules.startCheck(snapshot);

        String battery = context.getString(R.string.tai_bench_check_battery_title,
            TaiBenchViews.batteryLabel(context, snapshot.batteryPercent, snapshot.charging));
        if ("battery_low".equals(reason)) {
            lines.add(blocker(battery, context.getString(R.string.tai_bench_check_battery_fix,
                TaiBenchGuardRules.START_BATTERY_MIN_PERCENT)));
        } else {
            lines.add(fine(battery, context.getString(snapshot.batteryPercent < 0 ? R.string.tai_bench_check_battery_unknown
                : snapshot.charging ? R.string.tai_bench_check_battery_charging_note : R.string.tai_bench_check_battery_ok)));
        }

        String name = TaiBenchGuardRules.thermalStatusName(snapshot.thermalStatus);
        String heat = context.getString(R.string.tai_bench_check_heat_title, TaiBenchViews.heatLabel(context, name));
        if ("too_hot".equals(reason)) {
            lines.add(blocker(heat, context.getString(R.string.tai_bench_check_heat_fix)));
        } else {
            lines.add(fine(heat, context.getString(name == null ? R.string.tai_bench_check_heat_unknown
                : R.string.tai_bench_check_heat_ok)));
        }

        if (TaiBenchGuardRules.startWarnings(snapshot).contains(TaiBenchGuardRules.WARN_POWER_SAVE)) {
            lines.add(warning(context.getString(R.string.tai_bench_check_saver_title),
                context.getString(R.string.tai_bench_check_saver_summary)));
        }
        if (others > 0) {
            lines.add(warning(context.getResources().getQuantityString(R.plurals.tai_bench_check_busy_title, others, others),
                context.getString(R.string.tai_bench_check_busy_summary)));
        }
        lines.add(warning(context.getString(R.string.tai_bench_check_warm_title),
            context.getString(R.string.tai_bench_check_warm_summary)));
        lines.add(new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_QUIET, context.getString(R.string.tai_bench_check_screen_title),
            TaiBenchRunScreen.Tone.ACTIVE, null, context.getString(R.string.tai_bench_check_screen_summary)));

        int count = 0;
        long bytes = 0L;
        for (TaiBenchSession.Model model : models) {
            if (model.installed) continue;
            count++;
            bytes += Math.max(0L, model.sizeBytes);
        }
        if (count > 0) {
            String title = context.getResources().getQuantityString(R.plurals.tai_bench_check_downloads_title, count, count);
            if (shortfall > 0L) {
                lines.add(blocker(context.getString(R.string.tai_bench_check_storage_title) + " · " + title,
                    context.getString(R.string.tai_bench_check_storage_fix, TaiModelCentreRows.formatBytes(shortfall))));
            } else {
                lines.add(new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_DOWNLOAD, title, TaiBenchRunScreen.Tone.ACTIVE, null,
                    context.getString(R.string.tai_bench_check_downloads_summary, TaiModelCentreRows.formatBytes(bytes))));
            }
        }
        return new Result(lines, reason != null || shortfall > 0L);
    }

    @NonNull
    private static TaiBenchRunScreen.Line fine(@NonNull String title, @NonNull String detail) {
        return new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_DONE, title, TaiBenchRunScreen.Tone.DONE, null, detail);
    }

    @NonNull
    private static TaiBenchRunScreen.Line warning(@NonNull String title, @NonNull String detail) {
        return new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_WARN, title, TaiBenchRunScreen.Tone.WARN, null, detail);
    }

    @NonNull
    private static TaiBenchRunScreen.Line blocker(@NonNull String title, @NonNull String detail) {
        return new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_ERROR, title, TaiBenchRunScreen.Tone.ERROR, null, detail);
    }
}
