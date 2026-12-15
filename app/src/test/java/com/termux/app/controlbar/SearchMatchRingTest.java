package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import com.termux.app.launcher.icon.AppDeckGeometry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The search match's ring wraps the icon and stays inside the Dock row's band. */
@RunWith(RobolectricTestRunner.class)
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

    @Test public void inADeckOfTwoRowsEachRowsBandIsItsOwnSliceAboveTheRail() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, 240f, 0f, 112f, 40f, 6f, 0, 0, 40, 1f, 0, 0, 1f, 2);
        assertEquals(2, g.rows);
        float border = AppDeckLayout.BORDER_DP;
        RectF first = new RectF();
        RectF second = new RectF();
        g.rowBand(0, border, first);
        g.rowBand(g.perRow, border, second);
        // The top row keeps clear of the plate's border; the edge between the rows is no border.
        assertEquals(g.deckTop + border, first.top, EPS);
        assertEquals(g.rowsTop + g.rowPx, first.bottom, EPS);
        assertEquals(first.bottom, second.top, EPS);
        // The second row ends where the rows do, above the rail's band and inside the border.
        assertEquals(g.rowsTop + 2f * g.rowPx, second.bottom, EPS);
        assertTrue(second.bottom <= g.deckBottom - border + EPS);
        assertTrue(second.bottom < g.railCentreY);
        // A ring in either row stays in its own slice, clear of the other row's icons.
        float icon = AppDeckGeometry.diameterPx(g.iconDensity(1f));
        for (RectF band : new RectF[] {first, second}) {
            SearchMatchRing.Result r = new SearchMatchRing.Result();
            SearchMatchRing.place(square(band.centerX(), band.centerY(), icon), icon / 2f, band, 1f, r);
            assertWithin(r.outer, band);
        }
    }
}
