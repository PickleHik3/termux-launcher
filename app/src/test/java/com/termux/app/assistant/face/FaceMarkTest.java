package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class FaceMarkTest {

    @Test
    public void cachedReadyFrameMatchesTheGoldenMiniReady() throws Exception {
        try (InputStream in = FaceMarkTest.class.getResourceAsStream("/face/golden.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] h = line.split(" ");
                if (!h[0].equals("RAW") || !h[2].equals("9") || !h[4].equals("ready")) continue;
                String[] a = r.readLine().trim().split(" ");
                String[] w = r.readLine().trim().split(" ");
                assertEquals(63, FaceMark.READY.length);
                for (int i = 0; i < 63; i++) {
                    float expected = Math.min(1f, Float.parseFloat(a[i]) + Float.parseFloat(w[i]));
                    assertEquals("cell " + i, expected, FaceMark.READY[i], 1e-3f);
                }
                return;
            }
        }
        throw new AssertionError("no mini ready record in the golden file");
    }

    @Test
    public void drawsSixtyThreeDotsWithoutABitmap() {
        final int[] circles = {0};
        Canvas canvas = new Canvas(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)) {
            @Override
            public void drawCircle(float cx, float cy, float radius, Paint paint) {
                circles[0]++;
                assertTrue(radius > 0f);
            }
        };
        FaceMark.draw(canvas, new RectF(0, 0, 52, 40), FaceMark.READY, 0xFFFFFFFF, 0xFF8FD3FF);
        assertEquals(63, circles[0]);
    }
}
