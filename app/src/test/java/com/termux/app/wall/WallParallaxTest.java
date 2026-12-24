package com.termux.app.wall;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Where the wallpaper sits under the wall. The spare width is spread over the whole row — Home
 * pages, then windows, then the Display page — the pan follows the row's live position
 * continuously, through the seam between Home and the Terminal as through any other step, and a
 * picture that is only one screen wide never moves at all.
 */
public class WallParallaxTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2412;
    /** Half a screen: what a 1.5x picker crop leaves beyond one screen. */
    private static final int SPARE = 540;
    private static final float EPS = 0.01f;

    // ---- span: which pictures pan ---------------------------------------------------------

    @Test
    public void aWidePictureSpansItsWholeWidthAtScreenHeight() {
        assertEquals(1620, WallParallax.spanPx(1620, HEIGHT, WIDTH, HEIGHT));
        // The same picture stored smaller still spans by its aspect, not its pixels.
        assertEquals(1620, WallParallax.spanPx(810, 1206, WIDTH, HEIGHT));
    }

    @Test
    public void aLegacyOneScreenPictureSpansOneScreenAndSoNeverPans() {
        assertEquals(WIDTH, WallParallax.spanPx(1080, 2412, WIDTH, HEIGHT));
        // A few pixels either side, from an aspect measured against a different decor, is no pan.
        assertEquals(WIDTH, WallParallax.spanPx(1100, 2412, WIDTH, HEIGHT));
        assertEquals(WIDTH, WallParallax.spanPx(1060, 2412, WIDTH, HEIGHT));
        assertEquals(0f, WallParallax.offsetPx(2.5f, 5,
            WallParallax.spanPx(1080, 2412, WIDTH, HEIGHT) - WIDTH), 0f);
    }

    @Test
    public void nothingWiderThanThePickerCropIsEverSpanned() {
        assertEquals(1620, WallParallax.spanPx(4000, 2412, WIDTH, HEIGHT));
    }

    @Test
    public void anUnreadablePictureSpansOneScreen() {
        assertEquals(WIDTH, WallParallax.spanPx(0, 0, WIDTH, HEIGHT));
    }

    // ---- the row ------------------------------------------------------------------------------

    // ---- rest positions: the whole spare over the row --------------------------------------------

    @Test
    public void aOnePageRowNeverPans() {
        assertEquals(0f, WallParallax.offsetPx(0f, 1, SPARE), 0f);
        assertEquals(0f, WallParallax.offsetPx(0.4f, 1, SPARE), 0f);
    }

    @Test
    public void aFivePageRowRestsAtAnEvenQuarterOfTheSparePerPage() {
        assertEquals(0f, WallParallax.offsetPx(0f, 5, SPARE), EPS);
        assertEquals(135f, WallParallax.offsetPx(1f, 5, SPARE), EPS);
        assertEquals(270f, WallParallax.offsetPx(2f, 5, SPARE), EPS);
        assertEquals(405f, WallParallax.offsetPx(3f, 5, SPARE), EPS);
        assertEquals(SPARE, WallParallax.offsetPx(4f, 5, SPARE), EPS);
        // Mid-drag between the second and third page.
        assertEquals(135f + 0.3f * 135f, WallParallax.offsetPx(1.3f, 5, SPARE), EPS);
    }

    @Test
    public void theRowsEndsHoldThePictureAtItsEdges() {
        assertEquals(0f, WallParallax.offsetPx(-0.4f, 5, SPARE), EPS);
        assertEquals(SPARE, WallParallax.offsetPx(4.3f, 5, SPARE), EPS);
    }

    @Test
    public void noSpareMeansNoMotionWhereverTheRowIs() {
        assertEquals(0f, WallParallax.offsetPx(3.7f, 6, 0), 0f);
    }

    // ---- motion ---------------------------------------------------------------------------

    @Test
    public void aWallSlideRunsFromTheCurrentPageToTheIncomingOne() {
        assertEquals(2f, WallParallax.slidePosition(2f, 1f, 0f, WIDTH), EPS);
        assertEquals(1.5f, WallParallax.slidePosition(2f, 1f, 540f, WIDTH), EPS);
        assertEquals(2.4f, WallParallax.slidePosition(2f, 3f, -432f, WIDTH), EPS);
        // Never past the incoming page, however far the offset reads.
        assertEquals(1f, WallParallax.slidePosition(2f, 1f, 2000f, WIDTH), EPS);
    }

    @Test
    public void anOverDragAtTheRowsEndHoldsStill() {
        // Nothing beyond Home page 1: the incoming page is the current one, so nothing moves.
        assertEquals(0f, WallParallax.slidePosition(0f, 0f, 300f, WIDTH), EPS);
    }

    @Test
    public void anUnmeasuredWallRestsAtTheCurrentPage() {
        assertEquals(3f, WallParallax.slidePosition(3f, 2f, 100f, 0), EPS);
    }

    @Test
    public void aHomePageSwipeIsContinuousThroughItsCommit() {
        // Home page 1 dragged 0.3 widths to the left: Home page 2 is coming in from the right.
        float dragging = WallParallax.innerPosition(0, -0.3f);
        assertEquals(0.3f, dragging, EPS);
        // The swipe commits: page 2 is in front and enters from 0.7 widths to the right.
        float entering = WallParallax.innerPosition(1, 0.7f);
        assertEquals(dragging, entering, EPS);
        assertEquals(1f, WallParallax.innerPosition(1, 0f), EPS);
        // Dragging back towards page 1 from page 2.
        assertEquals(0.75f, WallParallax.innerPosition(1, 0.25f), EPS);
    }

    // ---- Edit pages' hold: the wallpaper settles once when it lets go ---------------------

    @Test
    public void aHoldSettlesOverTheDistanceTheWallWouldHaveSlid() {
        // Five pages: 540 px of spare over 4 steps is 135 px a page, so 270 px is two pages.
        assertEquals(2f * WIDTH, WallParallax.settleTravelPx(270f, 5, SPARE, WIDTH), EPS);
        assertEquals(-1f * WIDTH, WallParallax.settleTravelPx(-135f, 5, SPARE, WIDTH), EPS);
    }

    @Test
    public void nothingSettlesWhereNothingPans() {
        assertEquals(0f, WallParallax.settleTravelPx(270f, 5, 0, WIDTH), EPS);
        assertEquals(0f, WallParallax.settleTravelPx(270f, 1, SPARE, WIDTH), EPS);
        assertEquals(0f, WallParallax.settleTravelPx(270f, 5, SPARE, 0), EPS);
    }

    @Test
    public void aSettleRunsFromTheHeldOffsetToTheLiveOne() {
        // Held at 405, the page in view asks for 135: the gap is 270.
        assertEquals(405f, WallParallax.settlingOffsetPx(135f, 270f, 1f, SPARE), EPS);
        assertEquals(270f, WallParallax.settlingOffsetPx(135f, 270f, 0.5f, SPARE), EPS);
        assertEquals(135f, WallParallax.settlingOffsetPx(135f, 270f, 0f, SPARE), EPS);
    }

    @Test
    public void aSettleFollowsTheWallWhenItMovesMidway() {
        // The wall moved on to 270 while half the gap was left: the wallpaper rides on from there.
        assertEquals(405f, WallParallax.settlingOffsetPx(270f, 270f, 0.5f, SPARE), EPS);
    }

    @Test
    public void pageFractionRunsZeroToOneAcrossTheRow() {
        assertEquals(0f, WallParallax.pageFraction(0f, 5), EPS);
        assertEquals(0.25f, WallParallax.pageFraction(1f, 5), EPS);
        assertEquals(0.375f, WallParallax.pageFraction(1.5f, 5), EPS);
        assertEquals(1f, WallParallax.pageFraction(4f, 5), EPS);
    }

    @Test
    public void pageFractionIsZeroForOnePageAndClampedPastTheEnds() {
        assertEquals(0f, WallParallax.pageFraction(0.7f, 1), EPS);
        assertEquals(0f, WallParallax.pageFraction(2f, 0), EPS);
        assertEquals(0f, WallParallax.pageFraction(-1f, 3), EPS);
        assertEquals(1f, WallParallax.pageFraction(9f, 3), EPS);
    }

    @Test
    public void aSettleStaysInsideThePicture() {
        assertEquals(SPARE, WallParallax.settlingOffsetPx(500f, 270f, 1f, SPARE), EPS);
        assertEquals(0f, WallParallax.settlingOffsetPx(10f, -270f, 1f, SPARE), EPS);
        assertEquals(0f, WallParallax.settlingOffsetPx(135f, 270f, 1f, 0), EPS);
    }
}
