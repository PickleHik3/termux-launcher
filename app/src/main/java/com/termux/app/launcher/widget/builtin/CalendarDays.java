package com.termux.app.launcher.widget.builtin;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The days a Calendar design draws, cell by cell from the first day of a week. Android-free. */
final class CalendarDays {
    private CalendarDays() { }

    /** The weeks the five-week design starts with: this one and four more. */
    static final int WEEKS = 5;
    /** The marks a day shows at most, however many events it has. */
    static final int MARKS_MAX = 3;

    private static final int[] NO_MARKS = new int[0];

    /** How a day stands to today: over, on a weekend to come, to come, or today itself. */
    enum Tone { PAST, WEEKEND, COMING, TODAY }

    static final class Day {
        @NonNull final LocalDate date;
        /** The day of the month. */
        @NonNull final String number;
        @NonNull final Tone tone;
        /** The colours of its first events, at most {@link #MARKS_MAX}. */
        @NonNull final int[] marks;

        Day(@NonNull LocalDate date, @NonNull LocalDate today, @Nullable int[] marks) {
            this.date = date;
            number = Integer.toString(date.getDayOfMonth());
            tone = date.equals(today) ? Tone.TODAY : date.isBefore(today) ? Tone.PAST
                : CalendarWidgetFormats.isWeekend(date.getDayOfWeek()) ? Tone.WEEKEND : Tone.COMING;
            this.marks = marks == null ? NO_MARKS : marks;
        }
    }

    /** {@code month}'s cells from {@code first}: null before its first day and after its last. */
    @NonNull static List<Day> month(@NonNull YearMonth month, @NonNull DayOfWeek first,
                                    @NonNull LocalDate today, @NonNull Map<LocalDate, int[]> marks) {
        int lead = CalendarWidgetFormats.leadingBlanks(month, first);
        int cells = CalendarWidgetFormats.monthRows(month, first) * 7;
        List<Day> days = new ArrayList<>(cells);
        for (int i = 0; i < cells; i++) {
            int day = i - lead + 1;
            if (day < 1 || day > month.lengthOfMonth()) {
                days.add(null);
                continue;
            }
            LocalDate date = month.atDay(day);
            days.add(new Day(date, today, marks.get(date)));
        }
        return Collections.unmodifiableList(days);
    }

    /** {@code weeks} whole weeks from {@code start}. */
    @NonNull static List<Day> weeks(@NonNull LocalDate start, int weeks, @NonNull LocalDate today,
                                    @NonNull Map<LocalDate, int[]> marks) {
        List<Day> days = new ArrayList<>(weeks * 7);
        for (int i = 0; i < weeks * 7; i++) {
            LocalDate date = start.plusDays(i);
            days.add(new Day(date, today, marks.get(date)));
        }
        return Collections.unmodifiableList(days);
    }

    /** The cells after {@code days}' own first where a month opens. */
    @NonNull static List<Integer> turns(@NonNull List<Day> days) {
        List<Integer> turns = new ArrayList<>();
        for (int i = 1; i < days.size(); i++) {
            Day day = days.get(i);
            if (day != null && days.get(i - 1) != null && day.date.getDayOfMonth() == 1) turns.add(i);
        }
        return turns;
    }
}
