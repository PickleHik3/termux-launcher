package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.launcher.widget.builtin.CalendarDays.Day;
import com.termux.app.launcher.widget.builtin.CalendarDays.Tone;

import org.junit.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CalendarDaysTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

    @Test public void aMonthIsBlankAroundItsDays() {
        int[] mark = {0xFFAA0000};
        List<Day> days = CalendarDays.month(YearMonth.of(2026, 12), DayOfWeek.MONDAY, TODAY,
            Collections.singletonMap(LocalDate.of(2026, 12, 28), mark));
        assertEquals("five whole weeks", 35, days.size());
        assertNull("the Monday before the 1st", days.get(0));
        assertEquals("1", days.get(1).number);
        assertEquals("31", days.get(31).number);
        assertNull(days.get(32));
        assertEquals(Tone.PAST, days.get(23).tone);
        assertEquals(Tone.TODAY, days.get(24).tone);
        assertEquals(Tone.COMING, days.get(25).tone);
        assertEquals(Tone.WEEKEND, days.get(26).tone);
        assertArrayEquals(mark, days.get(28).marks);
        assertEquals(0, days.get(29).marks.length);
    }

    /** From the last week of January, five weeks reach into March: both months are marked. */
    @Test public void everyMonthThatOpensInTheWeeksIsFound() {
        assertEquals(Arrays.asList(1, 29), CalendarDays.turns(weeksFrom(2027, 1, 31)));
        assertEquals(Collections.singletonList(11), CalendarDays.turns(weeksFrom(2026, 12, 21)));
        assertEquals("not the month the weeks start on", Collections.singletonList(31),
            CalendarDays.turns(weeksFrom(2027, 3, 1)));
    }

    private static List<Day> weeksFrom(int year, int month, int day) {
        LocalDate start = LocalDate.of(year, month, day);
        return CalendarDays.weeks(start, CalendarDays.WEEKS, start,
            Collections.<LocalDate, int[]>emptyMap());
    }
}
