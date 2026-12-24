package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;

/** The month grid marks today with its filled disc in every week, not only in the first. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class CalendarMonthTodayTest {
    /** Starts on a Monday and spans five weeks. */
    private static final YearMonth JUNE = YearMonth.of(2026, 6);
    private static final String[] NAMES = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] LETTERS = {"M", "T", "W", "T", "F", "S", "S"};

    @Test public void todayStandsOnItsDiscInEveryWeek() {
        int firstWeek = discPixels(2);
        assertTrue("a disc in the first week: " + firstWeek, firstWeek > 100);
        for (int day : new int[] {9, 16, 23, 30}) {
            assertEquals("the disc on day " + day, firstWeek, discPixels(day), firstWeek * 0.2);
        }
    }

    /** How many pixels the disc's own colour covers with {@code day} as today. */
    private static int discPixels(int day) {
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            com.google.android.material.R.style.Theme_Material3_Dark);
        BuiltinWidgetStyle style = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null);
        CalendarLayoutPlanner.Grid grid = CalendarLayoutPlanner.grid(184f, 150f, 7, 5, 0, NAMES,
            LETTERS, WidgetTokens.Role.LABEL_FORCED, WidgetTokens.Role.LABEL, 1f,
            (text, role, numeric, size) -> text.length() * 0.6f * size);
        CalendarMonthGridView view = new CalendarMonthGridView(context, style);
        view.set(grid, JUNE, JUNE.atDay(day), DayOfWeek.MONDAY,
            Collections.<LocalDate, Integer>emptyMap(), NAMES, LETTERS);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(184f * density), height = Math.round(150f * density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        Bitmap drawn = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(drawn));
        return count(drawn, CalendarTodayDiscPolicy.todayDiscColours(style.card, style.primary,
            style.onPrimary, style.onSurface)[0]);
    }

    private static int count(@NonNull Bitmap bitmap, int colour) {
        int found = 0;
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if (bitmap.getPixel(x, y) == colour) found++;
            }
        }
        return found;
    }
}
