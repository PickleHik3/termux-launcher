package com.termux.app.setup;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.CalendarDesign;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.launcher.widget.builtin.ClockWidgetSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The first Home page of a new install (the developer's own, 2026-12-25): the date as large as its
 * card, the weather beside it, and a floating terminal over the room under them. Weather that may
 * not ask where the phone is has nothing to say, so a clock stands there instead.
 */
public final class FirstHome {

    private static final int CARD_ROWS = 2;

    /** A card to add: its kind, its cells and the settings it starts with, null for its own. */
    public static final class Card {
        @NonNull public final BuiltinWidgetKind kind;
        @NonNull public final WidgetCellRect cell;
        @Nullable public final Bundle settings;

        Card(@NonNull BuiltinWidgetKind kind, @NonNull WidgetCellRect cell, @Nullable Bundle settings) {
            this.kind = kind;
            this.cell = cell;
            this.settings = settings;
        }
    }

    private FirstHome() {}

    /** The clock beside the date: a dial that fills its card, with no second date. */
    @NonNull
    static Bundle clock(@Nullable TermuxAppSharedPreferences prefs) {
        Bundle settings = ClockWidgetSettings.initialBundle(prefs == null ? null : prefs.getTopPaneClockStyle(),
            prefs != null && prefs.isTopPaneClockAmPmEnabled());
        settings.putString(ClockWidgetSettings.KEY_FACE, ClockFace.BAUHAUS.key);
        settings.putString(ClockWidgetSettings.KEY_SHOW_DATE, ClockWidgetSettings.OFF);
        return settings;
    }

    /** How much of a grid of {@code rows} {@code cards} fill, from the top; 0 with no cards. */
    public static float share(int rows, @NonNull List<Card> cards) {
        return cards.isEmpty() ? 0f : CARD_ROWS / (float) rows;
    }

    /** Whether a weather card would know where the phone is. */
    public static boolean knowsPlace(@NonNull Context context) {
        return PermissionActions.locationGranted(context);
    }

    /** The cards for a grid of {@code columns} by {@code rows}; none where two do not fit side by side. */
    @NonNull
    public static List<Card> cards(int columns, int rows, boolean weather,
                                   @Nullable TermuxAppSharedPreferences prefs) {
        int wide = BuiltinWidgetKind.CALENDAR.defaultColumns;
        if (columns < 2 * wide || rows < CARD_ROWS) return Collections.emptyList();
        WidgetCellRect start = new WidgetCellRect(0, 0, wide, CARD_ROWS);
        // A column too few for a third card goes to the second, so nothing is left open beside it.
        WidgetCellRect end = new WidgetCellRect(wide, 0, columns < 3 * wide ? columns : 2 * wide, CARD_ROWS);
        return Arrays.asList(new Card(BuiltinWidgetKind.CALENDAR, start, CalendarDesign.dateSettings()),
            weather ? new Card(BuiltinWidgetKind.WEATHER, end, null) : new Card(BuiltinWidgetKind.CLOCK, end, clock(prefs)));
    }
}
