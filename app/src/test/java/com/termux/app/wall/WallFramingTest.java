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

    private static final int COLUMN = Math.round(WallMap.COLUMN_SCREENS * SW);
    private static final int ROWS = Math.round(2 * WallMap.ROW_SCREENS * SH);

    private static void assertRoom(WallFraming f) {
        assertHomeCovered(f);
        // It opens on whole pixels of the photo.
        float px = 1f + 1f / f.unit();
        assertEquals("a column to the left", COLUMN, f.reachPx(WallCanvas.LEFT), px);
        assertTrue("at least two to the right", f.reachPx(WallCanvas.RIGHT) >= 2 * COLUMN - px);
        assertEquals("none above: nothing stands above Home", 0, f.reachPx(WallCanvas.TOP));
        assertTrue("two rows below", f.reachPx(WallCanvas.BOTTOM) >= ROWS - px);
        assertEquals("Home stands in the middle, from top to bottom", (f.photoHeight() - SH * f.unit()) / 2f,
            f.homeTop(), 1f);
    }

    @Test
    public void aWidePhotoOpensWithTheMostReach() {
        WallFraming f = photo(3600, 2400, WallCanvas.STANDARD_REACH_LEFT);
        assertRoom(f);
        assertEquals("larger by two rows above and two below", 1f / 1.4f, f.unit(), EPS);
        assertEquals("half a screen to the right", SW / 2, f.reachPx(WallCanvas.RIGHT));
    }

    @Test
    public void aPhotoOfAnyShapeOpensInTheMiddleWithItsRoom() {
        for (int[] size : new int[][] {{SW, SH}, {3600, 2400}, {900, 3000}, {500, 400}}) {
            WallFraming f = photo(size[0], size[1], WallCanvas.STANDARD_REACH_LEFT);
            assertRoom(f);
            assertTrue("what is framed is what Home shows", f.roomChosen());
        }
    }

    @Test
    public void aPhotoMayBeZoomedOutUntilHomeShowsItWholeAndDraggedToItsEdges() {
        WallFraming f = photo(SW, SH, WallCanvas.STANDARD_REACH_LEFT);
        f.zoomBy(0.01f, SW / 2f, SH / 2f);
        assertEquals("the whole photo", 1f, f.unit(), EPS);
        for (int side = 0; side < 4; side++) assertEquals("nothing left, side " + side, 0, f.reachPx(side));
        WallFraming wide = photo(3600, 2400, WallCanvas.STANDARD_REACH_LEFT);
        wide.dragBy(-100_000f, -100_000f);
        assertHomeCovered(wide);
        assertEquals("dragged to its lower right corner", 0, wide.reachPx(WallCanvas.RIGHT));
        assertEquals(0, wide.reachPx(WallCanvas.BOTTOM));
        assertTrue("what the user left is what they get", wide.roomChosen());
        wide.setMoves(false);
        assertTrue("nothing moved: they saw no room to choose", !wide.roomChosen());
    }

    @Test
    public void applyUntouchedStoresWhatTheCanvasReadsBack() {
        // A 12 MP 4:3 photo, larger than the screen: stored at the screen's scale.
        WallFraming f = photo(4000, 3000, WallCanvas.STANDARD_REACH_LEFT);
        int[] size = new int[2];
        int[] home = new int[4];
        f.storedSizeInto(size);
        f.storedHomeInto(home);
        assertEquals(COLUMN + SW + SW / 2, size[0]);
        assertEquals(SH + ROWS, size[1], 1);
        assertArrayEquals(new int[] {COLUMN, 0, COLUMN + SW, SH}, home);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(size[0], size[1], home, SW, SH, null, new float[4], layout);
        assertEquals(SW / 2, layout.reach[WallCanvas.RIGHT]);
        assertEquals(COLUMN, layout.reach[WallCanvas.LEFT]);
        assertEquals(ROWS, layout.reach[WallCanvas.BOTTOM], 1);
        float[] source = new float[4];
        f.sourceInto(source);
        assertEquals("the source keeps the stored picture's aspect at the photo's scale", (float) size[0] / size[1],
            (source[WallCanvas.RIGHT] - source[WallCanvas.LEFT]) / (source[WallCanvas.BOTTOM] - source[WallCanvas.TOP]), 1e-3f);
    }

    /** With Parallax off nothing moves, so the photo needs no room and may stand as large as the screen shows it. */
    @Test
    public void aPhotoThatDoesNotMoveIsFramedEdgeToEdge() {
        WallFraming f = new WallFraming();
        f.setMoves(false);
        f.reset(SW, SH, SW, SH, WallCanvas.STANDARD_REACH_LEFT, WallCanvas.STANDARD_REACH_RIGHT);
        f.zoomBy(0.01f, 0f, 0f);
        assertEquals("the whole photo", 1f, f.unit(), EPS);
        WallFraming wide = new WallFraming();
        wide.setMoves(false);
        wide.reset(3600, 2400, SW, SH, WallCanvas.STANDARD_REACH_LEFT, WallCanvas.STANDARD_REACH_RIGHT);
        wide.dragBy(-100_000f, 0f);
        assertHomeCovered(wide);
        assertEquals("dragged to its right edge", 0, wide.reachPx(WallCanvas.RIGHT));
        assertEquals("a snapshot keeps the rule", 0, wide.snapshot(SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, false).reachPx(WallCanvas.RIGHT));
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
        // With no rows below, the canvas around the home view is the one the framing was opened on.
        float[] margins = new float[4];
        LayeredPhotoLayers.marginsInto(WallCanvas.STANDARD_REACH_LEFT, WallCanvas.STANDARD_REACH_RIGHT, margins);
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(9000, 3000, SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, 0f, margins, canvas, home);
        int[] around = new int[4];
        WallFraming.canvasAroundHomeInto(home, 9000, 3000, SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, 0f, margins, around);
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
            0f, margins, around);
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
    }

}
