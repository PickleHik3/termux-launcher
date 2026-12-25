package com.termux.app.setup.practice;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

/** The month the practice calendar shows: every day under its own weekday, today in brackets. */
public class PracticeProgramsTest {

    private static Calendar on(int year, int month, int day, int firstDay) {
        Calendar calendar = new GregorianCalendar(year, month, day);
        calendar.setFirstDayOfWeek(firstDay);
        return calendar;
    }

    @Test
    public void theMonthStandsUnderItsWeekdays() {
        assertEquals("Mo Tu We Th Fr Sa Su", PracticePrograms.days(Locale.ENGLISH, Calendar.MONDAY));
        assertEquals(""
            + "     1  2  3  4  5  6\n"
            + "  7  8  9 10 11 12 13\n"
            + " 14 15 16 17 18 19 20\n"
            + " 21 22 23 24[25]26 27\n"
            + " 28 29 30 31", PracticePrograms.weeks(on(2026, Calendar.DECEMBER, 25, Calendar.MONDAY)));
    }

    @Test
    public void todayAtTheEndsOfAWeekKeepsItsColumn() {
        assertEquals("[21]22 23 24 25 26 27", week(21));
        assertEquals(" 21 22 23 24 25 26[27]", week(27));
        assertEquals("the day after stands as ever", " 28 29 30 31",
            PracticePrograms.weeks(on(2026, Calendar.DECEMBER, 27, Calendar.MONDAY)).split("\n")[4]);
    }

    private static String week(int today) {
        return PracticePrograms.weeks(on(2026, Calendar.DECEMBER, today, Calendar.MONDAY)).split("\n")[3];
    }
}
