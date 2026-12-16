package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;

import com.termux.app.testing.ReportRenders;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** A pushed pane dissolving at its cut sides, to clear (picture with -Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xhdpi")
public class PushedEdgeFadeRenderTest {

    private static final int PANE = Color.rgb(200, 40, 40);

    /** A 400 x 300 pane, its cut sides taken away over {@code reaches}. */
    private static Bitmap pane(float[] reaches) {
        Bitmap bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(PANE);
        new PushedEdgeFade().erase(c, reaches, 0f, 0f, 400f, 300f);
        return bmp;
    }

    @Test public void theBottomGoesClearAtTheEdgeAndStaysWholeInside() {
        Bitmap bmp = pane(new float[]{0f, 0f, 0f, 56f});
        assertTrue("clear at the edge", Color.alpha(bmp.getPixel(200, 299)) < 20);
        int mid = Color.alpha(bmp.getPixel(200, 300 - 28));
        assertTrue("half way, about half: " + mid, mid > 100 && mid < 160);
        assertEquals(PANE, bmp.getPixel(200, 300 - 60));
        assertEquals("the other sides are untouched", PANE, bmp.getPixel(1, 100));
    }

    @Test public void everySideFadesTowardsItsOwnEdge() {
        Bitmap left = pane(new float[]{56f, 0f, 0f, 0f});
        Bitmap top = pane(new float[]{0f, 56f, 0f, 0f});
        Bitmap right = pane(new float[]{0f, 0f, 56f, 0f});
        assertTrue(Color.alpha(left.getPixel(0, 150)) < 20);
        assertEquals(PANE, left.getPixel(399, 150));
        assertTrue(Color.alpha(top.getPixel(200, 0)) < 20);
        assertEquals(PANE, top.getPixel(200, 299));
        assertTrue(Color.alpha(right.getPixel(399, 150)) < 20);
        assertEquals(PANE, right.getPixel(0, 150));
    }

    @Test public void noReachTakesNothing() {
        Bitmap bmp = pane(new float[4]);
        assertEquals(PANE, bmp.getPixel(0, 0));
        assertEquals(PANE, bmp.getPixel(399, 299));
    }

    @Test public void picture() throws Exception {
        ReportRenders.assumeRequested();
        Bitmap sheet = Bitmap.createBitmap(820, 620, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        c.drawColor(Color.rgb(90, 60, 120));
        float[][] cases = {{0, 0, 0, 56}, {56, 0, 0, 0}, {0, 56, 0, 0}, {0, 0, 56, 20}};
        for (int i = 0; i < 4; i++) {
            c.drawBitmap(pane(cases[i]), 10 + (i % 2) * 410, 10 + (i / 2) * 310, null);
        }
        File dir = new File("build/reports/pushed-edge");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "pushed-edge-fade.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
