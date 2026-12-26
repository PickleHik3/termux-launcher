package com.termux.app.launcher.widget.builtin;

import android.app.AlarmManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.statusbar.WeatherController;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What Glance has to say now (glossary: Glance): the date, the weather now and the one item that
 * matters most ({@link GlanceLayoutPlanner#pick}). One reading for everything that shows it, the
 * Home widget ({@link GlanceWidgetView}) and the command palette's Glance line, so both say the
 * same thing and a tap opens the same place.
 *
 * <p>{@link #start} takes the sources the other widgets read ({@link CalendarEventsSource}, the
 * shared {@link WeatherController}, {@link BatterySource}, the minute tick) and calls back when
 * any of them moves; {@link #stop} gives them back. Read {@link #content} or {@link #line} on
 * the callback and compare before drawing: a minute that changes nothing still calls.
 */
public final class GlanceReading implements BatterySource.Listener {

    /** The sky's colour family, for whoever draws the weather glyph. */
    public enum Sky { SUN, MOON, CLOUD }

    /** The reading as plain words and icon keys, for a caller outside the widgets. */
    public static final class Line {
        /** "Wed, Oct 21". */
        @NonNull public final String date;
        /** "21°", or empty with no forecast. */
        @NonNull public final String temp;
        /** The sky's icon, a {@code WeatherIcons} key; empty for none. */
        @NonNull public final String weatherGlyph;
        @NonNull public final Sky sky;
        /** The one item's words, empty for none. */
        @NonNull public final String item;
        /** The item's icon, a {@link WidgetIcons} glyph; empty for none. */
        @NonNull public final String itemGlyph;
        /** Whether the item is a warning (a low battery) and wears the caution ink. */
        public final boolean itemCaution;
        /** The whole line as a screen reader says it. */
        @NonNull public final String spoken;

        public Line(@NonNull String date, @NonNull String temp, @NonNull String weatherGlyph,
             @NonNull Sky sky, @NonNull String item, @NonNull String itemGlyph,
             boolean itemCaution, @NonNull String spoken) {
            this.date = date; this.temp = temp; this.weatherGlyph = weatherGlyph; this.sky = sky;
            this.item = item; this.itemGlyph = itemGlyph; this.itemCaution = itemCaution;
            this.spoken = spoken;
        }

        public boolean hasWeather() { return !temp.isEmpty(); }

        public boolean hasItem() { return !item.isEmpty(); }

        /** Whether {@code other} draws the same line. */
        public boolean sameAs(@Nullable Line other) {
            return other != null && spoken.equals(other.spoken)
                && weatherGlyph.equals(other.weatherGlyph) && sky == other.sky
                && itemGlyph.equals(other.itemGlyph) && itemCaution == other.itemCaution;
        }
    }

    @NonNull private final Context context;
    @NonNull private final BuiltinWidgetServices services;
    private final WeatherController.Listener weatherListener = this::onWeather;
    private final BuiltinWidgetServices.TickListener tickListener = this::changed;
    private final CalendarEventsSource.Listener calendarListener = snapshot -> changed();

    @Nullable private Runnable onChanged;
    @Nullable private WeatherController.Weather weather;
    @Nullable private BatterySource.State battery;
    @Nullable private TermuxAppSharedPreferences preferences;
    /** The item {@link #content} last picked, which {@link #openItem} opens. */
    @Nullable private GlanceLayoutPlanner.Item pickedItem;

    public GlanceReading(@NonNull Context context, @NonNull BuiltinWidgetServices services) {
        this.context = context;
        this.services = services;
    }

    /** Takes the sources; {@code onChanged} runs on the main thread when one of them moves. */
    public void start(@NonNull Runnable onChanged) {
        if (this.onChanged != null) return;
        this.onChanged = onChanged;
        services.addTickListener(tickListener);
        CalendarEventsSource.of(services).subscribe(services, calendarListener);
        BatterySource source = BatterySource.get(context);
        battery = source.latest();
        source.acquire(this);
        // A fresh forecast is replayed synchronously through the listener; a stale one fetches.
        services.acquireWeather(weatherListener);
    }

    /** Gives the sources back. The last forecast is kept, so the next start has it at once. */
    public void stop() {
        if (onChanged == null) return;
        onChanged = null;
        services.removeTickListener(tickListener);
        CalendarEventsSource.of(services).unsubscribe(calendarListener);
        BatterySource.get(context).release(this);
        services.releaseWeather(weatherListener);
    }

    @Override public void onBatteryChanged(@NonNull BatterySource.State state) {
        battery = state;
        changed();
    }

    private void onWeather(@NonNull WeatherController.Weather next) {
        // A failed refresh keeps the forecast already shown: stale beats blank.
        if (next.valid || weather == null || !weather.valid) weather = next;
        changed();
    }

    private void changed() {
        Runnable listener = onChanged;
        if (listener != null) listener.run();
    }

    // ----- what it says ---------------------------------------------------------------------

    /** The reading now, as the widget's planner takes it. */
    @NonNull GlanceLayoutPlanner.Content content() {
        ZonedDateTime now = ZonedDateTime.now();
        String date = ClockWidgetSupport.date("EEEMMMd", now);
        String temp = "", glyph = "";
        WidgetLayoutPlan.Ink sky = WidgetLayoutPlan.Ink.CLOUD;
        WeatherController.Weather forecast = weather;
        if (forecast != null && forecast.valid) {
            WeatherWidgetModel model = weatherModel(forecast);
            temp = model.temp;
            glyph = model.glyph;
            sky = skyInk(model.tone);
        }
        long nowMs = now.toInstant().toEpochMilli();
        long tomorrow = LocalDate.now(now.getZone()).plusDays(1).atStartOfDay(now.getZone())
            .toInstant().toEpochMilli();
        CalendarEventsSource.Snapshot snapshot = CalendarEventsSource.of(services).snapshot();
        BatterySource.State state = battery;
        int percent = state == null || !state.known() ? -1 : state.level;
        boolean charging = state != null && (state.charging || state.plugged);
        GlanceLayoutPlanner.Item item = GlanceLayoutPlanner.pick(nowMs, tomorrow,
            snapshot.permitted ? snapshot.events : Collections.<CalendarEvent>emptyList(), percent, charging,
            nextAlarmMs(), words());
        pickedItem = item;
        return new GlanceLayoutPlanner.Content(date, temp, glyph, sky, item);
    }

    /** The reading now, in plain words. */
    @NonNull public Line line() {
        GlanceLayoutPlanner.Content content = content();
        GlanceLayoutPlanner.Item item = content.item;
        Sky sky = content.weatherInk == WidgetLayoutPlan.Ink.SUN ? Sky.SUN
            : content.weatherInk == WidgetLayoutPlan.Ink.MOON ? Sky.MOON : Sky.CLOUD;
        return new Line(content.date, content.temp, content.weatherGlyph, sky,
            item == null ? "" : item.text, item == null ? "" : item.glyph,
            item != null && item.ink == WidgetLayoutPlan.Ink.CAUTION, describe(content));
    }

    /** Opens what the item {@link #line} or {@link #content} last picked is about, or the calendar with none. */
    public void openItem() {
        open(pickedItem);
    }

    /** Opens the calendar at today. */
    public void openCalendar() {
        CalendarWidgetSupport.openCalendarAt(context, System.currentTimeMillis());
    }

    /** Opens what {@code item} is about: its event, the clock, the battery screen; the calendar for none. */
    void open(@Nullable GlanceLayoutPlanner.Item item) {
        if (item != null && item.event != null) {
            CalendarWidgetSupport.openEvent(context, item.event);
        } else if (item != null && item.kind == GlanceLayoutPlanner.Kind.ALARM) {
            ClockWidgetSupport.openClockApp(context);
        } else if (item != null && item.kind == GlanceLayoutPlanner.Kind.BATTERY_LOW) {
            try {
                context.startActivity(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // No battery screen on this build; nothing opens.
            }
        } else {
            openCalendar();
        }
    }

    @NonNull static WidgetLayoutPlan.Ink skyInk(@NonNull WeatherWidgetModel.Tone tone) {
        switch (tone) {
            case SUN: return WidgetLayoutPlan.Ink.SUN;
            case MOON: return WidgetLayoutPlan.Ink.MOON;
            case CLOUD:
            default: return WidgetLayoutPlan.Ink.CLOUD;
        }
    }

    /** The platform's next alarm clock, or 0 for none. */
    private long nextAlarmMs() {
        try {
            AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            AlarmManager.AlarmClockInfo next = alarms == null ? null : alarms.getNextAlarmClock();
            return next == null ? 0L : next.getTriggerTime();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    private boolean is24() { return DateFormat.is24HourFormat(context); }

    private boolean fahrenheit() {
        if (preferences == null) preferences = TermuxAppSharedPreferences.build(context, false);
        return preferences != null && preferences.isStatusWidgetWeatherFahrenheit();
    }

    /**
     * The weather now, as line one shows it: built again only when the forecast or the unit
     * changed, not on every battery broadcast and minute tick. The temperature, glyph and tone it
     * reads come from the forecast's current conditions alone, never from the time.
     */
    @NonNull private WeatherWidgetModel weatherModel(@NonNull WeatherController.Weather forecast) {
        boolean fahrenheit = fahrenheit();
        WeatherWidgetModel model = shownModel;
        if (model == null || shownModelFor != forecast
            || shownModelFetchedAt != forecast.fetchedAtMs || shownModelFahrenheit != fahrenheit) {
            model = WeatherWidgetModel.from(context, forecast, fahrenheit, is24(), Calendar.getInstance());
            shownModel = model;
            shownModelFor = forecast;
            shownModelFetchedAt = forecast.fetchedAtMs;
            shownModelFahrenheit = fahrenheit;
        }
        return model;
    }

    @Nullable private WeatherWidgetModel shownModel;
    @Nullable private WeatherController.Weather shownModelFor;
    private long shownModelFetchedAt;
    private boolean shownModelFahrenheit;

    /** Line two's words, from the app's strings. */
    @NonNull GlanceLayoutPlanner.Words words() {
        boolean is24 = is24();
        return new GlanceLayoutPlanner.Words() {
            @NonNull @Override public String time(long epochMs) {
                ZonedDateTime at = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMs),
                    ZoneId.systemDefault());
                return is24
                    ? String.format(Locale.ROOT, "%02d:%02d", at.getHour(), at.getMinute())
                    : (ClockWidgetFormats.hoursMinutes(at.toLocalTime(), false) + " "
                        + ClockWidgetFormats.amPm(at.toLocalTime(), false)).trim();
            }
            @NonNull @Override public String untitled() {
                return context.getString(R.string.bw_calendar_untitled);
            }
            @NonNull @Override public String eventSoon(@NonNull String title, @NonNull String time,
                                                       long minutesAway) {
                return context.getString(R.string.bw_glance_event_soon, title, time,
                    away(context, minutesAway));
            }
            @NonNull @Override public String eventToday(@NonNull String title, @NonNull String time) {
                return context.getString(R.string.bw_glance_event_today, title, time);
            }
            @NonNull @Override public String alarm(@NonNull String time) {
                return context.getString(R.string.bw_clock_alarm, time);
            }
            @NonNull @Override public String batteryLow(int percent) {
                return context.getString(R.string.bw_glance_battery_low, percent);
            }
        };
    }

    /** "in 40 min", "in 1 h 20 min", "in 2 h", "now". */
    @NonNull static String away(@NonNull Context context, long minutes) {
        if (minutes <= 0L) return context.getString(R.string.bw_glance_now);
        int hours = (int) (minutes / 60L);
        int rest = (int) (minutes % 60L);
        if (hours == 0) return context.getString(R.string.bw_glance_in_minutes, rest);
        if (rest == 0) return context.getString(R.string.bw_glance_in_hours, hours);
        return context.getString(R.string.bw_glance_in_hours_minutes, hours, rest);
    }

    /** "Wed, Oct 21, 21 degrees, Design review · 15:00 in 40 min". */
    @NonNull String describe(@NonNull GlanceLayoutPlanner.Content content) {
        List<String> said = new ArrayList<>();
        said.add(content.date);
        if (content.hasWeather()) {
            said.add(context.getString(R.string.bw_glance_cd_weather,
                content.temp.replace("°", "")));
        }
        if (content.item != null) said.add(content.item.text);
        return android.text.TextUtils.join(", ", said);
    }
}
