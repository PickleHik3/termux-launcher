package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.WeatherWidgetModel;
import com.termux.app.statusbar.WeatherController;
import com.termux.app.statusbar.WeatherIcons;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * What the Dock's larger weather forms say beyond the temperature: the condition, the day's high
 * and low, and the next hours. Made once per weather answer, never per frame. Pure.
 */
final class DockWeather {

    /** The most hours the three-line form lists; it shows as many as its width holds. */
    static final int MOST_HOURS = 6;

    /** One coming hour: its label ("15"), its sky and its temperature ("24°"). */
    static final class Hour {
        @NonNull final String label;
        @NonNull final WeatherIcons.Icon sky;
        @NonNull final String temperature;

        Hour(@NonNull String label, @NonNull WeatherIcons.Icon sky, @NonNull String temperature) {
            this.label = label;
            this.sky = sky;
            this.temperature = temperature;
        }
    }

    static final DockWeather NONE = new DockWeather("", "", Collections.<Hour>emptyList(), false);

    /** "Clear"; empty before an answer. */
    @NonNull final String condition;
    /** "27° / 18°"; empty when the answer has no day. */
    @NonNull final String highLow;
    @NonNull final List<Hour> hours;
    /** The condition and the day's high and low as one line ("Clear · 27° / 18°"), made once per answer. */
    @NonNull final String line;
    /** Whether temperatures read in Fahrenheit: the readings' heats follow it. */
    final boolean fahrenheit;

    private DockWeather(@NonNull String condition, @NonNull String highLow, @NonNull List<Hour> hours,
                        boolean fahrenheit) {
        this.condition = condition;
        this.highLow = highLow;
        this.hours = hours;
        this.fahrenheit = fahrenheit;
        this.line = condition.isEmpty() ? "" : highLow.isEmpty() ? condition : condition + " \u00b7 " + highLow;
    }

    /** {@code weather} read at {@code now}; {@link #NONE} for no answer or a failed one. */
    @NonNull
    static DockWeather of(@Nullable WeatherController.Weather weather, boolean fahrenheit, @NonNull Calendar now) {
        if (weather == null || !weather.valid) return NONE;
        String condition = WeatherController.describe(weather.currentCode);
        String highLow = "";
        if (!weather.daily.isEmpty()) {
            WeatherController.Daily today = weather.daily.get(0);
            highLow = WeatherController.formatTemp(today.maxC, fahrenheit) + " / "
                + WeatherController.formatTemp(today.minC, fahrenheit);
        }
        List<String> isos = new ArrayList<>(weather.hourly.size());
        for (WeatherController.Hourly hour : weather.hourly) isos.add(hour.iso);
        int first = WeatherWidgetModel.firstUpcoming(isos, WeatherWidgetModel.currentHourIso(now));
        List<Hour> hours = new ArrayList<>(MOST_HOURS);
        for (int i = Math.max(0, first); first >= 0 && i < weather.hourly.size() && hours.size() < MOST_HOURS; i++) {
            WeatherController.Hourly hour = weather.hourly.get(i);
            hours.add(new Hour(WeatherWidgetModel.hourLabel(hour.iso), WeatherIcons.forCode(hour.code, hour.isDay),
                WeatherController.formatTemp(hour.tempC, fahrenheit)));
        }
        return new DockWeather(condition, highLow, Collections.unmodifiableList(hours), fahrenheit);
    }
}
