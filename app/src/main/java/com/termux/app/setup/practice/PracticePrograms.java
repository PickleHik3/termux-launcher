package com.termux.app.setup.practice;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.tiling.desktop.TilingDesktop.MadeUp;
import com.termux.app.tiling.desktop.TilingDesktop.MadeUp.Stands;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What runs in the practice windows: letters falling over a clock and a calendar, and a plain
 * terminal in the window beside them. Android's own shell runs them, so they need nothing installed.
 */
final class PracticePrograms {

    private static final String SHELL = "/system/bin/sh";

    /** Where {@link #windows} has the calendar, and the plain terminal alone in the second window. */
    static final int CALENDAR = 2;
    static final int PLAIN = 3;

    private PracticePrograms() {}

    @NonNull
    static List<MadeUp> windows(@NonNull Context context) throws IOException {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        Calendar now = Calendar.getInstance(locale);
        String date = new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"),
            locale).format(now.getTime());
        String month = new SimpleDateFormat("LLLL yyyy", locale).format(now.getTime());
        return Arrays.asList(
            program(context, "rain.sh", R.string.practice_pane_letters, Stands.NEW_WINDOW),
            program(context, "clock.sh", R.string.practice_pane_clock, Stands.BELOW, date),
            program(context, "calendar.sh", R.string.practice_pane_calendar, Stands.BESIDE, month,
                days(locale, now.getFirstDayOfWeek()), weeks(now)),
            new MadeUp(Collections.emptyList(), null, Stands.NEW_WINDOW));
    }

    @NonNull
    private static MadeUp program(@NonNull Context context, @NonNull String file, int title, @NonNull Stands stands,
                                  @NonNull String... with) throws IOException {
        String name = context.getString(title);
        String[] command = new String[4 + with.length];
        command[0] = SHELL;
        command[1] = "-c";
        command[2] = read(context, "practice/" + file);
        command[3] = name;
        System.arraycopy(with, 0, command, 4, with.length);
        return new MadeUp(Arrays.asList(command), name, stands);
    }

    @NonNull
    private static String read(@NonNull Context context, @NonNull String asset) throws IOException {
        try (InputStream in = context.getAssets().open(asset)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[1024];
            for (int n = in.read(part); n > 0; n = in.read(part)) out.write(part, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    /** The days' names over their columns, two letters each, the week starting where the user's does. */
    @NonNull
    @VisibleForTesting
    static String days(@NonNull Locale locale, int first) {
        String[] names = DateFormatSymbols.getInstance(locale).getShortWeekdays();
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            String name = names[(first - 1 + i) % 7 + 1];
            String two = name.substring(0, Math.min(2, name.length()));
            if (i > 0) line.append(' ');
            line.append(two.length() < 2 ? " " + two : two);
        }
        return line.toString();
    }

    /** The month {@code now} is in, a week to a line, a space and two places a day; today stands in brackets. */
    @NonNull
    @VisibleForTesting
    static String weeks(@NonNull Calendar now) {
        int today = now.get(Calendar.DAY_OF_MONTH), last = now.getActualMaximum(Calendar.DAY_OF_MONTH);
        Calendar first = (Calendar) now.clone();
        first.set(Calendar.DAY_OF_MONTH, 1);
        int column = (first.get(Calendar.DAY_OF_WEEK) - now.getFirstDayOfWeek() + 7) % 7;
        StringBuilder month = new StringBuilder();
        for (int i = 0; i < column; i++) month.append("   ");
        for (int day = 1; day <= last; day++) {
            // Today's brackets stand where the spaces round it would.
            if (day == today) month.append('[');
            else if (day != today + 1 || column == 0) month.append(' ');
            month.append(day < 10 ? " " : "").append(day);
            if (day == today) month.append(']');
            column = (column + 1) % 7;
            if (column == 0 && day < last) month.append('\n');
        }
        return month.toString();
    }
}
