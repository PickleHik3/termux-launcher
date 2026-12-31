package com.termux.app.wall;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The wallpaper canvas: framing, reach, the pan's two rules and the system's part (ADR 0047). */
public class WallCanvasTest {

    private static final int SW = 1080;
    private static final int SH = 2400;

    /** A rule with fixed margins, for the geometry alone. */
    private static WallCanvas.MarginRule fixed(float left, float top, float right, float bottom) {
        return (reachLeft, reachRight, out) -> {
            out[WallCanvas.LEFT] = left;
            out[WallCanvas.TOP] = top;
            out[WallCanvas.RIGHT] = right;
            out[WallCanvas.BOTTOM] = bottom;
        };
    }

    // ---- Default framing ----

    @Test
    public void aWidePlainPhotoGetsTheStandardReachToTheRightAtFullHeight() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        // A 3:2 landscape photo, 3600 x 2400: plenty of width.
        WallCanvas.defaultFraming(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, 0f, null,
            canvas, home);
        assertEquals(0, canvas[WallCanvas.TOP]);
        assertEquals(2400, canvas[WallCanvas.BOTTOM]);
        assertEquals(1620, canvas[WallCanvas.RIGHT] - canvas[WallCanvas.LEFT]);
        assertEquals("centred across", (3600 - 1620) / 2, canvas[WallCanvas.LEFT]);
        assertArrayEquals(new int[] {990, 0, 2070, 2400}, home);
    }

    @Test
    public void marginsAndLeftReachSurroundTheHomeView() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        float[] margins = {0.05f, 0.02f, 0.06f, 0.02f};
        WallCanvas.defaultFraming(8000, 2496, SW, SH, WallCanvas.STANDARD_REACH_LEFT,
            WallCanvas.STANDARD_REACH_RIGHT, 0f, margins, canvas, home);
        // 2496 tall = 1.04 screens at one picture pixel per screen pixel.
        assertEquals(0, canvas[WallCanvas.TOP]);
        assertEquals(2496, canvas[WallCanvas.BOTTOM]);
        assertEquals(48, home[WallCanvas.TOP]);
        assertEquals(2448, home[WallCanvas.BOTTOM]);
        assertEquals(SW, home[WallCanvas.RIGHT] - home[WallCanvas.LEFT]);
        assertEquals(Math.round(0.175f * SW), home[WallCanvas.LEFT] - canvas[WallCanvas.LEFT]);
        assertEquals("0.56 of a screen, rounded at each edge", 605,
            canvas[WallCanvas.RIGHT] - home[WallCanvas.RIGHT]);
    }

    @Test
    public void aPictureTooNarrowForTheReachGetsLessNeverAStretch() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        // 1350 x 2400: a quarter screen of room beside the home view, not half.
        WallCanvas.defaultFraming(1350, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, 0f, null,
            canvas, home);
        assertArrayEquals(new int[] {0, 0, 1350, 2400}, canvas);
        assertArrayEquals("the home view is one screen at full height",
            new int[] {0, 0, 1080, 2400}, home);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1350, 2400, home, SW, SH, null, new float[4], layout);
        assertEquals(270, layout.reach[WallCanvas.RIGHT]);
    }

    @Test
    public void aPictureNarrowerThanTheScreenIsZoomedUntilTheHomeViewFits() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(540, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, 0f, null,
            canvas, home);
        assertEquals(540, home[WallCanvas.RIGHT] - home[WallCanvas.LEFT]);
        assertEquals(1200, home[WallCanvas.BOTTOM] - home[WallCanvas.TOP]);
        assertEquals("centred down", 600, home[WallCanvas.TOP]);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(540, 2400, home, SW, SH, null, new float[4], layout);
        assertEquals(0, layout.reach[WallCanvas.LEFT]);
        assertEquals(0, layout.reach[WallCanvas.RIGHT]);
    }

    // ---- Layout ----

    @Test
    public void reachIsTheRoomLessTheMarginHeldToTheStandard() {
        int[] home = {100, 50, 1180, 2450};
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1180 + 1000, 2500, home, SW, SH, fixed(0.05f, 0.01f, 0.06f, 0.01f),
            new float[4], layout);
        assertEquals("100 px of room, all margin (54 asked)", 46, layout.reach[WallCanvas.LEFT]);
        assertEquals(54, layout.margin[WallCanvas.LEFT]);
        assertEquals("held to half a screen", 540, layout.reach[WallCanvas.RIGHT]);
        assertEquals(64, layout.margin[WallCanvas.RIGHT]);
        assertEquals(24, layout.margin[WallCanvas.TOP]);
        assertEquals("no reach above", 0, layout.reach[WallCanvas.TOP]);
        assertEquals(24, layout.margin[WallCanvas.BOTTOM]);
    }

    @Test
    public void aSideWithLessRoomThanItsMarginKeepsWhatItHas() {
        int[] home = {0, 10, 1080, 2410};
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1100, 2420, home, SW, SH, fixed(0.05f, 0.01f, 0.06f, 0.01f),
            new float[4], layout);
        assertEquals(0, layout.margin[WallCanvas.LEFT]);
        assertEquals(0, layout.reach[WallCanvas.LEFT]);
        assertEquals(20, layout.margin[WallCanvas.RIGHT]);
        assertEquals(0, layout.reach[WallCanvas.RIGHT]);
        assertEquals(10, layout.margin[WallCanvas.TOP]);
    }

    @Test
    public void theMarginRuleIsAskedAgainForTheReachThatLeaves() {
        int[] home = {0, 0, 1080, 2400};
        WallCanvas.MarginRule grows = (reachLeft, reachRight, out) -> {
            out[WallCanvas.LEFT] = 0f;
            out[WallCanvas.TOP] = 0f;
            out[WallCanvas.RIGHT] = 0.1f * reachRight;
            out[WallCanvas.BOTTOM] = 0f;
        };
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1080 + 594, 2400, home, SW, SH, grows, new float[4], layout);
        assertEquals(540, layout.reach[WallCanvas.RIGHT]);
        assertEquals(54, layout.margin[WallCanvas.RIGHT]);
    }

    @Test
    public void theFrameReachesPastTheScreenOnlyWhilePanning() {
        WallCanvas.Layout layout = new WallCanvas.Layout();
        layout.reach[WallCanvas.LEFT] = 270;
        layout.reach[WallCanvas.RIGHT] = 540;
        layout.margin[WallCanvas.LEFT] = 30;
        layout.margin[WallCanvas.TOP] = 36;
        layout.margin[WallCanvas.RIGHT] = 64;
        layout.margin[WallCanvas.BOTTOM] = 36;
        layout.reach[WallCanvas.BOTTOM] = 100;
        int[] extents = new int[4];
        WallCanvas.frameExtentsInto(layout, true, extents);
        assertArrayEquals(new int[] {300, 36, 604, 136}, extents);
        float[] source = new float[4];
        WallCanvas.frameSourceInto(new int[] {600, 72, 2760, 4872}, SH, extents, source);
        assertArrayEquals(new float[] {0f, 0f, 3968f, 5144f}, source, 0.01f);
        WallCanvas.frameExtentsInto(layout, false, extents);
        assertArrayEquals("landscape or parallax off: the home view alone",
            new int[] {0, 0, 0, 0}, extents);
    }

    @Test
    public void aLegacyFrameIsThePictureCoverCentred() {
        float[] source = new float[4];
        WallCanvas.legacyFrameSourceInto(1620, 2400, 1080, 2400, source);
        assertArrayEquals(new float[] {270f, 0f, 1350f, 2400f}, source, 0.01f);
        WallCanvas.legacyFrameSourceInto(1620, 2400, 1620, 2400, source);
        assertArrayEquals(new float[] {0f, 0f, 1620f, 2400f}, source, 0.01f);
    }

    // ---- The system's part ----

    @Test
    public void theLockScreenGetsTheHomeViewOfADefaultFraming() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(1620, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, 0f, null,
            canvas, home);
        int[] part = new int[4];
        WallCanvas.systemPartInto(1620, 2400, home, SW, SH, part);
        assertArrayEquals("Home page 1's part, the left of a 1.5-screen picture",
            new int[] {0, 0, 1080, 2400}, part);
    }

    @Test
    public void aLegacyWallpaperKeepsHandingTheSystemItsCentre() {
        int[] part = new int[4];
        WallCanvas.systemPartInto(1620, 2400, null, SW, SH, part);
        assertArrayEquals(new int[] {270, 0, 1350, 2400}, part);
        WallCanvas.systemPartInto(1000, 2400, null, SW, SH, part);
        assertArrayEquals("not wider than the screen: whole", new int[] {0, 0, 1000, 2400}, part);
    }

    // ---- The room a photo that moves needs ----

    private static void assertRoom(int width, int height, int[] home) {
        float w = home[WallCanvas.RIGHT] - home[WallCanvas.LEFT];
        float h = home[WallCanvas.BOTTOM] - home[WallCanvas.TOP];
        assertTrue("a column to the left", home[WallCanvas.LEFT] >= WallMap.COLUMN_SCREENS * w - 1.5f);
        assertTrue("two to the right", width - home[WallCanvas.RIGHT] >= 2 * WallMap.COLUMN_SCREENS * w - 1.5f);
        assertTrue("two rows below", height - home[WallCanvas.BOTTOM] >= 2 * WallMap.ROW_SCREENS * h - 1.5f);
        assertTrue(home[WallCanvas.TOP] >= 0);
    }

    @Test
    public void aPhotoOfTheScreensShapeStandsLargerForTheRoom() {
        int[] home = {0, 0, 1080, 2400};
        int[] roomy = new int[4];
        assertTrue(WallCanvas.roomInto(1080, 2400, home, null, roomy));
        assertRoom(1080, 2400, roomy);
        assertEquals("the middle stays the middle", 1200, (roomy[WallCanvas.TOP] + roomy[WallCanvas.BOTTOM]) / 2f, 1f);
        int height = roomy[WallCanvas.BOTTOM] - roomy[WallCanvas.TOP];
        assertEquals("larger by two rows above and two below, 1.4 times", 2400 / 1.4f, height, 1.5f);
        assertEquals("the screen's shape is kept", 1080f / 2400f,
            (roomy[WallCanvas.RIGHT] - roomy[WallCanvas.LEFT]) / (float) height, 1e-3f);
        int[] again = new int[4];
        assertTrue("a second pass changes nothing", !WallCanvas.roomInto(1080, 2400, roomy, null, again));
        assertArrayEquals(roomy, again);
    }

    @Test
    public void aFramingWithTheRoomIsLeftAsItIs() {
        int[] home = {500, 400, 1040, 1600};
        int[] roomy = new int[4];
        assertTrue(!WallCanvas.roomInto(3000, 3000, home, null, roomy));
        assertArrayEquals(home, roomy);
    }

    @Test
    public void aFramingZoomedInAtAnEdgeMovesAndKeepsItsSize() {
        // Zoomed in twofold on the picture's lower right corner.
        int[] roomy = new int[4];
        assertTrue(WallCanvas.roomInto(1080, 2400, new int[] {540, 1200, 1080, 2400}, null, roomy));
        assertRoom(1080, 2400, roomy);
        assertEquals("no larger than it was framed", 540, roomy[WallCanvas.RIGHT] - roomy[WallCanvas.LEFT]);
        assertEquals("only as far up as the rows need", 2400 - 1.2f * 1200, roomy[WallCanvas.TOP], 1.5f);
    }

    /** Any picture, however it was framed: the room is there, the shape kept, and it is shown no larger than needed. */
    @Test
    public void everyFramingGetsItsRoom() {
        java.util.Random random = new java.util.Random(97);
        for (int run = 0; run < 2000; run++) {
            int width = 300 + random.nextInt(5000), height = 300 + random.nextInt(5000);
            double unit = Math.min(width / 1080.0, height / 2400.0) * (0.3 + 0.7 * random.nextDouble());
            int w = (int) (1080 * unit), h = (int) (2400 * unit);
            int left = random.nextInt(width - w + 1), top = random.nextInt(height - h + 1);
            int[] home = {left, top, left + w, top + h};
            int[] roomy = new int[4];
            boolean changed = WallCanvas.roomInto(width, height, home, null, roomy);
            String why = width + "x" + height + " " + java.util.Arrays.toString(home) + " " + java.util.Arrays.toString(roomy);
            assertEquals(why, changed, !java.util.Arrays.equals(home, roomy));
            assertRoom(width, height, roomy);
            int roomyW = roomy[WallCanvas.RIGHT] - roomy[WallCanvas.LEFT], roomyH = roomy[WallCanvas.BOTTOM] - roomy[WallCanvas.TOP];
            assertTrue(why, roomyW <= w && roomyH <= h);
            assertEquals(why, w / (float) h, roomyW / (float) roomyH, 0.02f);
            boolean fits = w * 1.375f <= width && h * 1.4f <= height;
            if (fits) assertEquals("moved, not zoomed: " + why, h, roomyH, 1);
        }
    }

    // ---- The reach below ----

    @Test
    public void reachBelowIsHeldToTheStandardAndNoneIsGivenAbove() {
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1080, 5000, new int[] {0, 1000, 1080, 3400}, SW, SH, null, new float[4],
            layout);
        assertEquals(0, layout.reach[WallCanvas.TOP]);
        assertEquals(Math.round(WallCanvas.STANDARD_REACH_BELOW * SH), layout.reach[WallCanvas.BOTTOM], 1);
    }

    @Test
    public void aWallpaperWithNoRecordStartsFromWhatItsFirstPageShowed() {
        int[] home = new int[4];
        WallCanvas.legacyHomeInto(1620, 2400, SW, SH, new float[4], home);
        assertArrayEquals(new int[] {0, 0, 1080, 2400}, home);
    }
}
