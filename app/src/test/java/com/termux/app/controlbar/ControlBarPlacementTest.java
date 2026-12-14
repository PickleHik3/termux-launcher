package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where the bar stands above Android's navigation and the keyboard (#424). */
public class ControlBarPlacementTest {

    @Test
    public void withNothingBelowItStandsAboveTheGestureArea() {
        assertEquals(48 + 12, ControlBarPlacement.bottomGapPx(48, 0, 12));
    }

    @Test
    public void aboveThreeButtonNavigationItStandsAboveTheButtons() {
        assertEquals(126 + 12, ControlBarPlacement.bottomGapPx(126, 0, 12));
    }

    @Test
    public void onAStackTallerThanTheNavigationItKeepsOnlyItsGap() {
        // The keyboard's column already reaches over the gesture area.
        assertEquals(12, ControlBarPlacement.bottomGapPx(48, 700, 12));
    }

    @Test
    public void onAStackShorterThanTheNavigationItMakesUpTheRest() {
        assertEquals(12 + 18, ControlBarPlacement.bottomGapPx(48, 30, 12));
    }

    @Test
    public void negativeReadingsCountAsNone() {
        assertEquals(12, ControlBarPlacement.bottomGapPx(-5, -9, 12));
        assertEquals(0, ControlBarPlacement.bottomGapPx(0, 0, -3));
    }

    @Test
    public void aPageUnderTheBarEndsAboveTheBarItStandsOnWithTheKeyboardUp() {
        // Emulator, 12-03 (420 dpi): gesture band 63, gap 21, one-row bar 200, the up keyboard's
        // room 589 above the band. The bar stands on 589 + 63 and its top is 873 up; read on the
        // room alone the page ended at 810, under the bar's foot.
        int nav = 63;
        ControlBarPlacement.BarTop bar = (stack, up) -> ControlBarPlacement.topInsetPx(nav, stack, 21, up ? 200 : 315);
        assertEquals(589 + 63 + 21 + 200, ControlBarPlacement.wallPageInsetPx(589, nav, true, bar));
    }

    @Test
    public void aPageUnderTheBarWithTheKeyboardDownStillEndsOnTheBarsTop() {
        // The stack under the navigation band: the bar stands on the band, as before.
        int nav = 63;
        ControlBarPlacement.BarTop bar = (stack, up) -> ControlBarPlacement.topInsetPx(nav, stack, 21, up ? 200 : 315);
        assertEquals(63 + 21 + 315, ControlBarPlacement.wallPageInsetPx(0, nav, false, bar));
        // A page whose own room reaches past the bar keeps it.
        ControlBarPlacement.BarTop low = (stack, up) -> 100;
        assertEquals(900 + 63, ControlBarPlacement.wallPageInsetPx(900, nav, false, low));
    }

    @Test
    public void theBarsTopIsTheStackItsGapAndItsHeight() {
        assertEquals(48 + 12 + 96, ControlBarPlacement.topInsetPx(48, 0, 12, 96));
        assertEquals(700 + 12 + 96, ControlBarPlacement.topInsetPx(48, 700, 12, 96));
        // The bar's own margin and its top read the same gap.
        assertEquals(30 + ControlBarPlacement.bottomGapPx(48, 30, 12) + 96,
            ControlBarPlacement.topInsetPx(48, 30, 12, 96));
    }

    @Test
    public void aPageUnderTheBarEndsAboveIt() {
        assertEquals(156, ControlBarPlacement.pageInsetPx(48, 156));
        assertEquals(900, ControlBarPlacement.pageInsetPx(900, 156));
        assertEquals(0, ControlBarPlacement.pageInsetPx(-4, -1));
    }

    @Test
    public void theStackDrawnIsItsLayoutLessItsTranslation() {
        assertEquals(700f, ControlBarPlacement.drawnStackPx(700, 0f), 0f);
        // The keyboard laid out but down: the stack is drawn its keys lower.
        assertEquals(60f, ControlBarPlacement.drawnStackPx(700, 640f), 0f);
        // The phone's keyboard lifts it.
        assertEquals(760f, ControlBarPlacement.drawnStackPx(700, -60f), 0f);
        assertEquals(0f, ControlBarPlacement.drawnStackPx(700, 900f), 0f);
    }

    @Test
    public void theSettledBottomIsTheRestsDrawnStackAndItsGap() {
        // Keyboard up: on the stack.
        assertEquals(700 + 12, ControlBarPlacement.settledBottomPx(48, 700, 0f, 12));
        // Keyboard down, laid out: on what is left of the stack, above the gesture area.
        assertEquals(60 + 12, ControlBarPlacement.settledBottomPx(48, 700, 640f, 12));
        assertEquals(48 + 12, ControlBarPlacement.settledBottomPx(48, 700, 700f, 12));
        // The old answer for a stack drawn where it is laid out.
        assertEquals(30 + ControlBarPlacement.bottomGapPx(48, 30, 12),
            ControlBarPlacement.settledBottomPx(48, 30, 0f, 12));
    }

    @Test
    public void atItsRestTheBarIsNotMoved() {
        int settled = ControlBarPlacement.settledBottomPx(48, 700, 640f, 12);
        assertEquals(0f, ControlBarPlacement.rideTyPx(settled, 48, 700, 640f, 12), 0f);
    }

    @Test
    public void asTheKeyboardRisesTheBarRisesWithTheStacksTop() {
        int settled = ControlBarPlacement.settledBottomPx(48, 700, 640f, 12);
        // Half way: the stack's top 320 px higher, so the bar too.
        assertEquals(-320f, ControlBarPlacement.rideTyPx(settled, 48, 700, 320f, 12), 0.001f);
        // Up: the bar stands its gap above the keyboard.
        assertEquals(-640f, ControlBarPlacement.rideTyPx(settled, 48, 700, 0f, 12), 0.001f);
    }

    @Test
    public void belowTheGestureAreaTheBarWaitsAboveIt() {
        // A stack drawn shorter than the navigation: the bar keeps above the gesture area.
        int settled = ControlBarPlacement.settledBottomPx(48, 700, 700f, 12);
        assertEquals(0f, ControlBarPlacement.rideTyPx(settled, 48, 700, 680f, 12), 0.001f);
        assertEquals(-2f, ControlBarPlacement.rideTyPx(settled, 48, 700, 650f, 12), 0.001f);
    }

    @Test
    public void theCameraIsKeptClearAutomaticallyOrByTheCustomRoom() {
        assertEquals(80 + 8, ControlBarPlacement.cutoutClearPx(false, false, 80, 8));
        assertEquals(0, ControlBarPlacement.cutoutClearPx(false, false, 0, 8));
        assertEquals(8, ControlBarPlacement.cutoutClearPx(false, true, 0, 8));
        assertEquals(80 + 8, ControlBarPlacement.cutoutClearPx(false, true, 80, 8));
        assertEquals(0, ControlBarPlacement.cutoutClearPx(true, true, 80, 8));
    }

    @Test
    public void theRailKeepsClearOfTheCameraAndTheButtonsWhereTheHostDoesNot() {
        // Nothing on that edge: its own air.
        assertEquals(12, ControlBarPlacement.railEdgeMarginPx(12, 0, 0, 0));
        // The camera on that edge, the host reaching the screen's edge.
        assertEquals(12 + 88, ControlBarPlacement.railEdgeMarginPx(12, 0, 88, 0));
        // The host already stands clear of part of it.
        assertEquals(12 + 28, ControlBarPlacement.railEdgeMarginPx(12, 0, 88, 60));
        assertEquals(12, ControlBarPlacement.railEdgeMarginPx(12, 0, 88, 100));
        // Three-button navigation on that edge, wider than the camera's keep-out.
        assertEquals(12 + 126, ControlBarPlacement.railEdgeMarginPx(12, 126, 88, 0));
    }

    /** Decided 2026-11-28: edit mode's lift moves the Workspaces' end with the bar; a rail or full screen keeps its own. */
    @Test
    public void theWorkspacesEndAboveTheLiftedBar() {
        assertEquals(0, ControlBarPlacement.workspacesBottomPx(false, 0, 0));
        assertEquals(140, ControlBarPlacement.workspacesBottomPx(false, 0, 140));
        assertEquals(0, ControlBarPlacement.workspacesBottomPx(false, 0, -5));
        assertEquals("standing on the stack: its settled bottom", 60,
            ControlBarPlacement.workspacesBottomPx(true, 60, 140));
    }

    @Test
    public void thicknessDependsOnThePlaceOnlyInTwoRows() {
        ControlBarPlacement.Place home = ControlBarPlacement.Place.HOME;
        ControlBarPlacement.Place workspace = ControlBarPlacement.Place.WORKSPACE;
        assertEquals(108f, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, home), 0f);
        assertEquals(104f, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, workspace), 0f);
        for (ControlBarPlacement.Place place : ControlBarPlacement.Place.values()) {
            assertEquals(52f, ControlBarPlacement.thicknessDp(ControlBarForm.ONE_ROW, place), 0f);
            assertEquals(52f, ControlBarPlacement.thicknessDp(ControlBarForm.RAIL, place), 0f);
        }
    }

    /** The view lays its rows from the row heights; they must sum to the size the layout asks for. */
    @Test
    public void theRowsAndPaddingSumToTheTwoRowThickness() {
        for (ControlBarPlacement.Place place : ControlBarPlacement.Place.values()) {
            assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, place),
                2 * ControlBarPlacement.PAD_DP + ControlBarPlacement.topRowDp(place)
                    + ControlBarPlacement.bottomRowDp(place), 0f);
        }
        assertEquals(32f, ControlBarPlacement.topRowDp(ControlBarPlacement.Place.HOME), 0f);
        assertEquals(44f, ControlBarPlacement.topRowDp(ControlBarPlacement.Place.WORKSPACE), 0f);
        assertEquals(108f, ControlBarPlacement.HOME_HEIGHT_DP, 0f);
        assertEquals(104f, ControlBarPlacement.WORKSPACE_HEIGHT_DP, 0f);
    }

    @Test
    public void aPartKeepsTheCardsPaddingPlusItsAirInTheRow() {
        // A 40 dp tool in the 44 dp row: 6 dp, the side pad. A 32 dp pill: 10 dp.
        assertEquals(6f, ControlBarPlacement.edgeGapPx(4f, 44f, 40f), 1e-4f);
        assertEquals(10f, ControlBarPlacement.edgeGapPx(4f, 44f, 32f), 1e-4f);
        // A Workspace's 48 dp capsule in its 52 dp row: 6 dp.
        assertEquals(6f, ControlBarPlacement.edgeGapPx(4f, 52f, 48f), 1e-4f);
        assertEquals(4f, ControlBarPlacement.edgeGapPx(4f, 40f, 48f), 1e-4f);
    }

    @Test
    public void theLayoutsThicknessIsTheRoomWhateverTheForm() {
        for (ControlBarPlacement.Place place : ControlBarPlacement.Place.values()) {
            for (ControlBarForm form : ControlBarForm.values()) {
                // A layout on its grid is as thick as it says, a rail's width included; none is no room.
                assertEquals(96f, ControlBarPlacement.thicknessDp(form, place, false, true, 96f), 0f);
                assertEquals(0f, ControlBarPlacement.thicknessDp(form, place, true, true, 0f), 0f);
                // No layout to ask: the form's own number.
                assertEquals(ControlBarPlacement.thicknessDp(form, place, true, true),
                    ControlBarPlacement.thicknessDp(form, place, true, true, Float.NaN), 0f);
            }
        }
    }

    @Test
    public void dockedFormRunsTheBarFlushWhateverMarginSays() {
        assertEquals(0, ControlBarPlacement.barMarginDp(true, 12));
        assertEquals(ControlBarPlacement.FlushEdge.BOTTOM,
            ControlBarPlacement.FlushEdge.ofDock(true, false, ControlBarPlacement.RailSide.RIGHT));
    }

    @Test
    public void onlyDockedIsFlushOnTheEdgeTheBarStandsOn() {
        assertEquals(ControlBarPlacement.FlushEdge.NONE,
            ControlBarPlacement.FlushEdge.ofDock(false, false, ControlBarPlacement.RailSide.RIGHT));
        assertEquals(ControlBarPlacement.FlushEdge.NONE,
            ControlBarPlacement.FlushEdge.ofDock(false, true, ControlBarPlacement.RailSide.LEFT));
        assertEquals(ControlBarPlacement.FlushEdge.LEFT,
            ControlBarPlacement.FlushEdge.ofDock(true, true, ControlBarPlacement.RailSide.LEFT));
        assertEquals(ControlBarPlacement.FlushEdge.RIGHT,
            ControlBarPlacement.FlushEdge.ofDock(true, true, ControlBarPlacement.RailSide.RIGHT));
        assertEquals(ControlBarPlacement.FlushEdge.TOP, ControlBarPlacement.FlushEdge.ofTopBar(true));
        assertEquals(ControlBarPlacement.FlushEdge.NONE, ControlBarPlacement.FlushEdge.ofTopBar(false));
    }

    @Test
    public void aFlushEdgeSquaresOnlyItsOwnCorners() {
        float[] radii = new float[8];
        java.util.Arrays.fill(radii, 9f);
        ControlBarPlacement.FlushEdge.LEFT.squareIn(radii);
        assertArrayEquals(new float[] {0f, 0f, 9f, 9f, 9f, 9f, 0f, 0f}, radii, 0f);
        java.util.Arrays.fill(radii, 9f);
        ControlBarPlacement.FlushEdge.RIGHT.squareIn(radii);
        assertArrayEquals(new float[] {9f, 9f, 0f, 0f, 0f, 0f, 9f, 9f}, radii, 0f);
        java.util.Arrays.fill(radii, 9f);
        ControlBarPlacement.FlushEdge.TOP.squareIn(radii);
        assertArrayEquals(new float[] {0f, 0f, 0f, 0f, 9f, 9f, 9f, 9f}, radii, 0f);
        java.util.Arrays.fill(radii, 9f);
        ControlBarPlacement.FlushEdge.BOTTOM.squareIn(radii);
        assertArrayEquals(new float[] {9f, 9f, 9f, 9f, 0f, 0f, 0f, 0f}, radii, 0f);
    }

    @Test
    public void everyPieceWearsTheCardsCornerLessTheInsideAir() {
        float density = 2f;
        // 24 dp card: 20 dp pieces, at most half a piece's height, at least 4 dp.
        assertEquals(40f, ControlBarPlacement.pieceCornerPx(48f, 200f, density), 1e-3f);
        assertEquals(16f, ControlBarPlacement.pieceCornerPx(48f, 32f, density), 1e-3f);
        assertEquals(8f, ControlBarPlacement.pieceCornerPx(4f, 200f, density), 1e-3f);
    }

    @Test
    public void floatingFormKeepsMarginsAir() {
        assertEquals(12, ControlBarPlacement.barMarginDp(false, 12));
        assertEquals("Margin 0 touches the edges but is not flush", 0, ControlBarPlacement.barMarginDp(false, 0));
    }

    /** What a DOCK_FORM write changes: the bar's resolved margin, so its layout moves. */
    @Test
    public void formSwitchRelaysOutTheBar() {
        int margin = 12;
        assertEquals(0, ControlBarPlacement.barMarginDp(true, margin));
        assertEquals(margin, ControlBarPlacement.barMarginDp(false, margin));
    }

    /** A Docked Dock's card reaches the screen's edge under the pill, and gives the strip up to the keyboard. */
    @Test
    public void aDockedDocksCardRunsOnUnderTheNavigationUntilTheKeyboardFillsIt() {
        ControlBarPlacement.FlushEdge bottom = ControlBarPlacement.FlushEdge.BOTTOM;
        int nav = 63;
        // At rest, keyboard down: from the bar's bottom on the navigation to the screen's edge.
        float rest = ControlBarPlacement.bottomAbovePx(nav, 0f, 0);
        assertEquals(nav, ControlBarPlacement.footPx(bottom, false, rest, 0f));
        // The keyboard rising into the strip: only what it has not reached yet.
        float rising = ControlBarPlacement.bottomAbovePx(nav, 40f, 0);
        assertEquals(nav - 40, ControlBarPlacement.footPx(bottom, false, rising, 40f));
        // The bar riding the keyboard: nothing.
        float up = ControlBarPlacement.bottomAbovePx(nav, 300f, 0);
        assertEquals(0, ControlBarPlacement.footPx(bottom, false, up, 300f));
    }

    /**
     * As the sheet behind the keyboard the card reaches the screen's edge on every frame of a fall
     * or a rise, wherever the bar rides and whatever of the keyboard is still drawn, and over the
     * peek card too: the strip under the pill never empties (pong, 2026-12-13: wallpaper for about
     * 165 ms as the keyboard fell, the keyboard's own foot cut away with its keys).
     */
    @Test
    public void asTheSheetTheCardReachesTheEdgeOnEveryFrameOfAFall() {
        ControlBarPlacement.FlushEdge bottom = ControlBarPlacement.FlushEdge.BOTTOM;
        int nav = 63;
        // The keyboard-up rest, a frame mid-fall with 99 px of it drawn, and the rest down.
        for (float stack : new float[] {694f, 153f, 63f, 0f}) {
            float bar = ControlBarPlacement.bottomAbovePx(nav, stack, 0);
            assertEquals("stack " + stack, Math.round(bar),
                ControlBarPlacement.footPx(bottom, false, true, bar, stack));
            assertEquals("over the peek card, stack " + stack, Math.round(bar),
                ControlBarPlacement.footPx(bottom, true, true, bar, stack));
        }
        // Off the bottom edge there is no sheet to run on.
        assertEquals(0, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.LEFT, false, true,
            300f, 0f));
        assertEquals(0, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.NONE, false, true,
            300f, 0f));
    }

    @Test
    public void onlyADockedRowOverNothingButTheNavigationRunsOn() {
        float rest = ControlBarPlacement.bottomAbovePx(63, 0f, 0);
        // The keyboard's peek card runs under the navigation itself.
        assertEquals(0, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.BOTTOM, true, rest, 0f));
        // Floating, and a rail on its side.
        assertEquals(0, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.NONE, false, rest, 0f));
        assertEquals(0, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.LEFT, false, rest, 0f));
    }

    /**
     * A Docked keyboard laid out down wears the band under the pill and is cut with it: the stack
     * counts that band though it draws nothing there (pong 2026-12-13: the Dock's card stopped at
     * the navigation's top, wallpaper under the pill).
     */
    @Test
    public void aKeyboardCutAwayWholeShowsNothingUnderTheBar() {
        int nav = 63;
        float laidOut = nav; // the keyboard's foot, its keys slid away
        // Cut whole: its drawn bottom at its top.
        float shown = ControlBarPlacement.stackShownPx(laidOut, 400, 400);
        assertEquals(0f, shown, 0f);
        float bar = ControlBarPlacement.bottomAbovePx(nav, laidOut, 0);
        assertEquals(nav, ControlBarPlacement.footPx(ControlBarPlacement.FlushEdge.BOTTOM, false, bar, shown));
        // Rising, partly cut: it shows, and the bar stands on it.
        assertEquals(200f, ControlBarPlacement.stackShownPx(200f, 300, 420), 0f);
        // Unknown: all of the stack counts.
        assertEquals(200f, ControlBarPlacement.stackShownPx(200f, -1, -1), 0f);
    }
}
