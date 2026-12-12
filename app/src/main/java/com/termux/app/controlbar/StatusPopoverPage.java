package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.HardwareStats;
import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.WeatherController;

import java.util.Arrays;
import java.util.Locale;

/**
 * What one tab of the status popover shows (#494), pure. Every tab opens on a hero: its main reading
 * large ({@link #first}) with a second beside it ({@link #second}). Under it, by tab: the processor's
 * and the memory's last minute ({@link #line}) and two facts ({@link #foot}); the memory's share in
 * use ({@link #share}) out of its total ({@link #extra}); the battery's charge drawn ({@link #share}),
 * its estimate ({@link #extra}), its rate and temperature ({@link #foot}) and what it is plugged into
 * ({@link #source}); the weather's sky, the hours ahead ({@link #hours}), the place ({@link #extra})
 * and the humidity. Built from what the status group reads ({@link ReadingDetails}); the view only
 * puts it on screen. A reading with no value says why: the phone does not expose it ({@link
 * Missing#NOT_EXPOSED}), or it has not been read yet ({@link Missing#NOT_YET}); the view shows a
 * dash and speaks the reason.
 */
public final class StatusPopoverPage {

    /** The tabs, in order: the status group's four glyphs. */
    public static final ReadingKind[] TABS = {
        ReadingKind.CPU, ReadingKind.RAM, ReadingKind.BATTERY, ReadingKind.WEATHER};

    /** How many hours ahead the weather tab lists, this one first. */
    public static final int HOURS = 5;

    /** What a reading is called; the view maps each to its words. */
    public enum Label {
        CPU_IN_USE, TEMPERATURE, CORES, TOP_SPEED,
        MEMORY_USED, UTILIZATION, USED, FREE, TOTAL,
        CHARGE, STATUS, REMAINING, UNTIL_FULL, DRAIN_RATE, CHARGE_RATE, POWER_SOURCE,
        NOW, CONDITION, HIGH_LOW, FEELS_LIKE, HUMIDITY, PLACE
    }

    /** A reading that is a word rather than a number. */
    public enum Word { CHARGING, ON_BATTERY, FULL, UNPLUGGED, CHARGER, USB, WIRELESS, DOCK }

    /** Why a reading has no value. */
    public enum Missing { NOT_EXPOSED, NOT_YET }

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

    /** One hour ahead on the weather tab: its clock time, its sky and its temperature. */
    public static final class Hour {
        /** "14:00". */
        @NonNull public final String time;
        public final int code;
        public final boolean day;
        /** "16°". */
        @NonNull public final String temperature;

        Hour(@NonNull String time, int code, boolean day, @NonNull String temperature) {
            this.time = time;
            this.code = code;
            this.day = day;
            this.temperature = temperature;
        }
    }

    private static final Stat[] NONE = new Stat[0];
    private static final Hour[] NO_HOURS = new Hour[0];

    @NonNull public final ReadingKind tab;
    /** The hero's large reading and the one beside it. */
    @NonNull public final Stat first;
    @NonNull public final Stat second;
    /**
     * The facts under the hero: cores and top speed; memory used and free; the battery's rate and
     * temperature; the weather's feels-like and humidity.
     */
    @NonNull public final Stat[] foot;
    /** The battery's status; the weather's sky in words. Null elsewhere. */
    @Nullable public final Stat note;
    /** The memory's total; the battery's estimate; the weather's place. Null elsewhere. */
    @Nullable public final Stat extra;
    /** What the battery is plugged into. Null elsewhere. */
    @Nullable public final Stat source;
    /**
     * The memory's share in use, the battery's charge, or where now stands in today's range, 0..1;
     * -1 unknown.
     */
    public final float share;
    /** Whether the battery charges (its estimate is time until full). */
    public final boolean charging;
    /** The weather's sky now: its code and whether it is day; -1 unknown. */
    public final int sky;
    public final boolean skyDay;
    /** The hours ahead, this one first. */
    @NonNull public final Hour[] hours;
    /** The line's samples, oldest first, and how many there are, between 0 and 100. */
    @NonNull public final float[] line;
    public final int lineCount;
    /** How long ago the line starts. */
    public final long spanMs;

    private StatusPopoverPage(@NonNull Builder b) {
        tab = b.tab;
        first = b.first;
        second = b.second;
        foot = b.foot;
        note = b.note;
        extra = b.extra;
        source = b.source;
        share = b.share;
        charging = b.charging;
        sky = b.sky;
        skyDay = b.skyDay;
        hours = b.hours;
        line = b.line;
        lineCount = b.lineCount;
        spanMs = b.spanMs;
    }

    private static final class Builder {
        @NonNull final ReadingKind tab;
        @NonNull final Stat first;
        @NonNull final Stat second;
        @NonNull Stat[] foot = NONE;
        @Nullable Stat note;
        @Nullable Stat extra;
        @Nullable Stat source;
        float share = -1f;
        boolean charging;
        int sky = -1;
        boolean skyDay = true;
        @NonNull Hour[] hours = NO_HOURS;
        @NonNull float[] line = new float[0];
        int lineCount;
        long spanMs;

        Builder(@NonNull ReadingKind tab, @NonNull Stat first, @NonNull Stat second) {
            this.tab = tab;
            this.first = first;
            this.second = second;
        }

        Builder history(@NonNull ReadingHistory history, long nowMs) {
            line = new float[ReadingHistory.CAPACITY];
            lineCount = history.copyTo(line);
            spanMs = history.spanMs(nowMs);
            return this;
        }
    }

    /** The tab of what is playing: last in the row, there only while something plays. */
    public static final ReadingKind MEDIA_TAB = ReadingKind.MEDIA;

    /** Whether {@code tab} stands in the row now; {@code media} is whether something plays. */
    public static boolean hasTab(@NonNull ReadingKind tab, boolean media) {
        return tab.isGlyph() || (tab == MEDIA_TAB && media);
    }

    /** Whether {@code tab} has a process list behind its More button. */
    public static boolean hasProcesses(@NonNull ReadingKind tab) {
        return tab == ReadingKind.CPU || tab == ReadingKind.RAM;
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
     * lived through as the forecast writes it ({@code 2026-07-22T15:00}), where the weather's hours
     * start.
     */
    @NonNull
    public static StatusPopoverPage of(@NonNull ReadingKind tab, @NonNull ReadingDetails details,
                                       boolean fahrenheit, @NonNull String hourCutoff, long nowMs) {
        switch (tab) {
            case RAM: return ram(details, nowMs);
            case BATTERY: return battery(details, fahrenheit);
            case WEATHER: return weather(details, fahrenheit, hourCutoff);
            case CPU:
            default: return cpu(details, fahrenheit, nowMs);
        }
    }

    @NonNull
    private static StatusPopoverPage cpu(@NonNull ReadingDetails d, boolean fahrenheit, long nowMs) {
        SystemStatsController.Stats stats = d.stats;
        HardwareStats hw = stats == null ? null : stats.hardware;
        Stat use = stats == null ? Stat.missing(Label.CPU_IN_USE, Missing.NOT_YET)
            : stats.cpuPercent >= 0 ? Stat.of(Label.CPU_IN_USE, percent(stats.cpuPercent))
            : stats.directCpu < 0 ? Stat.missing(Label.CPU_IN_USE, Missing.NOT_EXPOSED)
            : Stat.missing(Label.CPU_IN_USE, Missing.NOT_YET);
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
        Builder b = new Builder(ReadingKind.CPU, use, temp).history(d.cpu, nowMs);
        b.foot = new Stat[] {cores, speed};
        return new StatusPopoverPage(b);
    }

    @NonNull
    private static StatusPopoverPage ram(@NonNull ReadingDetails d, long nowMs) {
        SystemStatsController.Stats stats = d.stats;
        boolean known = stats != null && stats.memTotalKb > 0;
        Stat usedBig = known ? Stat.of(Label.MEMORY_USED, gigabytes(stats.memUsedKb))
            : Stat.missing(Label.MEMORY_USED, Missing.NOT_YET);
        Stat use = known ? Stat.of(Label.UTILIZATION,
            percent((int) Math.round(100.0 * stats.memUsedKb / stats.memTotalKb)))
            : Stat.missing(Label.UTILIZATION, Missing.NOT_YET);
        Stat used = known ? Stat.of(Label.USED, gigabytes(stats.memUsedKb))
            : Stat.missing(Label.USED, Missing.NOT_YET);
        Stat free = known && stats.memAvailKb > 0 ? Stat.of(Label.FREE, gigabytes(stats.memAvailKb))
            : Stat.missing(Label.FREE, known ? Missing.NOT_EXPOSED : Missing.NOT_YET);
        Builder b = new Builder(ReadingKind.RAM, usedBig, use).history(d.ram, nowMs);
        b.foot = new Stat[] {used, free};
        b.extra = known ? Stat.of(Label.TOTAL, gigabytes(stats.memTotalKb))
            : Stat.missing(Label.TOTAL, Missing.NOT_YET);
        b.share = known ? clamp01(stats.memUsedKb / (float) stats.memTotalKb) : -1f;
        return new StatusPopoverPage(b);
    }

    @NonNull
    private static StatusPopoverPage battery(@NonNull ReadingDetails d, boolean fahrenheit) {
        Missing absent = d.batteryRead ? Missing.NOT_EXPOSED : Missing.NOT_YET;
        boolean level = d.batteryPercent >= 0;
        Stat charge = level ? Stat.of(Label.CHARGE, percent(d.batteryPercent))
            : Stat.missing(Label.CHARGE, absent);
        Stat temp = d.batteryTenths > 0
            ? Stat.of(Label.TEMPERATURE, degrees(d.batteryTenths / 10f, fahrenheit, true))
            : Stat.missing(Label.TEMPERATURE, absent);
        Stat status = !d.batteryRead || !level ? Stat.missing(Label.STATUS, absent)
            : Stat.word(Label.STATUS, d.batteryFull ? Word.FULL
                : d.batteryCharging ? Word.CHARGING : Word.ON_BATTERY);
        boolean charging = d.batteryCharging && !d.batteryFull;
        // On a charger that holds the battery (a charge limit): neither draining nor filling.
        boolean held = d.batteryPlugged != 0 && !charging;
        BatteryEstimate.Flow flow = d.batteryFlow;
        // The phone's own time to full wins while it charges; otherwise the current says.
        float hours = charging && d.batteryFullInMs > 0L ? d.batteryFullInMs / 3_600_000f
            : BatteryEstimate.hours(d.batteryPercent, flow.microAmpHours(), flow.microAmps(), charging);
        Missing unread = flow.microAmps() > 0f ? Missing.NOT_EXPOSED : Missing.NOT_YET;
        Label estimateLabel = charging ? Label.UNTIL_FULL : Label.REMAINING;
        Stat estimate = d.batteryFull || held || !d.batteryRead ? Stat.missing(estimateLabel, absent)
            : !Float.isNaN(hours) ? Stat.of(estimateLabel, BatteryEstimate.duration(hours))
            : Stat.missing(estimateLabel, unread);
        float rate = BatteryEstimate.percentPerHour(d.batteryPercent, flow.microAmpHours(), flow.microAmps());
        Label rateLabel = charging ? Label.CHARGE_RATE : Label.DRAIN_RATE;
        Stat rateStat = d.batteryFull || held ? Stat.missing(rateLabel, Missing.NOT_EXPOSED)
            : !Float.isNaN(rate) ? Stat.of(rateLabel, BatteryEstimate.rate(rate))
            : Stat.missing(rateLabel, unread);
        Builder b = new Builder(ReadingKind.BATTERY, charge, status);
        b.note = status;
        b.extra = estimate;
        b.foot = new Stat[] {rateStat, temp};
        b.source = d.batteryRead ? Stat.word(Label.POWER_SOURCE, source(d.batteryPlugged))
            : Stat.missing(Label.POWER_SOURCE, Missing.NOT_YET);
        b.share = level ? clamp01(d.batteryPercent / 100f) : -1f;
        b.charging = charging;
        return new StatusPopoverPage(b);
    }

    /** {@code EXTRA_PLUGGED}'s bit as a word (the framework's values: 1 AC, 2 USB, 4 wireless, 8 dock). */
    @NonNull
    static Word source(int plugged) {
        if ((plugged & 1) != 0) return Word.CHARGER;
        if ((plugged & 2) != 0) return Word.USB;
        if ((plugged & 4) != 0) return Word.WIRELESS;
        if ((plugged & 8) != 0) return Word.DOCK;
        return Word.UNPLUGGED;
    }

    @NonNull
    private static StatusPopoverPage weather(@NonNull ReadingDetails d, boolean fahrenheit,
                                             @NonNull String hourCutoff) {
        WeatherController.Weather w = d.weather;
        boolean valid = w != null && w.valid;
        Stat now = valid && known(w.currentC) ? Stat.of(Label.NOW, degrees((float) w.currentC, fahrenheit, false))
            : Stat.missing(Label.NOW, Missing.NOT_YET);
        WeatherController.Daily today = valid ? today(w, hourCutoff) : null;
        boolean range = today != null && known(today.maxC) && known(today.minC);
        Stat highLow = !valid ? Stat.missing(Label.HIGH_LOW, Missing.NOT_YET)
            : range ? Stat.of(Label.HIGH_LOW, degrees((float) today.maxC, fahrenheit, false) + " / "
                + degrees((float) today.minC, fahrenheit, false))
            : Stat.missing(Label.HIGH_LOW, Missing.NOT_EXPOSED);
        Stat feels = !valid ? Stat.missing(Label.FEELS_LIKE, Missing.NOT_YET)
            : known(w.feelsLikeC) ? Stat.of(Label.FEELS_LIKE, degrees((float) w.feelsLikeC, fahrenheit, false))
            : Stat.missing(Label.FEELS_LIKE, Missing.NOT_EXPOSED);
        Stat humidity = !valid ? Stat.missing(Label.HUMIDITY, Missing.NOT_YET)
            : known(w.humidityPct) ? Stat.of(Label.HUMIDITY, percent((int) Math.round(w.humidityPct)))
            : Stat.missing(Label.HUMIDITY, Missing.NOT_EXPOSED);
        Builder b = new Builder(ReadingKind.WEATHER, now, highLow);
        b.foot = new Stat[] {feels, humidity};
        b.note = valid ? Stat.of(Label.CONDITION, WeatherController.describe(w.currentCode))
            : Stat.missing(Label.CONDITION, Missing.NOT_YET);
        b.extra = valid && !w.locationName.isEmpty() ? Stat.of(Label.PLACE, w.locationName)
            : Stat.missing(Label.PLACE, valid ? Missing.NOT_EXPOSED : Missing.NOT_YET);
        if (valid) {
            b.sky = w.currentCode;
            b.skyDay = w.currentIsDay;
            if (range && known(w.currentC) && today.maxC > today.minC) {
                b.share = clamp01((float) ((w.currentC - today.minC) / (today.maxC - today.minC)));
            }
            Hour[] hours = new Hour[HOURS];
            int count = 0;
            for (WeatherController.Hourly h : w.hourly) {
                if (h.iso.length() < 16 || h.iso.compareTo(hourCutoff) < 0 || !known(h.tempC)) continue;
                hours[count++] = new Hour(h.iso.substring(11, 16), h.code, h.isDay,
                    degrees((float) h.tempC, fahrenheit, false));
                if (count == HOURS) break;
            }
            b.hours = count == HOURS ? hours : Arrays.copyOf(hours, count);
        }
        return new StatusPopoverPage(b);
    }

    /** Today's forecast: the day {@code hourCutoff} falls on, else the first listed. */
    @Nullable
    private static WeatherController.Daily today(@NonNull WeatherController.Weather w,
                                                 @NonNull String hourCutoff) {
        if (w.daily.isEmpty()) return null;
        String date = hourCutoff.length() >= 10 ? hourCutoff.substring(0, 10) : "";
        for (WeatherController.Daily day : w.daily) if (day.date.equals(date)) return day;
        return w.daily.get(0);
    }

    /**
     * Where a value's number ends and its unit begins ("10%" at 2, "5.2 GB" at 3, "17°" at 2), so the
     * hero draws the unit smaller; the value's length when it has no unit, 0 when it is not a number.
     */
    public static int unitStart(@NonNull String value) {
        int i = 0;
        if (i < value.length() && value.charAt(i) == '-') i++;
        int digits = i;
        while (i < value.length() && (Character.isDigit(value.charAt(i)) || value.charAt(i) == '.')) i++;
        return i == digits ? 0 : i;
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

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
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
