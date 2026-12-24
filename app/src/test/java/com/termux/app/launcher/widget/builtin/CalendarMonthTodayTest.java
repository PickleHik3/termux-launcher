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

/** Today's disc and event dot in the month grid, in every week and not only in the first. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, qualifiers = "xxhdpi",
    application = Application.class)
public class CalendarMonthTodayTest {
    /** Starts on a Monday and spans five weeks. */
    private static final YearMonth JUNE = YearMonth.of(2026, 6);
    private static final String[] NAMES = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] LETTERS = {"M", "T", "W", "T", "F", "S", "S"};

    @Test public void todayStandsOnItsDiscInEveryWeek() {
        int firstWeek = discPixels(2);
        assertTrue("a disc in the first week: " + firstWeek, firstWeek > 100);
        for (int day : new int[] {9, 16, 23, 30}) {
            // A two-digit number hides more of its disc than the 2 does.
            int pixels = discPixels(day);
            assertTrue("the disc on day " + day + ": " + pixels + " of " + firstWeek,
                pixels > firstWeek * 0.6);
        }
    }

    @Test public void todaysEventDotKeepsItsColourBelowTheDisc() {
        int mark = 0xFF00C853;
        int plain = count(draw(16, 10, mark), mark);
        assertTrue("a dot on another day: " + plain, plain > 0);
        assertEquals(plain, count(draw(16, 16, mark), mark), plain * 0.3);
    }

    /** How many pixels the disc's own colour covers with {@code day} as today. */
    private static int discPixels(int day) {
        BuiltinWidgetStyle style = style();
        return count(draw(day, 0, 0), CalendarTodayDiscPolicy.todayDiscColours(style.card,
            style.primary, style.onPrimary, style.onSurface)[0]);
    }

    private static BuiltinWidgetStyle style() {
        return BuiltinWidgetStyle.resolve(context(), BuiltinWidgetStyle.Numerals.SANS, false, null);
    }

    private static Context context() {
        return new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            com.google.android.material.R.style.Theme_Material3_Dark);
    }

    /** The grid at the 2×2 card's size with {@code day} as today and one event on {@code marked}. */
    private static Bitmap draw(int day, int marked, int mark) {
        Context context = context();
        CalendarLayoutPlanner.Grid grid = CalendarLayoutPlanner.grid(152f, 140f, 7, 5, 0, NAMES,
            LETTERS, WidgetTokens.Role.LABEL_FORCED, WidgetTokens.Role.LABEL, 1f,
            (text, role, numeric, size) -> text.length() * 0.6f * size);
        CalendarMonthGridView view = new CalendarMonthGridView(context, style());
        view.set(grid, JUNE, JUNE.atDay(day), DayOfWeek.MONDAY,
            marked == 0 ? Collections.<LocalDate, Integer>emptyMap()
                : Collections.singletonMap(JUNE.atDay(marked), mark), NAMES, LETTERS);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(152f * density), height = Math.round(140f * density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        Bitmap drawn = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(drawn));
        return drawn;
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
