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
        assertEquals(Math.round(0.30f * SW), home[WallCanvas.LEFT] - canvas[WallCanvas.LEFT]);
        assertEquals("0.56 of a screen, rounded at each edge", 604,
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
        int[] extents = new int[4];
        WallCanvas.frameExtentsInto(layout, true, extents);
        assertArrayEquals(new int[] {300, 36, 604, 36}, extents);
        float[] source = new float[4];
        WallCanvas.frameSourceInto(new int[] {600, 72, 2760, 4872}, SH, extents, source);
        assertArrayEquals(new float[] {0f, 0f, 3968f, 4944f}, source, 0.01f);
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

    // ---- The pan: legacy parity ----

    @Test
    public void withNoRecordThePanIsTheOldRuleExactly() {
        int[][] sizes = {{1620, 2400}, {1080, 2400}, {2430, 3600}, {4000, 2400}, {1100, 2400}};
        for (int[] size : sizes) {
            int spare = WallCanvas.legacySparePx(size[0], size[1], SW, SH);
            assertEquals(Math.max(0, WallParallax.spanPx(size[0], size[1], SW, SH) - SW), spare);
            for (int rows = 1; rows <= 5; rows++) {
                for (float p = -1f; p <= rows + 1; p += 0.25f) {
                    assertEquals(WallParallax.offsetPx(p, rows, spare),
                        WallCanvas.panPx(false, p, rows, 2, 300, spare), 0f);
                }
            }
        }
    }

    @Test
    public void aFullReachWallpaperWithNoAiPagePansExactlyAsBefore() {
        // Home page 1 first in the row: the anchored rule is the old one, number for number.
        for (int rows = 1; rows <= 6; rows++) {
            for (float p = 0f; p <= rows - 1; p += 0.125f) {
                assertEquals(WallParallax.offsetPx(p, rows, 540),
                    WallCanvas.panPx(true, p, rows, 0, 0, 540), 1e-4f);
            }
        }
        // WallParallaxTest's own numbers.
        assertEquals(270f, WallCanvas.panPx(true, 1f, 3, 0, 0, 540), 0f);
        assertEquals(540f, WallCanvas.panPx(true, 2f, 3, 0, 0, 540), 0f);
    }

    // ---- The pan: anchored ----

    @Test
    public void homePageOneRestsOnTheHomeViewWhateverTheRowHolds() {
        for (int left = 0; left <= 3; left++) {
            for (int rows = left + 1; rows <= left + 5; rows++) {
                assertEquals(0f, WallCanvas.anchoredPanPx(left, rows, left, 270, 540), 0f);
            }
        }
    }

    @Test
    public void eachSideSpreadsItsOwnReach() {
        // [AI][Home1][Home2][Terminal]: anchor 1.
        assertEquals(-270f, WallCanvas.anchoredPanPx(0f, 4, 1, 270, 540), 0f);
        assertEquals(270f, WallCanvas.anchoredPanPx(2f, 4, 1, 270, 540), 0f);
        assertEquals("the last page at the reach's end",
            540f, WallCanvas.anchoredPanPx(3f, 4, 1, 270, 540), 0f);
        assertEquals(-135f, WallCanvas.anchoredPanPx(0.5f, 4, 1, 270, 540), 1e-4f);
    }

    @Test
    public void theAnchoredPanIsContinuousAcrossTheAnchorAndEverySeam() {
        float previous = WallCanvas.anchoredPanPx(0f, 5, 2, 270, 540);
        for (float p = 0.001f; p <= 4f; p += 0.001f) {
            float pan = WallCanvas.anchoredPanPx(p, 5, 2, 270, 540);
            assertTrue("no jump at " + p, Math.abs(pan - previous) < 1f);
            assertTrue("never backwards at " + p, pan >= previous);
            previous = pan;
        }
    }

    @Test
    public void aSideWithNoReachStaysOnTheHomeView() {
        assertEquals(0f, WallCanvas.anchoredPanPx(0f, 3, 1, 0, 540), 0f);
        assertEquals(0f, WallCanvas.anchoredPanPx(2f, 3, 1, 270, 0), 0f);
        assertEquals("nothing to the right of the home view: still",
            0f, WallCanvas.anchoredPanPx(3f, 4, 0, 0, 0), 0f);
    }

    @Test
    public void pastEitherEndThePictureHolds() {
        assertEquals(-270f, WallCanvas.anchoredPanPx(-0.5f, 3, 1, 270, 540), 0f);
        assertEquals(540f, WallCanvas.anchoredPanPx(2.5f, 3, 1, 270, 540), 0f);
        assertEquals(0f, WallCanvas.anchoredPanPx(Float.NaN, 3, 1, 270, 540), 0f);
    }

    @Test
    public void aSettleIsHeldInsideTheReachOnBothSides() {
        assertEquals(WallParallax.settlingOffsetPx(100f, -300f, 0.5f, 540),
            WallCanvas.settlingPanPx(100f, -300f, 0.5f, 0, 540), 0f);
        assertEquals(-270f, WallCanvas.settlingPanPx(-200f, -300f, 1f, 270, 540), 0f);
        assertEquals(540f, WallCanvas.settlingPanPx(500f, 300f, 1f, 270, 540), 0f);
        assertEquals(-50f, WallCanvas.settlingPanPx(-200f, 300f, 0.5f, 270, 540), 0f);
    }

    // ---- The vertical reach: Trmx's stack ----

    @Test
    public void theDefaultFramingLeavesAnEighthOfAScreenBelowOnly() {
        int[] canvas = new int[4];
        int[] home = new int[4];
        WallCanvas.defaultFraming(3600, 2400, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, null,
            canvas, home);
        // The canvas is 1.125 screens tall at the picture's full height, home at its top.
        assertArrayEquals(new int[] {1080, 0, 2520, 2400}, canvas);
        assertArrayEquals(new int[] {1080, 0, 2040, 2133}, home);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(3600, 2400, home, SW, SH, null, new float[4], layout);
        assertEquals("nothing is allowed above", 0, layout.reach[WallCanvas.TOP]);
        assertEquals(SH / 8, layout.reach[WallCanvas.BOTTOM]);
        assertEquals(SW / 2, layout.reach[WallCanvas.RIGHT]);
    }

    @Test
    public void reachBelowIsHeldToTheStandardAndNoneIsGivenAbove() {
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1080, 5000, new int[] {0, 1000, 1080, 3400}, SW, SH, null, new float[4],
            layout);
        assertEquals(0, layout.reach[WallCanvas.TOP]);
        assertEquals(SH / 8, layout.reach[WallCanvas.BOTTOM]);
    }

    @Test
    public void theFrameHoldsTheReachBelowOnlyUnderAStack() {
        WallCanvas.Layout layout = new WallCanvas.Layout();
        layout.reach[WallCanvas.TOP] = 300;
        layout.reach[WallCanvas.RIGHT] = 540;
        layout.reach[WallCanvas.BOTTOM] = 300;
        layout.margin[WallCanvas.TOP] = 36;
        layout.margin[WallCanvas.BOTTOM] = 36;
        int[] extents = new int[4];
        WallCanvas.frameExtentsInto(layout, true, true, extents);
        assertArrayEquals("the reach above is never panned to", new int[] {0, 36, 540, 336},
            extents);
        WallCanvas.frameExtentsInto(layout, true, false, extents);
        assertArrayEquals(new int[] {0, 36, 540, 36}, extents);
        WallCanvas.frameExtentsInto(layout, false, true, extents);
        assertArrayEquals("drift off or landscape: the home view alone", new int[] {0, 0, 0, 0},
            extents);
    }

    @Test
    public void aFramingWithNoRoomBelowIsZoomedInOnceKeepingItsTop() {
        // Framed before the reach: the stored picture is the home view's height.
        int[] home = {0, 0, 1080, 2400};
        int[] fitted = new int[4];
        assertTrue(WallCanvas.refitVerticalReachInto(1620, 2400, home, fitted));
        assertArrayEquals("the top stays, the bottom is cropped by an eighth of the new height",
            new int[] {60, 0, 1020, 2133}, fitted);
        assertEquals("zoom 1/1.125", 2400 / 1.125f,
            fitted[WallCanvas.BOTTOM] - fitted[WallCanvas.TOP], 1f);
        assertEquals("the screen's aspect is kept", 1080f / 2400f,
            (fitted[WallCanvas.RIGHT] - fitted[WallCanvas.LEFT])
                / (float) (fitted[WallCanvas.BOTTOM] - fitted[WallCanvas.TOP]), 1e-3f);
        int[] again = new int[4];
        assertTrue("a second pass changes nothing",
            !WallCanvas.refitVerticalReachInto(1620, 2400, fitted, again));
        assertArrayEquals(fitted, again);
        WallCanvas.Layout layout = new WallCanvas.Layout();
        WallCanvas.layout(1620, 2400, fitted, SW, SH, null, new float[4], layout);
        assertEquals(0, layout.reach[WallCanvas.TOP]);
        assertEquals(SH / 8, layout.reach[WallCanvas.BOTTOM]);
    }

    @Test
    public void aFramingWithMoreRoomKeepsItsZoom() {
        int[] home = {500, 400, 1040, 1600};
        int[] fitted = new int[4];
        assertTrue(!WallCanvas.refitVerticalReachInto(3000, 3000, home, fitted));
        assertArrayEquals(home, fitted);
    }

    @Test
    public void aTallEnoughPictureIsLeftAlone() {
        int[] fitted = new int[4];
        assertTrue(!WallCanvas.refitVerticalReachInto(1080, 3000, new int[] {0, 0, 1080, 2400},
            fitted));
        assertTrue(WallCanvas.refitVerticalReachInto(3000, 3000, new int[] {0, 500, 1080, 2900},
            fitted));
        assertEquals("the top edge stays where it was", 500, fitted[WallCanvas.TOP]);
    }

    @Test
    public void aWallpaperWithNoRecordStartsFromWhatItsFirstPageShowed() {
        int[] home = new int[4];
        WallCanvas.legacyHomeInto(1620, 2400, SW, SH, new float[4], home);
        assertArrayEquals(new int[] {0, 0, 1080, 2400}, home);
    }

    @Test
    public void theStackPansFromHomeToTheLastWorkspaceWithWindows() {
        assertEquals("Home rests on the home view", 0f, WallCanvas.stackPanPx(0f, 0, 2, 300), 0f);
        assertEquals(150f, WallCanvas.stackPanPx(1f, 0, 2, 300), 1e-4f);
        assertEquals(225f, WallCanvas.stackPanPx(1.5f, 0, 2, 300), 1e-4f);
        assertEquals("the last real Workspace at the reach's end",
            300f, WallCanvas.stackPanPx(2f, 0, 2, 300), 0f);
        assertEquals("the empty Workspace waiting below is out of reach",
            300f, WallCanvas.stackPanPx(3f, 0, 2, 300), 0f);
        assertEquals("no Workspace below the top: still", 0f,
            WallCanvas.stackPanPx(1f, 1, 1, 300), 0f);
        assertEquals("no reach: still", 0f, WallCanvas.stackPanPx(2f, 0, 2, 0), 0f);
        assertEquals("without Home, Workspace 1 is the top", 0f,
            WallCanvas.stackPanPx(1f, 1, 3, 300), 0f);
        assertEquals(300f, WallCanvas.stackPanPx(3f, 1, 3, 300), 0f);
    }

    @Test
    public void aDragAndASettleThroughTheStackReadOnePan() {
        // Both write the stack's one position: a drag's path and a settle's spring through the
        // same positions get the same pan, continuous, and land on the level's own pan.
        float[] drag = {0f, 0.2f, 0.55f, 0.9f, 1.3f};
        float[] settle = {1.3f, 1.12f, 1.03f, 0.995f, 1f};
        for (float p : drag) {
            assertEquals(WallCanvas.anchoredPanPx(p, 3, 0, 0, 300),
                WallCanvas.stackPanPx(p, 0, 2, 300), 0f);
        }
        for (float p : settle) {
            assertEquals(WallCanvas.anchoredPanPx(p, 3, 0, 0, 300),
                WallCanvas.stackPanPx(p, 0, 2, 300), 0f);
        }
        assertEquals(WallCanvas.stackPanPx(1f, 0, 2, 300),
            WallCanvas.stackPanPx(settle[settle.length - 1], 0, 2, 300), 0f);
        float previous = WallCanvas.stackPanPx(0f, 0, 3, 300);
        for (float p = 0.001f; p <= 4f; p += 0.001f) {
            float pan = WallCanvas.stackPanPx(p, 0, 3, 300);
            assertTrue("no jump at " + p, Math.abs(pan - previous) < 1f);
            assertTrue("never back up at " + p, pan >= previous);
            previous = pan;
        }
    }

    // ---- Workspaces beside Home: one row, the existing reach to the right -----------------------

    @Test
    public void besideAtRestOnHomeIsTheRowsOwnPan() {
        // Two Home pages, Workspaces 1 and 2 with windows: a row of four stops.
        assertEquals(0f, WallCanvas.besidePanPx(true, 0f, 2, 0, 0f, 0, 2, 0, 300), 0f);
        assertEquals(100f, WallCanvas.besidePanPx(true, 1f, 2, 0, 0f, 0, 2, 0, 300), 0.01f);
    }

    @Test
    public void besideTheStopsAfterHomeShareTheReachToTheRight() {
        // Home page 2 is the last Home page; Workspace 1 is stop 2 and Workspace 2 the last, stop 3.
        assertEquals(200f, WallCanvas.besidePanPx(true, 1f, 2, 0, 1f, 0, 2, 0, 300), 0.01f);
        assertEquals(300f, WallCanvas.besidePanPx(true, 1f, 2, 0, 2f, 0, 2, 0, 300), 0.01f);
        // No reach beyond the standard one: nothing is added for the Workspaces.
        assertEquals(300f, WallCanvas.besidePanPx(true, 1f, 2, 0, 9f, 0, 2, 0, 300), 0.01f);
    }

    @Test
    public void besideThePanIsContinuousFromAnyHomePageThroughTheStack() {
        for (float row : new float[] {0f, 0.5f, 1f}) {
            float previous = WallCanvas.besidePanPx(true, row, 2, 0, 0f, 0, 3, 0, 300);
            for (float p = 0.001f; p <= 3f; p += 0.001f) {
                float pan = WallCanvas.besidePanPx(true, row, 2, 0, p, 0, 3, 0, 300);
                assertTrue("no jump at " + p + " from " + row, Math.abs(pan - previous) < 1f);
                assertTrue("never back at " + p, pan >= previous - 0.001f);
                previous = pan;
            }
        }
    }

    @Test
    public void besideWithoutHomeTheRowIsTheWorkspacesAlone() {
        assertEquals(0f, WallCanvas.besidePanPx(true, 0f, 0, 0, 1f, 1, 3, 0, 300), 0f);
        assertEquals(300f, WallCanvas.besidePanPx(true, 0f, 0, 0, 3f, 1, 3, 0, 300), 0.01f);
    }

    @Test
    public void besideWithNoWorkspacesWithWindowsAddsNoStops() {
        assertEquals(WallCanvas.panPx(true, 1f, 2, 0, 0, 300),
            WallCanvas.besidePanPx(true, 1f, 2, 0, 0f, 0, 0, 0, 300), 0f);
    }

    @Test
    public void besidePageFractionSpansHomeAndTheWorkspaces() {
        // Two Home pages then Workspaces 1..2: four stops.
        assertEquals(0f, WallCanvas.besidePageFraction(0f, 2, 0f, 0, 2), 0f);
        assertEquals(1f / 3f, WallCanvas.besidePageFraction(1f, 2, 0f, 0, 2), 1e-4f);
        assertEquals(1f, WallCanvas.besidePageFraction(1f, 2, 2f, 0, 2), 1e-4f);
        assertEquals(1, WallCanvas.besideStops(1, 0, 0) - 0);
    }
}
