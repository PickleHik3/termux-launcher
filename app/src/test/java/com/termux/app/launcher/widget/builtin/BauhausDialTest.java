package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.ZoneId;
import java.time.ZonedDateTime;

/** What the Bauhaus face tells the time with, read off its own pixels. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class BauhausDialTest {
    private static final int SIZE = 360;

    /** The half-disc's notch is at the hour, half way on at half past, and the bar at the minute. */
    @Test public void theHalfDiscPointsAtTheHourAndTheBarAtTheMinute() {
        for (int[] time : new int[][] {{3, 0}, {9, 0}, {15, 0}, {10, 24}, {18, 10}, {0, 45}}) {
            Bitmap dial = draw(time[0], time[1], 0, false);
            String at = time[0] + ":" + time[1] + " ";
            float hour = (time[0] % 12) * 30f + time[1] / 2f;
            float minute = time[1] * 6f;
            // Near either end of the half's edge, on its side of it and on the other.
            for (float turn : new float[] {-80f, 80f}) {
                assertColour(at + "in the half", minute, BauhausDial.HOUR, dial, hour + turn, 0.5f);
                assertColour(at + "past its edge", minute, BauhausDial.PAPER, dial,
                    hour + Math.signum(turn) * 100f, 0.5f);
            }
            assertColour(at + "the notch", minute, BauhausDial.PAPER, dial, hour, 0.6f);
            assertColour(at + "under the notch", minute, BauhausDial.HOUR, dial, hour, 0.5f);
            assertEquals(at + "the bar", BauhausDial.MINUTE, pixel(dial, minute, 0.7f));
            assertEquals(at + "the hub", BauhausDial.HUB, pixel(dial, 0f, 0f));
        }
    }

    /** The seconds' dot stands on the marks, and only while Seconds is on. */
    @Test public void theSecondsAreADotOnTheMarks() {
        assertEquals(BauhausDial.HUB, pixel(draw(10, 24, 13, true), 13 * 6f, BauhausDial.MARKS));
        assertEquals(BauhausDial.PAPER, pixel(draw(10, 24, 13, false), 13 * 6f, BauhausDial.MARKS));
    }

    /** Skipped where the bar lies over the spot. */
    private static void assertColour(@NonNull String what, float barAt, int colour,
                                     @NonNull Bitmap dial, float degrees, float share) {
        float off = Math.abs(((degrees - barAt) % 360f + 540f) % 360f - 180f);
        if (off > 12f) assertEquals(what, colour, pixel(dial, degrees, share));
    }

    private static int pixel(@NonNull Bitmap dial, float degrees, float share) {
        double angle = Math.toRadians(degrees);
        float r = SIZE / 2f;
        return dial.getPixel(Math.round(r + share * r * (float) Math.sin(angle)),
            Math.round(r - share * r * (float) Math.cos(angle)));
    }

    @NonNull private static Bitmap draw(int hour, int minute, int second, boolean seconds) {
        Context context = RuntimeEnvironment.getApplication();
        ClockFaceDrawer drawer = new ClockFaceDrawer(context, BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null));
        drawer.configure(ClockFace.BAUHAUS, false, seconds, true, false, true,
            ZonedDateTime.of(2026, 12, 25, hour, minute, second, 0, ZoneId.of("UTC")));
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        drawer.draw(new Canvas(bitmap), SIZE, SIZE, 0L);
        return bitmap;
    }
}
