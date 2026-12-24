package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import com.termux.app.page.PageKind;

/**
 * The wall's geometry and page set. A missing page is skipped rather than left as a dead swipe,
 * and the outer edges resist instead of sliding the wall off itself.
 */
public class PaneWallPolicyTest {

    private static final int WIDTH = 1080;
    private static final float EPS = 0.01f;

    private static List<PageKind> all() {
        return PaneWallPolicy.availablePages(false, true, true);
    }

    @Test
    public void everyPageIsThereWhenTheInstallHasAllOfThem() {
        assertEquals(List.of(PageKind.HOME, PageKind.TERMINAL, PageKind.DISPLAY),
            all());
    }

    @Test
    public void terminalOnlyInstallsHaveNoWidgetsPage() {
        assertEquals(List.of(PageKind.TERMINAL),
            PaneWallPolicy.availablePages(true, true, false));
    }

    @Test
    public void widgetsOffLeavesTheDisplayPageReachable() {
        assertEquals(List.of(PageKind.TERMINAL, PageKind.DISPLAY),
            PaneWallPolicy.availablePages(false, false, true));
    }

    /**
     * The row is Home, then the Terminal while its row has a window — the display window counts
     * as one (ADR 0008, amended 2026-10-19). There is no Display page any more.
     */
    @Test
    public void theRowIsHomeThenTheTerminalAndNeverADisplayPage() {
        assertEquals(List.of(PageKind.HOME, PageKind.TERMINAL),
            PaneWallPolicy.rowPages(true));
        // No window: the Terminal is not on the row; Home always is.
        assertEquals(List.of(PageKind.HOME), PaneWallPolicy.rowPages(false));
        assertFalse(PaneWallPolicy.rowPages(true).contains(PageKind.DISPLAY));
        assertEquals("the home press lands on Home", PageKind.HOME,
            PaneWallPolicy.homePage());
    }

    @Test
    public void theSeamFromHomeStopsWithoutAWindow() {
        assertTrue(PaneWallPolicy.hasNeighbour(PaneWallPolicy.rowPages(true),
            PageKind.HOME, 1));
        assertFalse(PaneWallPolicy.hasNeighbour(PaneWallPolicy.rowPages(false),
            PageKind.HOME, 1));
        assertFalse("nothing before Home page 1", PaneWallPolicy.hasNeighbour(
            PaneWallPolicy.rowPages(true), PageKind.HOME, -1));
    }

    @Test
    public void neighboursAreComputedOverTheAvailablePagesOnly() {
        List<PageKind> twoPages = PaneWallPolicy.availablePages(false, false, true);
        // With no Widgets page, a left swipe from the terminal has nowhere to go...
        assertEquals(PageKind.TERMINAL,
            PaneWallPolicy.neighbour(twoPages, PageKind.TERMINAL, -1));
        assertFalse(PaneWallPolicy.hasNeighbour(twoPages, PageKind.TERMINAL, -1));
        // ...while a right swipe still reaches the Display page.
        assertEquals(PageKind.DISPLAY,
            PaneWallPolicy.neighbour(twoPages, PageKind.TERMINAL, 1));
        assertTrue(PaneWallPolicy.hasNeighbour(twoPages, PageKind.TERMINAL, 1));
    }

    @Test
    public void theRowIsALineThatNeverWraps() {
        assertFalse(PaneWallPolicy.isRing(all()));
        assertEquals(PageKind.HOME, PaneWallPolicy.neighbour(all(), PageKind.HOME, -1));
        assertEquals(PageKind.DISPLAY, PaneWallPolicy.neighbour(all(), PageKind.DISPLAY, 1));
        assertFalse(PaneWallPolicy.hasNeighbour(all(), PageKind.HOME, -1));
        assertFalse(PaneWallPolicy.hasNeighbour(all(), PageKind.DISPLAY, 1));
        assertEquals(PageKind.DISPLAY, PaneWallPolicy.neighbour(all(), PageKind.TERMINAL, 2));
    }

    @Test
    public void theTilesAreTheNeighboursLeftFirst() {
        assertEquals(java.util.Arrays.asList(PageKind.HOME, PageKind.DISPLAY),
            PaneWallPolicy.tiles(all(), PageKind.TERMINAL));
        assertEquals(java.util.Arrays.asList(PageKind.TERMINAL, PageKind.DISPLAY),
            PaneWallPolicy.tiles(all(), PageKind.HOME));
        assertEquals(java.util.Arrays.asList(PageKind.HOME, PageKind.TERMINAL),
            PaneWallPolicy.tiles(all(), PageKind.DISPLAY));
        // Two places: the one other page, and the side it is on is its relative position.
        List<PageKind> twoPages = PaneWallPolicy.availablePages(false, true, false);
        assertEquals(java.util.Collections.singletonList(PageKind.HOME),
            PaneWallPolicy.tiles(twoPages, PageKind.TERMINAL));
        assertEquals(java.util.Collections.singletonList(PageKind.TERMINAL),
            PaneWallPolicy.tiles(twoPages, PageKind.HOME));
    }

    @Test
    public void noDragEverExposesMoreThanOnePage() {
        assertEquals(-WIDTH, PaneWallPolicy.offsetForDrag(-4000f, WIDTH, true, true), EPS);
    }

    /** A phone's density, so the flick thresholds below are the dp figures at 3x. */
    private static final float DENSITY = 3f;
    /** One over the flick's speed, in px/s. */
    private static final float FLICK = PaneWallPolicy.DRAG_COMMIT_VELOCITY_DP_PER_SEC * DENSITY + 1f;
    /** One over the least distance a flick must have moved the wall, in px. */
    private static final float FLICK_DISTANCE =
        PaneWallPolicy.DRAG_COMMIT_FLING_MIN_DISTANCE_DP * DENSITY + 1f;

    @Test
    public void aShortDragSpringsBack() {
        assertEquals(0, PaneWallPolicy.settle(-200f, 0f, WIDTH, DENSITY, true, true));
    }

    @Test
    public void aDragPastTheCommitFractionChangesPage() {
        float past = -WIDTH * PaneWallPolicy.DRAG_COMMIT_FRACTION - 1f;
        assertEquals(1, PaneWallPolicy.settle(past, 0f, WIDTH, DENSITY, true, true));
        assertEquals(-1, PaneWallPolicy.settle(-past, 0f, WIDTH, DENSITY, true, true));
    }

    /**
     * A quick flick pages short of the commit distance. The speed that counts is the pager's
     * usual, in dp, not a share of the width: at two widths a second a 250 ms flick on a phone
     * sprang back and only a long drag paged (pong, 2026-09-28).
     */
    @Test
    public void aQuickFlickPagesShortOfTheCommitDistance() {
        assertEquals(1, PaneWallPolicy.settle(-FLICK_DISTANCE, -FLICK, WIDTH, DENSITY, true, true));
        assertEquals(-1, PaneWallPolicy.settle(FLICK_DISTANCE, FLICK, WIDTH, DENSITY, true, true));
        // Two widths a second is far more than a flick needs.
        assertEquals(1, PaneWallPolicy.settle(-FLICK_DISTANCE, -2f * WIDTH, WIDTH, DENSITY,
            true, true));
        // Under the speed, the distance alone decides.
        assertEquals(0, PaneWallPolicy.settle(-FLICK_DISTANCE, -FLICK + 2f, WIDTH, DENSITY,
            true, true));
    }

    @Test
    public void aTwitchOfAHeldFingerIsNotAFlick() {
        // Fast, but the wall has barely moved: a held finger's release jitter.
        float twitch = PaneWallPolicy.DRAG_COMMIT_FLING_MIN_DISTANCE_DP * DENSITY - 1f;
        assertEquals(0, PaneWallPolicy.settle(-twitch, -FLICK, WIDTH, DENSITY, true, true));
        assertEquals(0, PaneWallPolicy.settle(0f, -10_000f, WIDTH, DENSITY, true, true));
    }

    @Test
    public void aReversalPastAThirdGoesHome() {
        // Dragged well past the commit distance to the right, then flicked back left: the page it
        // started on, not the one beyond (it used to fly on to the right, #152).
        assertEquals(0, PaneWallPolicy.settle(WIDTH * 0.5f, -FLICK, WIDTH, DENSITY, true, true));
        // Short of a third, the flick back decides on its own.
        assertEquals(1, PaneWallPolicy.settle(WIDTH * 0.3f, -FLICK, WIDTH, DENSITY, true, true));
    }

    @Test
    public void aCommitTowardsAMissingPageStaysPut() {
        float past = -WIDTH * PaneWallPolicy.DRAG_COMMIT_FRACTION - 1f;
        assertEquals(0, PaneWallPolicy.settle(past, 0f, WIDTH, DENSITY, true, false));
        assertEquals(0, PaneWallPolicy.settle(past, -FLICK, WIDTH, DENSITY, true, false));
    }

    @Test
    public void aZeroWidthWallNeverCommits() {
        assertEquals(0, PaneWallPolicy.settle(-500f, -5000f, 0, DENSITY, true, true));
        assertEquals(0f, PaneWallPolicy.offsetForDrag(-500f, 0, true, true), EPS);
    }

    /**
     * The terminal's own frame line is chrome over the wall, not a rim the page carries, so it
     * is faded by the page's own position: like a rim over the first stretch of the page's
     * departure, then gone, rather than rising again for the page arriving in its place.
     */
    @Test
    public void aPagesOwnFrameFadesAsThePageLeavesAndStaysGoneOnceItIsAway() {
        assertEquals(1f, PaneWallPolicy.pageOutlineAlpha(0f, WIDTH), EPS);
        float fade = WIDTH * PaneWallPolicy.OUTLINE_FADE_FRACTION;
        assertEquals(0.5f, PaneWallPolicy.pageOutlineAlpha(-fade / 2f, WIDTH), EPS);
        assertEquals(0.5f, PaneWallPolicy.pageOutlineAlpha(fade / 2f, WIDTH), EPS);
        assertEquals(0f, PaneWallPolicy.pageOutlineAlpha(-fade, WIDTH), EPS);
        // Where a rim's curve turns back up for the arriving page, this one stays down.
        assertEquals(0f, PaneWallPolicy.pageOutlineAlpha(-WIDTH * 0.95f, WIDTH), EPS);
        assertEquals(0f, PaneWallPolicy.pageOutlineAlpha(WIDTH, WIDTH), EPS);
        assertEquals(1f, PaneWallPolicy.pageOutlineAlpha(0f, 0), EPS);
    }

    @Test
    public void thePagesOutlinesFadeOutOverTheFirstStretchAndBackInOverTheLast() {
        float fade = PaneWallPolicy.OUTLINE_FADE_FRACTION;
        // At rest, and at the other rest a tap starts from, every outline shows.
        assertEquals(1f, PaneWallPolicy.outlineAlpha(0f, WIDTH), EPS);
        assertEquals(1f, PaneWallPolicy.outlineAlpha(WIDTH, WIDTH), EPS);
        assertEquals(1f, PaneWallPolicy.outlineAlpha(-WIDTH, WIDTH), EPS);
        // Half way through the fade, half the outline; past it, none, for the whole middle.
        assertEquals(0.5f, PaneWallPolicy.outlineAlpha(WIDTH * fade / 2f, WIDTH), EPS);
        assertEquals(0.5f, PaneWallPolicy.outlineAlpha(-WIDTH * (1f - fade / 2f), WIDTH), EPS);
        assertEquals(0f, PaneWallPolicy.outlineAlpha(WIDTH * fade, WIDTH), EPS);
        assertEquals(0f, PaneWallPolicy.outlineAlpha(WIDTH * 0.5f, WIDTH), EPS);
        assertEquals(0f, PaneWallPolicy.outlineAlpha(-WIDTH * 0.7f, WIDTH), EPS);
        // The commit at release moves the offset by a width and the number not at all.
        assertEquals(PaneWallPolicy.outlineAlpha(WIDTH * 0.95f, WIDTH),
            PaneWallPolicy.outlineAlpha(WIDTH * 0.95f - WIDTH, WIDTH), EPS);
        // Before the first layout there is nothing to fade.
        assertEquals(1f, PaneWallPolicy.outlineAlpha(300f, 0), EPS);
    }

    @Test
    public void onlyAWallShowingTwoPlacesFadesTheOutlines() {
        List<PageKind> ring = all();
        assertTrue(PaneWallPolicy.blendsPlaces(ring, PageKind.TERMINAL, 200f));
        assertTrue(PaneWallPolicy.blendsPlaces(ring, PageKind.TERMINAL, -200f));
        // After the commit toward Home the page the wall left is Home's neighbour on the right.
        assertTrue(PaneWallPolicy.blendsPlaces(ring, PageKind.HOME, -800f));
        assertFalse(PaneWallPolicy.blendsPlaces(ring, PageKind.TERMINAL, 0f));
        // A two-page line has an outer edge: pressed into it, the page is alone on screen.
        List<PageKind> line = PaneWallPolicy.availablePages(false, false, true);
        assertFalse(PaneWallPolicy.blendsPlaces(line, PageKind.TERMINAL, 200f));
        assertTrue(PaneWallPolicy.blendsPlaces(line, PageKind.TERMINAL, -200f));
        assertFalse(PaneWallPolicy.blendsPlaces(line, PageKind.DISPLAY, -200f));
    }

    @Test
    public void theSettleCarriesOnFromTheWallsOwnSpeed() {
        // Toward a page that exists, the wall moves with the finger, and so does its settle.
        assertEquals(-1800f, PaneWallPolicy.wallVelocity(-300f, -1800f, true, true), EPS);
        assertEquals(900f, PaneWallPolicy.wallVelocity(300f, 900f, true, true), EPS);
        // Into a line's outer edge the wall only took the resisted share of the finger's travel,
        // and only that share of its speed.
        assertEquals(900f * PaneWallPolicy.EDGE_RESISTANCE,
            PaneWallPolicy.wallVelocity(200f, 900f, false, true), EPS);
        assertEquals(-900f * PaneWallPolicy.EDGE_RESISTANCE,
            PaneWallPolicy.wallVelocity(-200f, -900f, true, false), EPS);
        // At rest, or with nothing to read, the finger's own speed or none.
        assertEquals(500f, PaneWallPolicy.wallVelocity(0f, 500f, false, false), EPS);
        assertEquals(0f, PaneWallPolicy.wallVelocity(-200f, Float.NaN, true, true), EPS);
    }

    @Test
    public void aHomePageStandsAtTheWallsEdgeAndItsRimIsTheWholeMargin() {
        int margin = 48;
        assertEquals("a window keeps its whole margin", margin,
            PaneWallPolicy.pageInsetPx(PageKind.TERMINAL, margin, true, 1f));
        assertEquals("so does a view that is no page", margin,
            PaneWallPolicy.pageInsetPx(null, margin, true, 1f));
        // The air from the screen's edge to Home's first cell is the grid's rim, Home's Margin.
        assertEquals("a Home page has no frame", 0,
            PaneWallPolicy.pageInsetPx(PageKind.HOME, margin, true, 1f));
        assertEquals(0, PaneWallPolicy.pageInsetPx(PageKind.HOME, margin, false, 1f));
    }

    @Test
    public void theWallRestsOnHomePageOneOnlyOnHomeStillAtIndexZero() {
        assertTrue(PaneWallPolicy.restsOnHomePageOne(PageKind.HOME, false, 0));
        assertFalse("Home 2", PaneWallPolicy.restsOnHomePageOne(PageKind.HOME, false, 1));
        assertFalse("moving", PaneWallPolicy.restsOnHomePageOne(PageKind.HOME, true, 0));
        assertFalse("a window", PaneWallPolicy.restsOnHomePageOne(PageKind.ASSISTANT, false, 0));
        assertFalse("no index", PaneWallPolicy.restsOnHomePageOne(PageKind.HOME, false, -1));
    }

    @Test
    public void aFlickPastTheLastPageWouldHavePagedOn() {
        // At the right end (no next page) a fast leftward flick is a swipe past the end.
        assertEquals(1, PaneWallPolicy.pastEnd(-20f, -4000f, 1000, 2f, true, false, 0f));
        assertEquals("a slow short drag springs back", 0, PaneWallPolicy.pastEnd(-5f, -10f, 1000, 2f, true, false, 0f));
        assertEquals("a page that exists is the wall's", 0, PaneWallPolicy.pastEnd(-20f, -4000f, 1000, 2f, true, true, 0f));
    }

    @Test
    public void pagesAreMovingWhenEitherTheWorkspacesOrTheWallsPagerMove() {
        // Pager scrolling or settling (the wall reports moving), Workspaces still.
        assertTrue(PaneWallPolicy.pagesAreMoving(false, true));
        // Workspaces moving, pager idle.
        assertTrue(PaneWallPolicy.pagesAreMoving(true, false));
        assertTrue(PaneWallPolicy.pagesAreMoving(true, true));
        // Idle, or no wall at all (Terminal Home screen): nothing holds the trail.
        assertFalse(PaneWallPolicy.pagesAreMoving(false, false));
    }
}
