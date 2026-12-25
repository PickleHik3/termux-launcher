package com.termux.app.launcher.widget.builtin;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What the Calendar draws: one design at each of the small sizes, and at 2×2 and 4×2 the one its
 * settings pick. The two settings are apart, so a widget resized from one size to the other and
 * back finds its own choice again.
 */
public enum CalendarDesign {
    /** 1×1: the weekday, the date and a dot per event. */
    DATE_CELL,
    /** 2×1: the next event. */
    NEXT,
    /** 4×1: this week as seven pills. */
    WEEK,
    /** 2×2: today's events. */
    EVENTS,
    /** 2×2: the month, its numbers alone. */
    MONTH,
    /** 2×2: the month as dots, a bigger one on a day with events. */
    DOTS,
    /** 2×2: today's date as large as the card. */
    DATE,
    /** 4×2: five weeks from this one. */
    WEEKS,
    /** 4×2: the date and the month's name beside the month. */
    ALMANAC,
    /** 4×2: the date beside today's events. */
    DAY;

    /** What the 2×2 shows. The old Agenda opens on the events, the old month on the month. */
    static final String KEY_SQUARE = "view";
    static final String SQUARE_EVENTS = "events";
    static final String SQUARE_MONTH = "month";
    static final String SQUARE_DOTS = "dots";
    static final String SQUARE_DATE = "date";

    /** What the 4×2 shows. */
    static final String KEY_WIDE = "wide";
    static final String WIDE_WEEKS = "weeks";
    static final String WIDE_ALMANAC = "almanac";
    static final String WIDE_DAY = "day";

    /** A new card's settings with today's date as large as its 2×2. */
    @NonNull public static Bundle dateSettings() {
        Bundle settings = new Bundle();
        settings.putString(KEY_SQUARE, SQUARE_DATE);
        return settings;
    }

    /** The design at {@code span} with the 2×2 set to {@code square} and the 4×2 to {@code wide}. */
    @NonNull static CalendarDesign of(@NonNull BuiltinWidgetSpan span, @Nullable String square,
                                      @Nullable String wide) {
        switch (span) {
            case ONE_BY_ONE: return DATE_CELL;
            case TWO_BY_ONE: return NEXT;
            case FOUR_BY_ONE: return WEEK;
            case TWO_BY_TWO:
                if (SQUARE_MONTH.equals(square)) return MONTH;
                if (SQUARE_DOTS.equals(square)) return DOTS;
                return SQUARE_DATE.equals(square) ? DATE : EVENTS;
            case FOUR_BY_TWO:
            default:
                if (WIDE_ALMANAC.equals(wide)) return ALMANAC;
                return WIDE_DAY.equals(wide) ? DAY : WEEKS;
        }
    }

    /** Whether it shows anything of the calendar's events, and so asks for access to them. */
    boolean showsEvents() { return this != MONTH; }

    /** Whether it marks the days that have events. */
    boolean marksDays() { return this == DOTS || this == WEEK || this == WEEKS || this == ALMANAC; }
}
