package com.termux.app.controlbar;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.termux.app.launcher.icon.AppDeckGeometry;
import com.termux.app.testing.ReportRenders;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Pictures of the search match's ring for a person to look at: the rule before (the cell's own
 * square) beside {@link SearchMatchRing}, over a plate and three icons. Skipped in an ordinary
 * run; {@code -Preports.renders} writes them to {@code build/reports/search-ring}.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
public class SearchMatchRingRenderTest {

    private static final float D = 2.625f;

    /** Before and after at two Dock row heights, Docked and Floating, magnified four times. */
    @Test public void rendersBeforeAndAfter() throws IOException {
        ReportRenders.assumeRequested();
        File dir = new File("build/reports/search-ring");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        float mag = 4f;
        float[] rowDp = {48f, 60f};
        Bitmap out = Bitmap.createBitmap(Math.round(190f * D * mag), Math.round(((48f + 60f) * 2f + 6f + 16f) * D * mag), Bitmap.Config.ARGB_8888);
        for (boolean floating : new boolean[] {false, true}) {
            Canvas c = new Canvas(out);
            c.drawColor(0xFF202428);
            c.save();
            c.scale(mag, mag);
            float y = 6f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (float rowH : rowDp) {
                for (boolean after : new boolean[] {false, true}) {
                    AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
                    g.place(0f, 190f * D, 0f, rowH * D, 0f, 0f, 0, 3, D);
                    c.save();
                    c.translate(0f, y * D);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x30FFFFFF);
                    float corner = floating ? 26f * D : 0f;
                    c.drawRoundRect(g.plateLeft, g.deckTop, g.deckRight, g.deckBottom, corner, corner, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(AppDeckLayout.BORDER_DP * D);
                    p.setColor(0x80FFFFFF);
                    c.drawRoundRect(g.plateLeft, g.deckTop, g.deckRight, g.deckBottom, corner, corner, p);
                    float id = g.iconDensity(D);
                    float icon = AppDeckGeometry.diameterPx(id);
                    float half = Math.min(g.targetPx, AppDeckLayout.TARGET_DP * id) / 2f;
                    RectF cell = new RectF(g.slotLeft(1), g.slotCentreY(1) - half, g.slotLeft(1) + g.targetPx,
                        g.slotCentreY(1) + half);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF7A8CA0);
                    for (int slot = 0; slot < 3; slot++) {
                        c.drawCircle(g.slotLeft(slot) + g.targetPx / 2f, g.slotCentreY(slot), icon / 2f, p);
                    }
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(0xFFFFB300);
                    if (after) {
                        RectF band = new RectF();
                        g.rowBand(1, AppDeckLayout.BORDER_DP * D, band);
                        RectF drawn = new RectF(cell.centerX() - icon / 2f, cell.centerY() - icon / 2f,
                            cell.centerX() + icon / 2f, cell.centerY() + icon / 2f);
                        SearchMatchRing.Result r = new SearchMatchRing.Result();
                        SearchMatchRing.place(drawn, icon / 2f, band, D, r);
                        p.setStrokeWidth(r.stroke);
                        c.drawRoundRect(r.strokeRect, r.strokeCorner, r.strokeCorner, p);
                    } else {
                        p.setStrokeWidth(2f * D);
                        c.drawRoundRect(cell.centerX() - half, cell.centerY() - half, cell.centerX() + half,
                            cell.centerY() + half, half * 0.45f, half * 0.45f, p);
                    }
                    c.restore();
                    y += rowH + 4f;
                }
            }
            c.restore();
            File f = new File(dir, (floating ? "floating" : "docked") + ".png");
            try (FileOutputStream os = new FileOutputStream(f)) {
                out.compress(Bitmap.CompressFormat.PNG, 100, os);
            }
        }
    }
}
