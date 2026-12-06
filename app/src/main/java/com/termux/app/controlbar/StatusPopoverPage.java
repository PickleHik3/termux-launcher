package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.HardwareStats;
import com.termux.app.statusbar.StatusStatNeedsPolicy;
import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.WeatherController;

import java.util.Locale;

/**
 * What one tab of the status popover shows (#494), pure: two large readings, the line under them and
 * the small facts at the foot. Built from the same sources the status group reads ({@link
 * ReadingDetails}); the view only puts it on screen. A reading with no value says why: the phone
 * does not expose it ({@link Missing#NOT_EXPOSED}), or it has not been read yet ({@link
 * Missing#NOT_YET}); the view shows a dash and speaks the reason.
 */
public final class StatusPopoverPage {

    /** The tabs, in order: the status group's four glyphs. */
    public static final ReadingKind[] TABS = {
        ReadingKind.CPU, ReadingKind.RAM, ReadingKind.BATTERY, ReadingKind.WEATHER};

    /** How many hours of forecast the weather's line covers. */
    public static final int FORECAST_HOURS = 12;

    /** What a reading is called; the view maps each to its words. */
    public enum Label {
        IN_USE, TEMPERATURE, FREE, CHARGE, NOW, FEELS_LIKE,
        CORES, TOP_SPEED, USED, TOTAL, STATUS, HUMIDITY, PLACE
    }

    /** A reading that is a word rather than a number. */
    public enum Word { CHARGING, ON_BATTERY, FULL }

    /** Why a reading has no value. */
    public enum Missing { NOT_EXPOSED, NOT_YET }

    /** How the line's ends are named. */
    public enum Span {
        /** The last samples: from a time ago ({@link #spanMs}) to now. */
        PAST,
        /** The forecast: from now to {@link #FORECAST_HOURS} ahead. */
        FORECAST
    }

    /** One reading: a value, a word, or why there is neither. */
    public static final class Stat {
        @NonNull public final Label label;
        @Nullable public final String value;
        @Nullable public final Word word;
        @Nullable public final Missing missing;

        Stat(@NonNull Label label, @Nullable String value, @Nullable Word word, @Nullable Missing missing) {
            this.label = label;
            this.value = value;
            this.word = word;
            this.missing = missing;
        }

        static Stat of(@NonNull Label label, @NonNull String value) {
            return new Stat(label, value, null, null);
        }

        static Stat word(@NonNull Label label, @NonNull Word word) {
            return new Stat(label, null, word, null);
        }

        static Stat missing(@NonNull Label label, @NonNull Missing missing) {
            return new Stat(label, null, null, missing);
        }
    }

    @NonNull public final ReadingKind tab;
    /** The two large readings. */
    @NonNull public final Stat first;
    @NonNull public final Stat second;
    /** The facts at the foot, each a name and its value. */
    @NonNull public final Stat[] foot;
    /** The line's samples, oldest first, and how many there are. */
    @NonNull public final float[] line;
    public final int lineCount;
    /** The values at the line's bottom and top. */
    public final float lineLow;
    public final float lineHigh;
    @NonNull public final Span span;
    /** How long ago the line starts, for {@link Span#PAST}. */
    public final long spanMs;

    private StatusPopoverPage(@NonNull ReadingKind tab, @NonNull Stat first, @NonNull Stat second,
                              @NonNull Stat[] foot, @NonNull float[] line, int lineCount, float lineLow,
                              float lineHigh, @NonNull Span span, long spanMs) {
        this.tab = tab;
        this.first = first;
        this.second = second;
        this.foot = foot;
        this.line = line;
        this.lineCount = lineCount;
        this.lineLow = lineLow;
        this.lineHigh = lineHigh;
        this.span = span;
        this.spanMs = spanMs;
    }

    /** The tab of what is playing: last in the row, there only while something plays. */
    public static final ReadingKind MEDIA_TAB = ReadingKind.MEDIA;

    /** Whether {@code tab} stands in the row now; {@code media} is whether something plays. */
    public static boolean hasTab(@NonNull ReadingKind tab, boolean media) {
        return tab.isGlyph() || (tab == MEDIA_TAB && media);
    }

    /**
     * The tab the popover opens on: the glyph tapped (what is playing, while it plays), else the
     * reading the status group shows when it has a tab, else the first.
     */
    @NonNull
    public static ReadingKind openingTab(@Nullable ReadingKind tapped, @NonNull ReadingKind shown,
                                         boolean media) {
        if (tapped != null && hasTab(tapped, media)) return tapped;
        if (hasTab(shown, media)) return shown;
        return TABS[0];
    }

    /** The tab to stay on once the row changes: {@code current}, or the first when it has gone. */
    @NonNull
    public static ReadingKind settledTab(@NonNull ReadingKind current, boolean media) {
        return hasTab(current, media) ? current : TABS[0];
    }

    /**
     * {@code tab}'s page from {@code details} at {@code nowMs}; {@code hourCutoff} is the hour being
     * lived through as the forecast writes it ({@code 2026-07-22T15:00}), where the weather's line
     * starts.
     */
    @NonNull
    public static StatusPopoverPage of(@NonNull ReadingKind tab, @NonNull ReadingDetails details,
                                       boolean fahrenheit, @NonNull String hourCutoff, long nowMs) {
        switch (tab) {
            case RAM: return ram(details, nowMs);
            case BATTERY: return battery(details, fahrenheit, nowMs);
            case WEATHER: return weather(details, fahrenheit, hourCutoff);
            case CPU:
            default: return cpu(details, fahrenheit, nowMs);
        }
    }

    @NonNull
    private static StatusPopoverPage cpu(@NonNull ReadingDetails d, boolean fahrenheit, long nowMs) {
        SystemStatsController.Stats stats = d.stats;
        HardwareStats hw = stats == null ? null : stats.hardware;
        Stat use = stats == null ? Stat.missing(Label.IN_USE, Missing.NOT_YET)
            : stats.cpuPercent >= 0 ? Stat.of(Label.IN_USE, percent(stats.cpuPercent))
            : stats.directCpu < 0 ? Stat.missing(Label.IN_USE, Missing.NOT_EXPOSED)
            : Stat.missing(Label.IN_USE, Missing.NOT_YET);
        Stat temp = hw == null ? Stat.missing(Label.TEMPERATURE, Missing.NOT_YET)
            : known(hw.cpuTempC) ? Stat.of(Label.TEMPERATURE, degrees(hw.cpuTempC, fahrenheit, true))
            : known(hw.socTempC) ? Stat.of(Label.TEMPERATURE, degrees(hw.socTempC, fahrenheit, true))
            : Stat.missing(Label.TEMPERATURE, Missing.NOT_EXPOSED);
        Stat cores = stats == null || stats.cores <= 0 ? Stat.missing(Label.CORES, Missing.NOT_YET)
            : Stat.of(Label.CORES, String.valueOf(stats.cores));
        int maxMhz = topMhz(hw);
        Stat speed = hw == null ? Stat.missing(Label.TOP_SPEED, Missing.NOT_YET)
            : maxMhz > 0 ? Stat.of(Label.TOP_SPEED, String.format(Locale.ROOT, "%.2f GHz", maxMhz / 1000f))
            : Stat.missing(Label.TOP_SPEED, Missing.NOT_EXPOSED);
        return past(ReadingKind.CPU, use, temp, new Stat[] {cores, speed}, d.cpu, nowMs);
    }

    @NonNull
    private static StatusPopoverPage ram(@NonNull ReadingDetails d, long nowMs) {
        SystemStatsController.Stats stats = d.stats;
        boolean known = stats != null && stats.memTotalKb > 0;
        Stat use = known ? Stat.of(Label.IN_USE,
            percent((int) Math.round(100.0 * stats.memUsedKb / stats.memTotalKb)))
            : Stat.missing(Label.IN_USE, Missing.NOT_YET);
        Stat free = known && stats.memAvailKb > 0 ? Stat.of(Label.FREE, gigabytes(stats.memAvailKb))
            : Stat.missing(Label.FREE, known ? Missing.NOT_EXPOSED : Missing.NOT_YET);
        Stat used = known ? Stat.of(Label.USED, gigabytes(stats.memUsedKb))
            : Stat.missing(Label.USED, Missing.NOT_YET);
        Stat total = known ? Stat.of(Label.TOTAL, gigabytes(stats.memTotalKb))
            : Stat.missing(Label.TOTAL, Missing.NOT_YET);
        return past(ReadingKind.RAM, use, free, new Stat[] {used, total}, d.ram, nowMs);
    }

    @NonNull
    private static StatusPopoverPage battery(@NonNull ReadingDetails d, boolean fahrenheit, long nowMs) {
        Stat charge = d.batteryPercent >= 0 ? Stat.of(Label.CHARGE, percent(d.batteryPercent))
            : Stat.missing(Label.CHARGE, d.batteryRead ? Missing.NOT_EXPOSED : Missing.NOT_YET);
        Stat temp = d.batteryTenths > 0
            ? Stat.of(Label.TEMPERATURE, degrees(d.batteryTenths / 10f, fahrenheit, true))
            : Stat.missing(Label.TEMPERATURE, d.batteryRead ? Missing.NOT_EXPOSED : Missing.NOT_YET);
        Stat status = !d.batteryRead || d.batteryPercent < 0
            ? Stat.missing(Label.STATUS, d.batteryRead ? Missing.NOT_EXPOSED : Missing.NOT_YET)
            : Stat.word(Label.STATUS, d.batteryFull ? Word.FULL
                : d.batteryCharging ? Word.CHARGING : Word.ON_BATTERY);
        return past(ReadingKind.BATTERY, charge, temp, new Stat[] {status}, d.battery, nowMs);
    }

    @NonNull
    private static StatusPopoverPage weather(@NonNull ReadingDetails d, boolean fahrenheit,
                                             @NonNull String hourCutoff) {
        WeatherController.Weather w = d.weather;
        boolean valid = w != null && w.valid;
        Stat now = valid && known(w.currentC) ? Stat.of(Label.NOW, degrees((float) w.currentC, fahrenheit, false))
            : Stat.missing(Label.NOW, Missing.NOT_YET);
        Stat feels = !valid ? Stat.missing(Label.FEELS_LIKE, Missing.NOT_YET)
            : known(w.feelsLikeC) ? Stat.of(Label.FEELS_LIKE, degrees((float) w.feelsLikeC, fahrenheit, false))
            : Stat.missing(Label.FEELS_LIKE, Missing.NOT_EXPOSED);
        Stat humidity = !valid ? Stat.missing(Label.HUMIDITY, Missing.NOT_YET)
            : known(w.humidityPct) ? Stat.of(Label.HUMIDITY, percent((int) Math.round(w.humidityPct)))
            : Stat.missing(Label.HUMIDITY, Missing.NOT_EXPOSED);
        Stat[] foot = valid && !w.locationName.isEmpty()
            ? new Stat[] {humidity, Stat.of(Label.PLACE, w.locationName)} : new Stat[] {humidity};
        float[] line = new float[FORECAST_HOURS + 1];
        int count = 0;
        if (valid) {
            for (WeatherController.Hourly h : w.hourly) {
                if (h.iso.compareTo(hourCutoff) < 0 || !known(h.tempC)) continue;
                line[count++] = (float) (fahrenheit ? h.tempC * 9d / 5d + 32d : h.tempC);
                if (count == line.length) break;
            }
        }
        float[] range = new float[2];
        Sparkline.range(line, count, 4f, range);
        return new StatusPopoverPage(ReadingKind.WEATHER, now, feels, foot, line, count, range[0],
            range[1], Span.FORECAST, 0L);
    }

    @NonNull
    private static StatusPopoverPage past(@NonNull ReadingKind tab, @NonNull Stat first, @NonNull Stat second,
                                          @NonNull Stat[] foot, @NonNull ReadingHistory history, long nowMs) {
        float[] line = new float[ReadingHistory.CAPACITY];
        int count = history.copyTo(line);
        return new StatusPopoverPage(tab, first, second, foot, line, count, 0f, 100f, Span.PAST,
            history.spanMs(nowMs));
    }

    private static int topMhz(@Nullable HardwareStats hw) {
        if (hw == null) return -1;
        int top = -1;
        for (HardwareStats.Cluster cluster : hw.clusters) top = Math.max(top, cluster.maxMhz);
        return top;
    }

    private static boolean known(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    @NonNull
    static String percent(int value) {
        return Math.max(0, Math.min(100, value)) + "%";
    }

    @NonNull
    static String degrees(float celsius, boolean fahrenheit, boolean unit) {
        float value = fahrenheit ? celsius * 9f / 5f + 32f : celsius;
        return Math.round(value) + (unit ? (fahrenheit ? "°F" : "°C") : "°");
    }

    @NonNull
    static String gigabytes(long kb) {
        return String.format(Locale.ROOT, "%.1f GB", kb / (1024f * 1024f));
    }
}
