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

/** Today's shape and marks in a grid of days, in every week and not only in the first. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, qualifiers = "xxhdpi",
    application = Application.class)
public class CalendarGridTodayTest {
    /** Starts on a Monday and spans five weeks. */
    private static final YearMonth JUNE = YearMonth.of(2026, 6);
    private static final int EVENT = 0xFF00C853;

    @Test public void todayStandsOnItsShapeInEveryWeek() {
        int fill = ink().fill;
        for (CalendarGridView.TodayShape shape : CalendarGridView.TodayShape.values()) {
            int firstWeek = count(draw(shape, 2, 0), fill);
            assertTrue(shape + " in the first week: " + firstWeek, firstWeek > 100);
            for (int day : new int[] {9, 16, 23, 30}) {
                // A two-digit number hides more of its shape than the 2 does.
                int pixels = count(draw(shape, day, 0), fill);
                assertTrue(shape + " on day " + day + ": " + pixels + " of " + firstWeek,
                    pixels > firstWeek * 0.6);
            }
        }
    }

    /** A mark on today shows in the ink its shape carries, as whole as on any other day. */
    @Test public void todaysMarkShowsOnItsShape() {
        CalendarInk ink = ink();
        for (CalendarGridView.TodayShape shape : CalendarGridView.TodayShape.values()) {
            int elsewhere = count(draw(shape, 16, 18), ink.mark(EVENT));
            assertTrue(shape + ": a mark on another day: " + elsewhere, elsewhere > 0);
            Bitmap today = draw(shape, 16, 16);
            int own = count(today, ink.mark(EVENT))
                + count(today, ink.onFill) - count(draw(shape, 16, 0), ink.onFill);
            assertEquals(shape + ": on today", elsewhere, own, elsewhere * 0.3);
        }
    }

    private static BuiltinWidgetStyle style() {
        return BuiltinWidgetStyle.resolve(context(), BuiltinWidgetStyle.Numerals.SANS, false, null);
    }

    private static CalendarInk ink() {
        BuiltinWidgetStyle style = style();
        return CalendarInk.of(style, style.card);
    }

    private static Context context() {
        return new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            com.google.android.material.R.style.Theme_Material3_Dark);
    }

    /** June with {@code day} as today and one event on {@code marked}, or none on 0. */
    private static Bitmap draw(CalendarGridView.TodayShape shape, int day, int marked) {
        Context context = context();
        CalendarLayoutPlanner.Grid grid = CalendarLayoutPlanner.grid(200f, 160f, 5, 0, null, null,
            true, 14f, 1f, (text, role, numeric, size) -> text.length() * 0.6f * size);
        CalendarGridView view = new CalendarGridView(context, style(), ink(),
            new BuiltinWidgetCorner(48f, context.getResources().getDisplayMetrics().density));
        view.set(grid, CalendarDays.month(JUNE, DayOfWeek.MONDAY, JUNE.atDay(day),
            marked == 0 ? Collections.<LocalDate, int[]>emptyMap()
                : Collections.singletonMap(JUNE.atDay(marked), new int[] {EVENT})), shape, false,
            new String[0]);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(200f * density), height = Math.round(160f * density);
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
