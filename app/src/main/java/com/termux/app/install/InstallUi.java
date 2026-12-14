package com.termux.app.install;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.material.M3;

/**
 * The install screen's parts that are not the screen's own logic: the meters and their cards,
 * the chips, the log's look, the end card's words and the summary.
 */
public final class InstallUi {

    private InstallUi() {}

    /** One second's meters, with their last minute. -1 where a value is not known. */
    public static final class MeterValues {
        public final long download;
        public final int cpu;
        public final long free;
        public final long total;
        @NonNull public final InstallMeters.History downloadHistory;
        public final float downloadMax;
        @NonNull public final InstallMeters.History cpuHistory;
        @NonNull public final InstallMeters.History freeHistory;

        MeterValues(long download, int cpu, long free, long total, @NonNull InstallMeters.History downloadHistory,
                    @NonNull InstallMeters.History cpuHistory, @NonNull InstallMeters.History freeHistory) {
            this.download = download;
            this.cpu = cpu;
            this.free = free;
            this.total = total;
            this.downloadHistory = downloadHistory;
            this.downloadMax = downloadHistory.max();
            this.cpuHistory = cpuHistory;
            this.freeHistory = freeHistory;
        }
    }

    /** The meters for one showing of the screen: started and stopped with it. */
    public static final class Meters {
        public interface Listener {
            @MainThread
            void onMeters(@NonNull MeterValues values);
        }

        // The graphs outlive the screen, so a turn of the phone or a look away and back keeps them.
        // Main thread only. A new run, or a gap longer than the graphs show, starts them over.
        private static final InstallMeters.History download = new InstallMeters.History();
        private static final InstallMeters.History cpu = new InstallMeters.History();
        private static final InstallMeters.History free = new InstallMeters.History();
        private static long sRunStartedAtMs = -1;
        private static long sLastSampleAtMs = -1;

        @NonNull private final InstallSampler sampler;
        @NonNull private final InstallRun run;

        public Meters(@NonNull InstallRun run, @NonNull Listener listener) {
            this.run = run;
            sampler = new InstallSampler(run, reading -> {
                // The run these bars belong to, read as they are drawn: Try again or a queued job
                // starts a new one while the screen stays.
                long startedAt = run.snapshot().startedAtMs;
                if (startedAt != sRunStartedAtMs) {
                    download.clear();
                    cpu.clear();
                    free.clear();
                    sRunStartedAtMs = startedAt;
                }
                // A new sampler's first reading has no rate yet: no bar, rather than a false zero.
                if (reading.downloadPerSecond >= 0) download.add(reading.downloadPerSecond);
                if (reading.cpuPercent >= 0) cpu.add(reading.cpuPercent);
                if (reading.freeBytes >= 0) free.add(reading.freeBytes);
                sLastSampleAtMs = android.os.SystemClock.elapsedRealtime();
                listener.onMeters(new MeterValues(reading.downloadPerSecond, reading.cpuPercent,
                    reading.freeBytes, reading.totalBytes, download, cpu, free));
            });
        }

        @MainThread public void start() {
            long startedAt = run.snapshot().startedAtMs;
            if (keepsGraphs(sRunStartedAtMs, startedAt, sLastSampleAtMs,
                    android.os.SystemClock.elapsedRealtime())) {
                sampler.start();
                return;
            }
            download.clear();
            cpu.clear();
            free.clear();
            sRunStartedAtMs = startedAt;
            sLastSampleAtMs = -1;
            sampler.start();
        }

        /**
         * Whether the graphs drawn so far still belong on screen: the same run, sampled within
         * the span the graphs show. Pure.
         */
        static boolean keepsGraphs(long shownRunStartedAtMs, long runStartedAtMs, long lastSampleAtMs,
                                   long nowMs) {
            return shownRunStartedAtMs == runStartedAtMs && lastSampleAtMs >= 0
                && nowMs - lastSampleAtMs <= InstallMeters.HISTORY * InstallSampler.PERIOD_MS;
        }

        @MainThread public void stop() { sampler.stop(); }
    }

    /** A meter: its name, its value, and its last minute as bars. */
    public static final class MeterCard {
        @NonNull public final LinearLayout view;
        @NonNull private final TextView label;
        @NonNull private final TextView value;
        @NonNull private final MeterBarsView bars;

        public MeterCard(@NonNull Context context, @NonNull String name) {
            view = new LinearLayout(context);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setBackground(outlined(context, dp(context, 16)));
            int pad = dp(context, 12);
            view.setPadding(pad, dp(context, 10), pad, pad);
            label = new TextView(context);
            label.setText(name);
            label.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceLabelMedium));
            label.setTextColor(M3.onSurfaceVariant(context));
            label.setMaxLines(1);
            // A long name at a large font shrinks rather than losing its end.
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(label, 9,
                Math.max(10, Math.round(label.getTextSize() / context.getResources().getDisplayMetrics().scaledDensity)),
                1, TypedValue.COMPLEX_UNIT_SP);
            view.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(label.getLineHeight() * 1.05f)));
            value = new TextView(context);
            value.setTypeface(Typeface.MONOSPACE);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            value.setTextColor(M3.onSurface(context));
            value.setSingleLine(true);
            value.setEllipsize(android.text.TextUtils.TruncateAt.END);
            value.setText(R.string.install_meter_none);
            LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            valueLp.topMargin = dp(context, 2);
            view.addView(value, valueLp);
            bars = new MeterBarsView(context, M3.primary(context));
            LinearLayout.LayoutParams barsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 28));
            barsLp.topMargin = dp(context, 8);
            view.addView(bars, barsLp);
        }

        public void set(@NonNull String text, @NonNull InstallMeters.History history, float max) {
            if (!text.contentEquals(value.getText())) value.setText(text);
            bars.setValues(history, max);
        }

        /** The value, with {@code lit} of {@code of} rising bars in place of a history: a level. */
        public void setLevel(@NonNull String text, int lit, int of) {
            if (!text.contentEquals(value.getText())) value.setText(text);
            bars.setLevel(lit, of);
        }

        /** The name, for a meter whose name says its state (Battery, Charging). */
        public void setLabel(@NonNull String name) {
            if (!name.contentEquals(label.getText())) label.setText(name);
        }

        /** Only the value: the bars keep what they drew. */
        public void setText(@NonNull String text) {
            if (!text.contentEquals(value.getText())) value.setText(text);
        }

        /** The bars' colour: the primary by default; a warning or error tone for a reading that is. */
        public void setColor(@ColorInt int color) {
            bars.setColor(color);
        }
    }

    /** A small pill for the count and the percent. */
    @NonNull
    public static TextView chip(@NonNull Context context) {
        TextView chip = new TextView(context);
        chip.setTypeface(Typeface.MONOSPACE);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(context, 10), dp(context, 3), dp(context, 10), dp(context, 3));
        tintChip(chip, false);
        return chip;
    }

    /** Colours a chip: the primary container, or the error container when the run ended badly. */
    public static void tintChip(@NonNull TextView chip, boolean bad) {
        Context context = chip.getContext();
        @ColorInt int fill = bad ? M3.color(context, com.google.android.material.R.attr.colorErrorContainer, com.google.android.material.R.color.m3_sys_color_dark_error_container)
            : M3.color(context, com.google.android.material.R.attr.colorPrimaryContainer, com.google.android.material.R.color.m3_sys_color_dark_primary_container);
        @ColorInt int on = bad ? M3.color(context, com.google.android.material.R.attr.colorOnErrorContainer, com.google.android.material.R.color.m3_sys_color_dark_on_error_container)
            : M3.color(context, com.google.android.material.R.attr.colorOnPrimaryContainer, com.google.android.material.R.color.m3_sys_color_dark_on_primary_container);
        Object tag = chip.getTag();
        if (tag instanceof Integer && (Integer) tag == fill) return;
        chip.setTag(fill);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(context, 100));
        pill.setColor(fill);
        chip.setBackground(pill);
        chip.setTextColor(on);
    }

    /** A card's outline: no fill, the outline-variant stroke. */
    @NonNull
    public static GradientDrawable outlined(@NonNull Context context, int radius) {
        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(radius);
        card.setStroke(dp(context, 1), M3.outlineVariant(context));
        return card;
    }

    /** The end card's fill: a raised surface when it worked, the error container when not. */
    @NonNull
    public static GradientDrawable filled(@NonNull Context context, int radius, boolean bad) {
        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(radius);
        card.setColor(bad ? M3.color(context, com.google.android.material.R.attr.colorErrorContainer, com.google.android.material.R.color.m3_sys_color_dark_error_container)
            : M3.surfaceContainerHigh(context));
        return card;
    }

    /** What a finished run did, as label-over-value pairs two to a row; what is not known is left out. */
    public static void summary(@NonNull LinearLayout into, @Nullable InstallRun.Summary summary) {
        into.removeAllViews();
        if (summary == null) return;
        Context context = into.getContext();
        java.util.List<String[]> cells = new java.util.ArrayList<>();
        if (summary.downloadedBytes > 0) {
            cells.add(new String[] {context.getString(R.string.install_summary_downloaded),
                Formatter.formatShortFileSize(context, summary.downloadedBytes)});
        }
        if (summary.elapsedMs >= 0) {
            cells.add(new String[] {context.getString(R.string.install_summary_time),
                elapsed(context, summary.elapsedMs)});
        }
        if (summary.packages > 0) {
            cells.add(new String[] {context.getString(R.string.install_summary_packages),
                String.valueOf(summary.packages)});
        }
        if (summary.spaceUsedBytes > 0) {
            cells.add(new String[] {context.getString(R.string.install_summary_space),
                Formatter.formatShortFileSize(context, summary.spaceUsedBytes)});
        }
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.topMargin = dp(context, 8);
                into.addView(row, rowLp);
            }
            LinearLayout cell = new LinearLayout(context);
            cell.setOrientation(LinearLayout.VERTICAL);
            TextView label = new TextView(context);
            label.setText(cells.get(i)[0]);
            label.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceLabelMedium));
            label.setTextColor(M3.onSurfaceVariant(context));
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(label);
            TextView value = new TextView(context);
            value.setText(cells.get(i)[1]);
            value.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyLarge));
            value.setTextColor(M3.onSurface(context));
            value.setSingleLine(true);
            cell.addView(value);
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        if (row != null && cells.size() % 2 == 1) {
            row.addView(new android.view.View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    /** "6 min, 12 sec", in the phone's language. */
    @NonNull
    static String elapsed(@NonNull Context context, long ms) {
        long seconds = Math.max(1, ms / 1000);
        java.util.Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        android.icu.text.MeasureFormat format = android.icu.text.MeasureFormat.getInstance(locale,
            android.icu.text.MeasureFormat.FormatWidth.SHORT);
        long h = seconds / 3600;
        long m = seconds % 3600 / 60;
        long s = seconds % 60;
        java.util.List<android.icu.util.Measure> parts = new java.util.ArrayList<>();
        if (h > 0) parts.add(new android.icu.util.Measure(h, android.icu.util.MeasureUnit.HOUR));
        if (m > 0) parts.add(new android.icu.util.Measure(m, android.icu.util.MeasureUnit.MINUTE));
        if (h == 0 && (s > 0 || parts.isEmpty())) parts.add(new android.icu.util.Measure(s, android.icu.util.MeasureUnit.SECOND));
        return format.formatMeasures(parts.toArray(new android.icu.util.Measure[0]));
    }

    /** The heading and sentence a run that did not finish ends on. */
    @NonNull
    public static int[] endWords(@NonNull InstallRun.State state, @NonNull InstallLog.Failure failure) {
        if (state == InstallRun.State.STOPPED) {
            return new int[] {R.string.install_stopped_title, R.string.install_stopped};
        }
        if (state == InstallRun.State.INTERRUPTED) {
            return new int[] {R.string.install_interrupted_title, R.string.install_interrupted};
        }
        switch (failure) {
            case NO_NETWORK: return new int[] {R.string.install_fail_network_title, R.string.install_fail_network};
            case NO_SPACE: return new int[] {R.string.install_fail_space_title, R.string.install_fail_space};
            case LOCKED: return new int[] {R.string.install_fail_locked_title, R.string.install_fail_locked};
            case NOT_FOUND: return new int[] {R.string.install_fail_not_found_title, R.string.install_fail_not_found};
            default: return new int[] {R.string.install_fail_unknown_title, R.string.install_fail_unknown};
        }
    }

    /** A log line's sign. */
    @NonNull
    public static String glyph(@NonNull InstallLog.Sign sign) {
        switch (sign) {
            case DOWNLOAD: return "↓";
            case UNPACK: return "▸";
            case SETUP: return "✓";
            case WARNING: return "!";
            case ERROR: return "×";
            default: return "·";
        }
    }

    /** The log's type and colours, read once per screen. */
    public static final class LogStyle {
        public final int signWidth;
        @ColorInt private final int text;
        @ColorInt private final int quiet;
        @ColorInt private final int accent;
        @ColorInt private final int warning;
        @ColorInt private final int error;

        public LogStyle(@NonNull Context context) {
            signWidth = dp(context, 18);
            text = M3.onSurface(context);
            quiet = M3.onSurfaceVariant(context);
            accent = M3.primary(context);
            warning = M3.color(context, com.google.android.material.R.attr.colorTertiary, com.google.android.material.R.color.m3_sys_color_dark_tertiary);
            error = M3.error(context);
        }

        @NonNull
        public TextView sign(@NonNull Context context) {
            TextView view = text(context);
            // The signs come from one font, so none stands out by falling back to another.
            view.setTypeface(Typeface.DEFAULT_BOLD);
            return view;
        }

        @NonNull
        public TextView text(@NonNull Context context) {
            TextView view = new TextView(context);
            view.setTypeface(Typeface.MONOSPACE);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            view.setLineSpacing(dp(context, 2), 1f);
            view.setIncludeFontPadding(false);
            view.setPadding(0, dp(context, 2), 0, dp(context, 2));
            view.setTextIsSelectable(false);
            return view;
        }

        @ColorInt
        public int colour(@NonNull InstallLog.Sign sign) {
            switch (sign) {
                case WARNING: return warning;
                case ERROR: return error;
                case OTHER: return quiet;
                default: return text;
            }
        }

        @ColorInt
        public int signColour(@NonNull InstallLog.Sign sign) {
            switch (sign) {
                case WARNING: return warning;
                case ERROR: return error;
                case OTHER: return quiet;
                default: return accent;
            }
        }
    }

    static int dp(@NonNull Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            context.getResources().getDisplayMetrics()));
    }
}
