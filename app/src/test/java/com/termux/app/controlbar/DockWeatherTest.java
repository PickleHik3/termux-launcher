package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.termux.app.statusbar.WeatherController;

import org.junit.Test;

import java.util.Calendar;

public class DockWeatherTest {

    private static Calendar at(int hour, int minute) {
        Calendar now = Calendar.getInstance();
        now.clear();
        now.set(2026, Calendar.DECEMBER, 9, hour, minute);
        return now;
    }

    @Test public void noAnswerSaysNothing() {
        assertSame(DockWeather.NONE, DockWeather.of(null, false, at(13, 40)));
        WeatherController.Weather failed = new WeatherController.Weather();
        assertSame(DockWeather.NONE, DockWeather.of(failed, false, at(13, 40)));
    }

    @Test public void theConditionTheDayAndTheHoursAfterThisOne() {
        WeatherController.Weather weather = new WeatherController.Weather();
        weather.valid = true;
        weather.currentCode = 0;
        weather.daily.add(new WeatherController.Daily("2026-12-09", 27.4, 18.2, 0));
        for (int h = 12; h < 22; h++) {
            weather.hourly.add(new WeatherController.Hourly(String.format("2026-12-09T%02d:00", h), 20 + h % 5, 0, true, 0));
        }
        DockWeather dock = DockWeather.of(weather, false, at(13, 40));
        assertEquals(WeatherController.describe(0), dock.condition);
        assertEquals("27° / 18°", dock.highLow);
        assertEquals(DockWeather.MOST_HOURS, dock.hours.size());
        assertEquals("14", dock.hours.get(0).label);
        assertEquals("24°", dock.hours.get(0).temperature);
    }
}
