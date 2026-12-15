package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.termux.app.launcher.icon.AppDeckGeometry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** The search match's ring wraps the icon and stays inside the Dock row's band. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
public class SearchMatchRingTest {

    private static final float D = 2.625f;
    private static final float EPS = 1e-3f;

    private static RectF square(float cx, float cy, float size) {
        return new RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
    }

    private static SearchMatchRing.Result place(RectF icon, float corner, RectF band) {
        SearchMatchRing.Result r = new SearchMatchRing.Result();
        SearchMatchRing.place(icon, corner, band, D, r);
        return r;
    }

    /** The formula before: the cell's own square, a 2 dp stroke centred on its edge. */
    private static RectF legacyOuter(RectF cell, float iconDensity) {
        float half = Math.min(Math.min(cell.width(), cell.height()), AppDeckLayout.TARGET_DP * iconDensity) / 2f;
        float s = 2f * D / 2f;
        return new RectF(cell.centerX() - half - s, cell.centerY() - half - s,
            cell.centerX() + half + s, cell.centerY() + half + s);
    }

    private static void assertWithin(RectF inner, RectF band) {
        assertTrue(inner + " in " + band, inner.left >= band.left - EPS && inner.top >= band.top - EPS
            && inner.right <= band.right + EPS && inner.bottom <= band.bottom + EPS);
    }

    @Test public void aRoomyRowRingsTheIconWithOneEvenGap() {
        float icon = AppDeckGeometry.diameterPx(D);
        RectF ic = square(100f, 100f, icon);
        RectF band = new RectF(30f, 30f, 170f, 170f);
        SearchMatchRing.Result r = place(ic, icon / 2f, band);
        float gap = SearchMatchRing.GAP_DP * D;
        assertEquals(gap, r.gap, EPS);
        assertEquals(ic.left - gap, r.outer.left, EPS);
        assertEquals(ic.top - gap, r.outer.top, EPS);
        assertEquals(ic.right + gap, r.outer.right, EPS);
        assertEquals(ic.bottom + gap, r.outer.bottom, EPS);
        assertWithin(r.outer, band);
    }

    @Test public void theCornerIsConcentricWithTheIconAndTheStrokeIsInsideTheOuterEdge() {
        float icon = AppDeckGeometry.diameterPx(D);
        SearchMatchRing.Result r = place(square(100f, 100f, icon), icon / 2f, new RectF(0, 0, 200, 200));
        assertEquals(icon / 2f + SearchMatchRing.GAP_DP * D, r.corner, EPS);
        float stroke = SearchMatchRing.STROKE_DP * D;
        assertEquals(stroke, r.stroke, EPS);
        // The stroke's outer edge is the bound: half the stroke out from the stroked rect.
        assertEquals(r.outer.left, r.strokeRect.left - stroke / 2f, EPS);
        assertEquals(r.outer.bottom, r.strokeRect.bottom + stroke / 2f, EPS);
        assertEquals(r.corner - stroke / 2f, r.strokeCorner, EPS);
    }

    @Test public void aBoxIconKeepsARoundedSquareConcentricWithItsBox() {
        float side = 30f * D;
        float corner = side * SearchMatchRing.BOX_CORNER_SHARE;
        SearchMatchRing.Result r = place(square(100f, 100f, side), corner, new RectF(0, 0, 200, 200));
        assertEquals(corner + SearchMatchRing.GAP_DP * D, r.corner, EPS);
    }

    @Test public void aTightRowGivesTheGapUpFirstThenTheRingShrinksToTheBand() {
        float icon = AppDeckGeometry.diameterPx(D);
        // Room for the icon and 1 px of gap: the gap shrinks, the icon stays whole inside the ring.
        float roomy = icon / 2f + 1f;
        RectF band = new RectF(100f - 80f, 100f - roomy, 100f + 80f, 100f + roomy);
        SearchMatchRing.Result r = place(square(100f, 100f, icon), icon / 2f, band);
        assertEquals(1f, r.gap, EPS);
        assertWithin(r.outer, band);
        assertEquals(icon + 2f, r.outer.width(), EPS);
        // A band smaller than the icon: no gap, and the ring is the band.
        RectF tiny = new RectF(100f - 80f, 100f - icon / 2f + 4f, 100f + 80f, 100f + icon / 2f - 4f);
        SearchMatchRing.Result t = place(square(100f, 100f, icon), icon / 2f, tiny);
        assertEquals(0f, t.gap, EPS);
        assertWithin(t.outer, tiny);
        assertEquals(tiny.height(), t.outer.height(), EPS);
    }

    @Test public void aCellWiderThanTallAndTallerThanWideBothStayInTheirBand() {
        float icon = AppDeckGeometry.diameterPx(D);
        RectF wide = new RectF(20f, 60f, 220f, 60f + icon + 6f);
        RectF tall = new RectF(60f, 20f, 60f + icon + 6f, 220f);
        for (RectF band : new RectF[] {wide, tall}) {
            SearchMatchRing.Result r = place(square(band.centerX(), band.centerY(), icon), icon / 2f, band);
            assertWithin(r.outer, band);
            assertTrue(r.outer.width() >= icon - EPS || r.outer.width() == band.width());
        }
    }

    @Test public void theFormulaBeforeRanOverThePlateBorderInARowAsTallAsItsCell() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 0f, 48f * D, 40f, 6f, 2, 12, D);
        RectF cell = new RectF(g.slotLeft(0), g.slotCentreY(0) - 24f * D, g.slotLeft(0) + g.targetPx,
            g.slotCentreY(0) + 24f * D);
        RectF band = new RectF();
        g.rowBand(0, AppDeckLayout.BORDER_DP * D, band);
        RectF old = legacyOuter(cell, g.iconDensity(D));
        assertTrue("the old ring is past the band", old.top < band.top || old.bottom > band.bottom);
        float icon = AppDeckGeometry.diameterPx(g.iconDensity(D));
        SearchMatchRing.Result r = place(square(cell.centerX(), cell.centerY(), icon), icon / 2f, band);
        assertWithin(r.outer, band);
    }

    @Test public void theDeckBandIsTheRowsSliceInsideThePlateBorder() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 0f, 120f * D, 40f, 6f, 2, 12, D);
        RectF band = new RectF();
        float border = AppDeckLayout.BORDER_DP * D;
        g.rowBand(0, border, band);
        assertEquals(g.deckTop + border, band.top, EPS);
        assertTrue(band.bottom <= g.deckBottom - border + EPS);
        assertEquals(g.slotLeft(0), band.left, EPS);
        assertEquals(g.targetPx, band.width(), EPS);
    }

    /** Looks: before and after at two Dock sizes, Docked and Floating, to the review folder. */
    @Test public void rendersBeforeAndAfter() throws IOException {
        File dir = new File("/home/amalvajdan/reports/night-2026-12-15/search-ring");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        float mag = 4f;
        float rowDp[] = {48f, 60f};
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
                        SearchMatchRing.Result r = place(square(cell.centerX(), cell.centerY(), icon), icon / 2f, band);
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
