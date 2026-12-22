package com.termux.app.launcher.widget.builtin;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.WeatherController;
import com.termux.app.statusbar.WeatherIcons;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What the weather widget shows, already formatted: the current reading, the next hours and the
 * coming days. Built from the shared {@link WeatherController.Weather} or from the design's sample
 * values for the picker, so the view only lays it out. The static helpers are the pure parts —
 * which hours are "next", where a day's range sits on the week's scale, which glyph and tone a
 * sky gets — and are tested on their own.
 */
public final class WeatherWidgetModel {
    /** How a sky glyph is tinted: the sun warm, the moon primary, everything else muted. */
    enum Tone { SUN, MOON, CLOUD }

    /** Which of today's sun times comes next: the sunrise, the sunset, or neither (after dark). */
    enum Sun { NONE, RISE, SET }

    static final int HOURLY_MAX = 5;
    static final int FORECAST_DAYS = 5;

    static final class Hour {
        /** "14". */
        @NonNull final String label;
        /** "14:00", in the user's 12- or 24-hour habit; the strip uses it where it fits. */
        @NonNull final String longLabel;
        @NonNull final String glyph;
        @NonNull final Tone tone;
        @NonNull final String temp;
        Hour(@NonNull String label, @NonNull String longLabel, @NonNull String glyph,
             @NonNull Tone tone, @NonNull String temp) {
            this.label = label; this.longLabel = longLabel; this.glyph = glyph; this.tone = tone;
            this.temp = temp;
        }
    }

    static final class Day {
        @NonNull final String name;
        @NonNull final String glyph;
        @NonNull final Tone tone;
        @NonNull final String low;
        @NonNull final String high;
        /** Where the day's low and high sit on the shown days' common scale, 0..1. */
        final float start;
        final float end;
        Day(@NonNull String name, @NonNull String glyph, @NonNull Tone tone, @NonNull String low,
            @NonNull String high, float start, float end) {
            this.name = name; this.glyph = glyph; this.tone = tone; this.low = low; this.high = high;
            this.start = start; this.end = end;
        }
    }

    /** Short place name, empty when unknown. */
    @NonNull final String place;
    /** "34°". */
    @NonNull final String temp;
    /** "34", for the spoken description. */
    @NonNull final String tempBare;
    /** "Clear"; empty for a code the table does not know. */
    @NonNull final String condition;
    @NonNull final String glyph;
    @NonNull final Tone tone;
    /** Today's high and low without the degree sign; empty when there is no daily entry. */
    @NonNull final String high;
    @NonNull final String low;
    /** Relative humidity in percent, -1 when unknown. */
    final int humidityPct;
    /** Wind speed in km/h, -1 when unknown. */
    final int windKmh;
    /** The chance of rain this hour in percent, -1 when unknown. */
    final int rainPct;
    /** Which sun time comes next today, and when, as "19:42" or "7:42"; empty with {@link Sun#NONE}. */
    @NonNull final Sun sun;
    @NonNull final String sunTime;
    @NonNull final List<Hour> hours;
    @NonNull final List<Day> days;
    /** Minutes since the data was fetched once it is older than the cache lifetime, else -1. */
    final int staleMinutes;

    WeatherWidgetModel(@NonNull String place, @NonNull String temp, @NonNull String tempBare,
                       @NonNull String condition, @NonNull String glyph, @NonNull Tone tone,
                       @NonNull String high, @NonNull String low, int humidityPct, int windKmh,
                       int rainPct, @NonNull Sun sun, @NonNull String sunTime,
                       @NonNull List<Hour> hours, @NonNull List<Day> days) {
        this(place, temp, tempBare, condition, glyph, tone, high, low, humidityPct, windKmh,
            rainPct, sun, sunTime, hours, days, -1);
    }

    WeatherWidgetModel(@NonNull String place, @NonNull String temp, @NonNull String tempBare,
                       @NonNull String condition, @NonNull String glyph, @NonNull Tone tone,
                       @NonNull String high, @NonNull String low, int humidityPct, int windKmh,
                       int rainPct, @NonNull Sun sun, @NonNull String sunTime,
                       @NonNull List<Hour> hours, @NonNull List<Day> days, int staleMinutes) {
        this.staleMinutes = staleMinutes;
        this.place = place; this.temp = temp; this.tempBare = tempBare;
        this.condition = condition; this.glyph = glyph; this.tone = tone;
        this.high = high; this.low = low;
        this.humidityPct = humidityPct; this.windKmh = windKmh;
        this.rainPct = rainPct;
        this.sun = sunTime.isEmpty() ? Sun.NONE : sun;
        this.sunTime = this.sun == Sun.NONE ? "" : sunTime;
        this.hours = hours; this.days = days;
    }

    boolean hasRange() { return !high.isEmpty() && !low.isEmpty(); }

    // ----- building -------------------------------------------------------------------------

    /** The widget's view of a valid forecast, read at {@code now}, with 24-hour times. */
    @NonNull static WeatherWidgetModel from(@NonNull Context context,
                                            @NonNull WeatherController.Weather weather,
                                            boolean fahrenheit, @NonNull Calendar now) {
        return from(context, weather, fahrenheit, true, now);
    }

    /** The widget's view of a valid forecast, read at {@code now}, times in the user's habit. */
    @NonNull static WeatherWidgetModel from(@NonNull Context context,
                                            @NonNull WeatherController.Weather weather,
                                            boolean fahrenheit, boolean is24Hour,
                                            @NonNull Calendar now) {
        return from(context, weather, fahrenheit, is24Hour, now, false);
    }

    /**
     * As above; {@code refreshFailed} says a refresh failed since the forecast was fetched, which
     * is what lets an old forecast say its age ({@link #staleMinutes}).
     */
    @NonNull static WeatherWidgetModel from(@NonNull Context context,
                                            @NonNull WeatherController.Weather weather,
                                            boolean fahrenheit, boolean is24Hour,
                                            @NonNull Calendar now, boolean refreshFailed) {
        String high = "", low = "";
        if (!weather.daily.isEmpty()) {
            WeatherController.Daily today = weather.daily.get(0);
            high = WeatherController.formatTempBare(today.maxC, fahrenheit);
            low = WeatherController.formatTempBare(today.minC, fahrenheit);
        }

        List<Hour> hours = new ArrayList<>();
        List<String> isos = new ArrayList<>(weather.hourly.size());
        for (WeatherController.Hourly h : weather.hourly) isos.add(h.iso);
        String hourIso = currentHourIso(now);
        int first = firstUpcoming(isos, hourIso);
        for (int i = Math.max(0, first); i >= 0 && i < weather.hourly.size()
            && hours.size() < HOURLY_MAX; i++) {
            WeatherController.Hourly h = weather.hourly.get(i);
            hours.add(new Hour(hourLabel(h.iso), hourLabelLong(h.iso, is24Hour),
                glyph(h.code, h.isDay), tone(h.code, h.isDay),
                WeatherController.formatTemp(h.tempC, fahrenheit)));
        }
        int rain = -1;
        int thisHour = isos.indexOf(hourIso);
        if (thisHour >= 0) rain = weather.hourly.get(thisHour).precipProb;
        Sun sun = nextSun(weather.sunrise, weather.sunset, weather.sunriseTomorrow, now);
        String sunClock = sun == Sun.SET ? weather.sunset
            : sun == Sun.RISE ? (isBefore(now, weather.sunrise) ? weather.sunrise
                : weather.sunriseTomorrow) : "";
        String sunTime = ClockWidgetFormats.clockText(sunClock, is24Hour);

        // The coming days from tomorrow, on one scale so a bar means the same thing on every row.
        List<Day> days = new ArrayList<>();
        int from = Math.min(1, weather.daily.size());
        int to = Math.min(weather.daily.size(), from + FORECAST_DAYS);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            WeatherController.Daily d = weather.daily.get(i);
            min = Math.min(min, d.minC);
            max = Math.max(max, d.maxC);
        }
        for (int i = from; i < to; i++) {
            WeatherController.Daily d = weather.daily.get(i);
            float[] range = range(d.minC, d.maxC, min, max);
            days.add(new Day(weekday(d.date), glyph(d.code, true), tone(d.code, true),
                WeatherController.formatTemp(d.minC, fahrenheit),
                WeatherController.formatTemp(d.maxC, fahrenheit), range[0], range[1]));
        }

        String condition = WeatherController.describe(context, weather.currentCode);
        if ("—".equals(condition)) condition = "";
        return new WeatherWidgetModel(shortPlace(weather.locationName),
            WeatherController.formatTemp(weather.currentC, fahrenheit),
            WeatherController.formatTempBare(weather.currentC, fahrenheit),
            condition, glyph(weather.currentCode, weather.currentIsDay),
            tone(weather.currentCode, weather.currentIsDay), high, low,
            Double.isNaN(weather.humidityPct) ? -1 : (int) Math.round(weather.humidityPct),
            Double.isNaN(weather.windKmh) ? -1 : (int) Math.round(weather.windKmh),
            rain, sun, sunTime,
            Collections.unmodifiableList(hours), Collections.unmodifiableList(days),
            staleMinutes(weather.fetchedAtMs, now.getTimeInMillis(), refreshFailed));
    }

    /**
     * Minutes since {@code fetchedAtMs} at {@code nowMs} once the data is older than the cache
     * lifetime (at least 1) and a refresh has failed since, else -1. A forecast past its lifetime
     * whose refresh is still to come says nothing either: on a return to Home after half an hour
     * the refresh lands a second later, and the card must not grow an age line only to lose it.
     */
    static int staleMinutes(long fetchedAtMs, long nowMs, boolean refreshFailed) {
        if (!refreshFailed || fetchedAtMs <= 0L) return -1;
        long age = nowMs - fetchedAtMs;
        if (age < WeatherController.CACHE_TTL_MS) return -1;
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, age / 60000L));
    }

    /** The sample's five days, a Wednesday to a Sunday. */
    private static final String[] SAMPLE_DAYS = {"2026-10-07", "2026-10-08", "2026-10-09", "2026-10-10", "2026-10-11"};

    /** The design's sample: Kuwait City at 13:40 on a sunny Tuesday under {@code condition}, the sun setting at 17:12. */
    @NonNull static WeatherWidgetModel sample(@NonNull String condition) {
        List<Hour> hours = new ArrayList<>();
        // hour, temperature, WMO code, is-day
        int[][] hourly = { {14, 35, 0, 1}, {15, 35, 0, 1}, {16, 34, 0, 1}, {17, 32, 3, 1},
            {18, 30, 0, 0} };
        for (int[] h : hourly) {
            boolean day = h[3] == 1;
            hours.add(new Hour(String.valueOf(h[0]), h[0] + ":00", glyph(h[2], day), tone(h[2], day),
                h[1] + "°"));
        }
        List<Day> days = new ArrayList<>();
        // low, high, WMO code
        int[][] forecast = { {24, 36, 0}, {23, 35, 0}, {22, 33, 3}, {23, 34, 0}, {24, 35, 0} };
        for (int i = 0; i < forecast.length; i++) {
            int[] f = forecast[i];
            // The design's own scale for the sample: 20° to 40°.
            float[] range = range(f[0], f[1], 20, 40);
            days.add(new Day(weekday(SAMPLE_DAYS[i]), glyph(f[2], true), tone(f[2], true), f[0] + "°", f[1] + "°",
                range[0], range[1]));
        }
        return new WeatherWidgetModel("Kuwait City", "34°", "34", condition,
            glyph(0, true), Tone.SUN,
            "36", "24", 18, 14, -1, Sun.SET, "17:12", hours, days);
    }

    // ----- pure helpers ---------------------------------------------------------------------

    /** {@code 2026-10-06T13:00} for 13:40 on that day: the provider's key for the current hour. */
    @NonNull public static String currentHourIso(@NonNull Calendar now) {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH':00'", Locale.ROOT).format(now.getTime());
    }

    /**
     * Index of the first hourly entry after the current hour, the design's "next hours" (13:40
     * shows 14, 15, 16...). A stale list wholly in the past answers 0, so the strip still shows
     * its head rather than nothing; an empty list answers -1. ISO local times sort as strings.
     */
    public static int firstUpcoming(@NonNull List<String> isos, @NonNull String currentHourIso) {
        if (isos.isEmpty()) return -1;
        for (int i = 0; i < isos.size(); i++) {
            if (isos.get(i).compareTo(currentHourIso) > 0) return i;
        }
        return 0;
    }

    /** "14" out of {@code 2026-10-06T14:00}; the input itself when it has no time part. */
    @NonNull public static String hourLabel(@NonNull String iso) {
        int t = iso.indexOf('T');
        return t >= 0 && iso.length() >= t + 3 ? iso.substring(t + 1, t + 3) : iso;
    }

    /** "14:00" out of {@code 2026-10-06T14:00}, or "2:00" for a 12-hour habit; empty when unreadable. */
    @NonNull static String hourLabelLong(@NonNull String iso, boolean is24Hour) {
        int t = iso.indexOf('T');
        if (t < 0 || iso.length() < t + 3) return "";
        return ClockWidgetFormats.clockText(iso.substring(t + 1, t + 3) + ":00", is24Hour);
    }

    /**
     * Which of today's sun times comes next at {@code now}: the sunrise before it, the sunset
     * before that, else neither. Both are "HH:mm"; a missing one is skipped.
     */
    @NonNull static Sun nextSun(@NonNull String sunrise, @NonNull String sunset,
                                @NonNull Calendar now) {
        return nextSun(sunrise, sunset, "", now);
    }

    /**
     * As {@link #nextSun(String, String, Calendar)}, but after today's sunset the answer is the
     * sunrise tomorrow, when {@code sunriseTomorrow} ("HH:mm") is known.
     */
    @NonNull static Sun nextSun(@NonNull String sunrise, @NonNull String sunset,
                                @NonNull String sunriseTomorrow, @NonNull Calendar now) {
        if (isBefore(now, sunrise)) return Sun.RISE;
        if (isBefore(now, sunset)) return Sun.SET;
        return sunriseTomorrow.length() == 5 ? Sun.RISE : Sun.NONE;
    }

    /** Whether {@code now}'s clock is before {@code hhmm}; false when that is not "HH:mm". */
    private static boolean isBefore(@NonNull Calendar now, @NonNull String hhmm) {
        String clock = String.format(Locale.ROOT, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY),
            now.get(Calendar.MINUTE));
        return hhmm.length() == 5 && clock.compareTo(hhmm) < 0;
    }

    /**
     * Where a day running {@code low}..{@code high} sits on a scale of {@code min}..{@code max}:
     * the start and end of its range bar, each 0..1. A flat scale draws the bar whole.
     */
    @NonNull static float[] range(double low, double high, double min, double max) {
        double span = max - min;
        if (!(span > 0.01)) return new float[] { 0f, 1f };
        float start = (float) ((low - min) / span);
        float end = (float) ((high - min) / span);
        return new float[] { clamp(start), clamp(Math.max(start, end)) };
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }

    /** "Kuwait City" out of "Kuwait City, Al Asimah": a caption has room for the city only. */
    @NonNull static String shortPlace(@Nullable String name) {
        if (name == null) return "";
        int comma = name.indexOf(',');
        return (comma > 0 ? name.substring(0, comma) : name).trim();
    }

    /** True for the skies the design draws as a sun by day and a moon by night. */
    private static boolean isClearish(int code) { return code == 0 || code == 1 || code == 2; }

    @NonNull static Tone tone(int code, boolean isDay) {
        if (!isClearish(code)) return Tone.CLOUD;
        return isDay ? Tone.SUN : Tone.MOON;
    }

    /**
     * The sky's picture, as the plan's glyph text: {@link WeatherIcons}' key for the code and the
     * is-day flag, which the plan view draws in two tints.
     */
    @NonNull static String glyph(int code, boolean isDay) {
        return WeatherIcons.forCode(code, isDay).key;
    }

    /** "Wed" for {@code 2026-10-07}, in the user's language; the input when it does not parse. */
    @NonNull static String weekday(@NonNull String date) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(date);
            if (d != null) return new SimpleDateFormat("EEE", Locale.getDefault()).format(d);
        } catch (Exception ignored) { }
        return date;
    }
}
