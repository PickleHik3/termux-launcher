package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The two sheets of one card: the round shape runs on over the seam between them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class JoinedCornerTest {

    private static final int WIDTH = 300;
    private static final int RADIUS = 60;

    /** However little of the line shows, its arc runs on into the bar's; under a bar, the same the other way up. */
    @Test public void theTwoKeepOneArcOverTheSeam() {
        for (int line : new int[]{4, 20, 40, 59}) {
            assertCard(line, part(0, line, 0, line + 200));
            assertCard(line, part(line, 200, 0, 200));
        }
        Bitmap bar = part(0, 160, -200, 200);
        Bitmap under = part(160, 200, 0, 200);
        for (int y = 1; y < 199; y++) {
            assertEquals("row " + y, inset(200 - y - 0.5f), leftOf(y < 160 ? bar : under, y), 1.01f);
        }
    }

    /** Every row {@code drawn} holds starts where a card with its top at 0 does. */
    private static void assertCard(int line, Bitmap drawn) {
        for (int y = 1; y < 120; y++) {
            float left = leftOf(drawn, y);
            if (left < 0f) continue;
            assertEquals("a line of " + line + ", row " + y, inset(y + 0.5f), left, 1.01f);
        }
    }

    /** How far in from its side a card's corner is, {@code depth} down from its end. */
    private static float inset(float depth) {
        float up = RADIUS - depth;
        return up <= 0f ? 0f : RADIUS - (float) Math.sqrt(RADIUS * RADIUS - up * up);
    }

    private static Bitmap part(int top, int bottom, int cardTop, int cardBottom) {
        Path path = new Path();
        JoinedCorner.cardPart(path, new Path(), WIDTH, top, bottom, cardTop, cardBottom, RADIUS);
        Bitmap drawn = Bitmap.createBitmap(WIDTH, 200, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        new Canvas(drawn).drawPath(path, paint);
        return drawn;
    }

    /** The first pixel of row {@code y} more than half covered, -1 for none. */
    private static float leftOf(Bitmap drawn, int y) {
        for (int x = 0; x < WIDTH; x++) if (Color.alpha(drawn.getPixel(x, y)) > 127) return x;
        return -1f;
    }
}
