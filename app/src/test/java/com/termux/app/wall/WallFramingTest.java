package com.termux.app.wall;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The framing step's maths (ADR 0047): it opens on the default framing, drag and pinch never
 * leave the home view uncovered, the reach shortens as the photo runs out, the overlay's cell has
 * the screen's aspect, and what Apply stores gives back the same reach through {@link
 * WallCanvas#layout}.
 */
public class WallFramingTest {

    private static final int SW = 1080;
    private static final int SH = 2400;
    private static final float EPS = 1e-3f;

    private static WallFraming photo(int width, int height, float left) {
        WallFraming f = new WallFraming();
        f.reset(width, height, SW, SH, left, WallCanvas.STANDARD_REACH_RIGHT);
        return f;
    }

    private static void assertHomeCovered(WallFraming f) {
        assertTrue("left", f.homeLeft() >= -EPS);
        assertTrue("top", f.homeTop() >= -EPS);
        assertTrue("right", f.homeLeft() + SW * f.unit() <= f.photoWidth() + 0.01f);
        assertTrue("bottom", f.homeTop() + SH * f.unit() <= f.photoHeight() + 0.01f);
    }

    @Test
    public void itOpensOnTheDefaultFramingWithTheStandardReach() {
        WallFraming f = photo(3600, 2400, 0f);
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, null,
            canvas, home);
        assertEquals(home[WallCanvas.LEFT], f.homeLeft(), EPS);
        assertEquals(home[WallCanvas.TOP], f.homeTop(), EPS);
        assertEquals("zoomed in by the reach below", 1f / 1.125f, f.unit(), EPS);
        assertEquals("half a screen to the right", SW / 2, f.reachPx(WallCanvas.RIGHT));
        assertEquals("no page left of Home page 1: no left reach", 0, f.reachPx(WallCanvas.LEFT));
        assertEquals("none above: the drift never goes up", 0, f.reachPx(WallCanvas.TOP));
        assertEquals("an eighth of a screen below", SH / 8, f.reachPx(WallCanvas.BOTTOM));
    }

    @Test
    public void aPhotoFramingKeepsTheVerticalReachWhereverItIsDraggedOrZoomed() {
        WallFraming f = photo(3600, 2400, 0f);
        f.zoomBy(0.01f, SW / 2f, SH / 2f);
        assertEquals(0, f.reachPx(WallCanvas.TOP));
        assertEquals(SH / 8, f.reachPx(WallCanvas.BOTTOM));
        f.dragBy(0f, 100_000f);
        assertEquals("dragged down to the top: nothing is held above", 0,
            f.reachPx(WallCanvas.TOP));
        f.zoomBy(2f, 0f, 0f);
        f.dragBy(0f, -100_000f);
        assertEquals(SH / 8, f.reachPx(WallCanvas.BOTTOM));
        assertHomeCovered(f);
        // What Apply stores reads back the room, and a load has nothing to re-fit.
        int[] size = new int[2];
        int[] home = new int[4];
        f.storedSizeInto(size);
        f.storedHomeInto(home);
        int[] fitted = new int[4];
        assertTrue(!WallCanvas.refitVerticalReachInto(size[0], size[1], home, fitted));
    }

    @Test
    public void aPageLeftOfHomeAddsAQuarterScreenOfLeftReach() {
        WallFraming f = photo(4000, 2400, WallCanvas.STANDARD_REACH_LEFT);
        assertEquals(SW / 4, f.reachPx(WallCanvas.LEFT));
        assertEquals(SW / 2, f.reachPx(WallCanvas.RIGHT));
    }

    @Test
    public void applyUntouchedStoresTheStandardReachThatTheCanvasReadsBack() {
        // A 12 MP 4:3 photo, larger than the screen: stored at the screen's scale.
        WallFraming f = photo(4000, 3000, 0f);
        int[] size = new int[2];
        int[] home = new int[4];
        f.storedSizeInto(size);
        f.storedHomeInto(home);
        assertArrayEquals(new int[] {SW + SW / 2, SH + SH / 8}, size);
        assertArrayEquals(new int[] {0, 0, SW, SH}, home);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(size[0], size[1], home, SW, SH, null, new float[4], layout);
        assertEquals(SW / 2, layout.reach[WallCanvas.RIGHT]);
        assertEquals(0, layout.reach[WallCanvas.LEFT]);
        assertEquals(0, layout.reach[WallCanvas.TOP]);
        assertEquals(SH / 8, layout.reach[WallCanvas.BOTTOM]);
        float[] source = new float[4];
        f.sourceInto(source);
        assertEquals("the source keeps the stored picture's aspect at the photo's scale",
            (float) (SW + SW / 2) / (SH + SH / 8),
            (source[WallCanvas.RIGHT] - source[WallCanvas.LEFT])
                / (source[WallCanvas.BOTTOM] - source[WallCanvas.TOP]), 1e-3f);
    }

    @Test
    public void dragNeverLeavesTheHomeViewEmpty() {
        WallFraming f = photo(3600, 2400, 0f);
        f.dragBy(100_000f, 100_000f);
        assertHomeCovered(f);
        assertEquals(0f, f.homeLeft(), EPS);
        f.dragBy(-100_000f, -100_000f);
        assertHomeCovered(f);
        assertEquals(3600 - SW * f.unit(), f.homeLeft(), EPS);
    }

    @Test
    public void draggingToTheRightEndShortensTheRightReachToNothing() {
        WallFraming f = photo(3600, 2400, 0f);
        f.dragBy(-100_000f, 0f);
        assertEquals(0, f.reachPx(WallCanvas.RIGHT));
        f.dragBy(SW / 4f, 0f);
        assertEquals("the lines shorten as the photo runs out", SW / 4, f.reachPx(WallCanvas.RIGHT));
    }

    @Test
    public void pinchIsHeldBetweenTheLeastZoomAndTheMost() {
        WallFraming f = photo(3600, 2400, 0f);
        f.zoomBy(0.01f, SW / 2f, SH / 2f);
        assertEquals("never zoomed out past the home view", f.maxUnit(), f.unit(), EPS);
        assertHomeCovered(f);
        f.zoomBy(1000f, SW / 2f, SH / 2f);
        assertEquals(f.maxUnit() / WallFraming.MAX_ZOOM, f.unit(), EPS);
        assertHomeCovered(f);
    }

    @Test
    public void pinchKeepsThePointUnderTheFingersPut() {
        WallFraming f = photo(3600, 2400, 0f);
        f.dragBy(-500f, 0f);
        float focusX = 300f;
        float focusY = 900f;
        float photoX = f.homeLeft() + focusX * f.unit();
        float photoY = f.homeTop() + focusY * f.unit();
        f.zoomBy(2f, focusX, focusY);
        assertEquals(photoX, f.homeLeft() + focusX * f.unit(), 0.01f);
        assertEquals(photoY, f.homeTop() + focusY * f.unit(), 0.01f);
    }

    @Test
    public void zoomingInGivesTheFullReachToAPhotoTooNarrowForIt() {
        // A screen-shaped photo has only the room the vertical reach's zoom leaves beside it.
        WallFraming f = photo(SW, SH, 0f);
        assertEquals(SW / 8, f.reachPx(WallCanvas.RIGHT));
        f.zoomBy(2f, 0f, 0f);
        assertEquals(SW / 2, f.reachPx(WallCanvas.RIGHT));
        assertHomeCovered(f);
    }

    @Test
    public void theCellHasTheScreensAspectAndRoomForTheStandardReach() {
        WallFraming f = photo(3600, 2400, WallCanvas.STANDARD_REACH_LEFT);
        WallFraming.Overlay o = new WallFraming.Overlay();
        f.overlayInto(1080, 1800, 24, false, o);
        float cellW = o.cell[WallCanvas.RIGHT] - o.cell[WallCanvas.LEFT];
        float cellH = o.cell[WallCanvas.BOTTOM] - o.cell[WallCanvas.TOP];
        assertEquals((float) SW / SH, cellW / cellH, 1e-4f);
        float span = (WallCanvas.STANDARD_REACH_LEFT + 1f + WallCanvas.STANDARD_REACH_RIGHT) * cellW;
        assertTrue("the standard span fits", span <= 1080 - 48 + 0.01f);
        assertEquals(o.cell[WallCanvas.LEFT] - f.reachPx(WallCanvas.LEFT) * o.scale,
            o.kept[WallCanvas.LEFT], EPS);
        assertEquals(o.cell[WallCanvas.RIGHT] + f.reachPx(WallCanvas.RIGHT) * o.scale,
            o.kept[WallCanvas.RIGHT], EPS);
        assertEquals(o.cell[WallCanvas.TOP] - f.reachPx(WallCanvas.TOP) * o.scale,
            o.kept[WallCanvas.TOP], EPS);
        assertEquals(o.cell[WallCanvas.BOTTOM] + f.reachPx(WallCanvas.BOTTOM) * o.scale,
            o.kept[WallCanvas.BOTTOM], EPS);
        assertTrue("the reach above and below fits too", o.kept[WallCanvas.TOP] >= 24 - EPS
            && o.kept[WallCanvas.BOTTOM] <= 1800 - 24 + EPS);
        float[] m = new float[3];
        f.photoToViewInto(o, m);
        assertEquals("the home view's corner lands on the cell's",
            o.cell[WallCanvas.LEFT], f.homeLeft() * m[0] + m[1], 0.01f);
        assertEquals(o.cell[WallCanvas.BOTTOM],
            (f.homeTop() + SH * f.unit()) * m[0] + m[2], 0.01f);
    }

    @Test
    public void thePreviewShowsTheHomeViewAloneAsLargeAsTheViewAllows() {
        WallFraming f = photo(3600, 2400, 0f);
        WallFraming.Overlay o = new WallFraming.Overlay();
        f.overlayInto(1080, 2400, 24, true, o);
        assertArrayEquals(new float[] {0f, 0f, 1080f, 2400f}, o.cell, EPS);
        assertArrayEquals(o.cell, o.kept, EPS);
    }

    @Test
    public void aRestoredFramingIsClampedToThePhoto() {
        WallFraming f = photo(3600, 2400, 0f);
        f.set(-50f, 9999f, 50f);
        assertEquals(f.maxUnit(), f.unit(), EPS);
        assertHomeCovered(f);
        f.set(1000f, 0f, 0.5f);
        assertEquals(1000f, f.homeLeft(), EPS);
        assertEquals(0.5f, f.unit(), EPS);
    }

    @Test
    public void decodingIsSampledUnderTheBudget() {
        assertEquals(1, WallFraming.sampleSize(1080, 2400, 1080L * 2400));
        assertEquals(2, WallFraming.sampleSize(4000, 3000, 6_000_000L));
        assertEquals(4, WallFraming.sampleSize(8000, 6000, 6_000_000L));
    }

    @Test
    public void anUprightRectangleMapsBackToTheRawPixelsForEachRotation() {
        float[] upright = {10, 20, 110, 220};
        float[] out = new float[4];
        // Raw 400 x 300 rotated 90 shows as 300 x 400.
        WallFraming.uprightToRawInto(upright, 400, 300, 0, out);
        assertArrayEquals(upright, out, EPS);
        WallFraming.uprightToRawInto(upright, 400, 300, 90, out);
        assertArrayEquals(new float[] {20, 190, 220, 290}, out, EPS);
        WallFraming.uprightToRawInto(upright, 400, 300, 180, out);
        assertArrayEquals(new float[] {290, 80, 390, 280}, out, EPS);
        WallFraming.uprightToRawInto(upright, 400, 300, 270, out);
        assertArrayEquals(new float[] {180, 10, 380, 110}, out, EPS);
    }

    @Test
    public void theHomeRectIsTheHomeViewInThePhotosPixels() {
        WallFraming f = photo(6000, 4000, 0f);
        f.set(1000f, 500f, 1f);
        float[] home = new float[4];
        f.homeRectInto(home);
        assertArrayEquals(new float[] {1000, 500, 1000 + SW, 500 + SH}, home, EPS);
    }

    @Test
    public void theCanvasAroundTheDefaultHomeIsTheDefaultCanvas() {
        // A Layered photo framed where the step opened is cut exactly as before framing existed.
        float[] margins = new float[4];
        LayeredPhotoLayers.marginsInto(WallCanvas.STANDARD_REACH_LEFT, WallCanvas.STANDARD_REACH_RIGHT, margins);
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(9000, 3000, SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, 0f, margins, canvas, home);
        int[] around = new int[4];
        WallFraming.canvasAroundHomeInto(home, 9000, 3000, SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, margins, around);
        for (int i = 0; i < 4; i++) assertEquals("side " + i, canvas[i], around[i], 2);
    }

    @Test
    public void theCanvasAroundAMovedHomeStaysInsideThePhoto() {
        float[] margins = new float[4];
        LayeredPhotoLayers.marginsInto(0f, WallCanvas.STANDARD_REACH_RIGHT, margins);
        // Home view at the photo's right edge, zoomed in: no reach is left on the right.
        int[] home = {5000 - 540, 1000, 5000, 1000 + 1200};
        int[] around = new int[4];
        WallFraming.canvasAroundHomeInto(home, 5000, 4000, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT,
            margins, around);
        assertEquals(5000, around[WallCanvas.RIGHT]);
        assertEquals(home[WallCanvas.LEFT] - Math.round(margins[WallCanvas.LEFT] * 540), around[WallCanvas.LEFT], 1);
        assertTrue(around[WallCanvas.TOP] < home[WallCanvas.TOP]);
        assertTrue(around[WallCanvas.BOTTOM] > home[WallCanvas.BOTTOM] && around[WallCanvas.BOTTOM] <= 4000);
    }

    // ---- A video: opens on the centre cover, no reach until it is moved ----------------------

    private static WallFraming video(int width, int height) {
        WallFraming f = new WallFraming();
        f.reset(width, height, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, true);
        return f;
    }

    @Test
    public void aVideoOpensOnTheCentreCoverWithNoReach() {
        // 16:9 landscape, 1920 x 1080: the cover is its full height, centred across.
        WallFraming f = video(1920, 1080);
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(1920, 1080, SW, SH, 0f, 0f, 0f, null, canvas, home);
        assertEquals(home[WallCanvas.LEFT], f.homeLeft(), EPS);
        assertEquals(0f, f.homeTop(), EPS);
        assertTrue(f.reachHeld());
        assertEquals(0, f.reachPx(WallCanvas.LEFT));
        assertEquals("picture is on offer but not yet asked for", 0, f.reachPx(WallCanvas.RIGHT));
        int[] size = new int[2];
        f.storedSizeInto(size);
        assertEquals(SW, size[0]);
    }

    @Test
    public void movingTheVideoGivesTheReachThePictureOffers() {
        WallFraming f = video(1920, 1080);
        f.dragBy(200f, 0f);
        assertTrue(!f.reachHeld());
        // Dragged right: the photo moves right under the overlay, the home view slides left.
        assertTrue(f.reachPx(WallCanvas.RIGHT) > 0);
        assertTrue(f.reachPx(WallCanvas.RIGHT) <= SW / 2);
        assertHomeCovered(f);
    }

    @Test
    public void zoomingOrAnyChangeReleasesTheHold() {
        WallFraming zoomed = video(1920, 1080);
        zoomed.zoomBy(1f, 0f, 0f);
        assertTrue("a no-op zoom changes nothing", zoomed.reachHeld());
        zoomed.zoomBy(1.5f, 0f, 0f);
        assertTrue(!zoomed.reachHeld());
        WallFraming noop = video(1920, 1080);
        noop.dragBy(0f, 0f);
        noop.set(noop.homeLeft(), noop.homeTop(), noop.unit());
        assertTrue("restoring the same framing keeps the hold", noop.reachHeld());
        noop.set(noop.homeLeft() - 10f, noop.homeTop(), noop.unit());
        assertTrue(!noop.reachHeld());
    }

    @Test
    public void aPhotoNeverHoldsItsReach() {
        assertTrue(!photo(3600, 2400, 0f).reachHeld());
        WallFraming f = new WallFraming();
        f.reset(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, false);
        assertTrue(!f.reachHeld());
        assertEquals(SW / 2, f.reachPx(WallCanvas.RIGHT));
    }

    @Test
    public void applyPreservesPreviewCrop() {
        // A video's preview opens on the centre cover and holds no reserved reach; Apply stores
        // that crop exactly, after a sideways pan at the least zoom.
        WallFraming preview = new WallFraming();
        preview.reset(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, true);
        preview.set(preview.homeLeft() + 400f, preview.homeTop(), preview.unit());
        WallFraming stored = preview.snapshot(SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, true);
        assertEquals(preview.homeLeft(), stored.homeLeft(), EPS);
        assertEquals(preview.homeTop(), stored.homeTop(), EPS);
        assertEquals(preview.unit(), stored.unit(), EPS);
        // The plain photo snapshot reserves the reach below and moves the crop: the old Apply.
        WallFraming plain = new WallFraming();
        plain.reset(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT);
        plain.set(preview.homeLeft(), preview.homeTop(), preview.unit());
        assertTrue(Math.abs(plain.unit() - preview.unit()) > EPS);
    }

    @Test
    public void besideTheFramingKeepsNoReachBelow() {
        WallFraming below = photo(3600, 2400, 0f);
        assertTrue(below.reachPx(WallCanvas.BOTTOM) >= 0);
        WallFraming beside = new WallFraming();
        beside.setReachBelow(false);
        beside.reset(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT);
        assertEquals(0, beside.reachPx(WallCanvas.BOTTOM));
        assertTrue("sideways reach stays", beside.reachPx(WallCanvas.RIGHT) > 0);
        assertTrue("the least zoom no longer keeps room below", beside.maxUnit() >= below.maxUnit());
        WallFraming.Overlay o = new WallFraming.Overlay();
        beside.overlayInto(1000, 1000, 0, false, o);
        assertEquals("the overlay keeps nothing below the cell", o.cell[WallCanvas.BOTTOM], o.kept[WallCanvas.BOTTOM], 1e-3f);
        assertEquals("a snapshot keeps the rule", 0,
            beside.snapshot(SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, false).reachPx(WallCanvas.BOTTOM));
    }
}
