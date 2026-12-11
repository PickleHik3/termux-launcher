package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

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

/** The cut-side mark on a pane in light and dark (picture with -Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xhdpi")
public class PushedEdgeRenderTest {

    private static final float DENSITY = 2f;

    private static Bitmap pane(int content, int ground, int ink, int sides) {
        Bitmap bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(content);
        new PushedEdgePainter().draw(c, sides, 0f, 0f, 400f, 300f, ground, ink, DENSITY);
        return bmp;
    }

    @Test public void theFadeTintsTheCutEdgeAndLeavesTheMiddle() {
        Bitmap bmp = pane(Color.rgb(200, 40, 40), Color.BLACK, Color.WHITE, PushedEdge.LEFT);
        assertNotEquals(Color.rgb(200, 40, 40), bmp.getPixel(2, 20));
        assertEquals(Color.rgb(200, 40, 40), bmp.getPixel(200, 20));
        assertEquals(Color.rgb(200, 40, 40), bmp.getPixel(397, 20));
    }

    @Test public void noSideDrawsNothing() {
        Bitmap bmp = pane(Color.rgb(200, 40, 40), Color.BLACK, Color.WHITE, PushedEdge.NONE);
        assertEquals(Color.rgb(200, 40, 40), bmp.getPixel(2, 20));
        assertEquals(Color.rgb(200, 40, 40), bmp.getPixel(397, 20));
    }

    @Test public void picture() throws Exception {
        ReportRenders.assumeRequested();
        Bitmap sheet = Bitmap.createBitmap(820, 620, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        c.drawColor(Color.GRAY);
        int[][] looks = {{0xFF101418, 0xFF101418, 0xFFE6E6E6}, {0xFFF4F4F0, 0xFFF4F4F0, 0xFF1A1A1A}};
        int[] sides = {PushedEdge.LEFT, PushedEdge.RIGHT};
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                Bitmap b = pane(looks[row][0] == 0xFF101418 ? 0xFF1E2A38 : 0xFFFFFFFF, looks[row][1], looks[row][2], sides[col]);
                c.drawBitmap(b, 10 + col * 410, 10 + row * 310, null);
            }
        }
        File dir = new File("build/reports/pushed-edge");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "pushed-edge.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
