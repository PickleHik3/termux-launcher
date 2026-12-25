package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockSwipePolicy.Answer;
import com.termux.app.controlbar.DockSwipePolicy.Start;
import com.termux.app.controlbar.JoystickSteps.Dir;
import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;

import org.junit.Test;

/** "Swipe on the Dock to move": every row of the rules. */
public class DockSwipePolicyTest {

    private static final Dir[] FOUR = {Dir.UP, Dir.DOWN, Dir.LEFT, Dir.RIGHT};

    private static Answer on(Start start, boolean ownUp, boolean paged, Dir way) {
        return DockSwipePolicy.decide(true, start, ownUp, paged, DockSwipePolicy.sideways(way), way);
    }

    @Test
    public void offIsTodayEverywhere() {
        for (Start start : Start.values()) {
            for (Dir way : FOUR) {
                assertEquals(start + " " + way, Answer.TODAY,
                    DockSwipePolicy.decide(false, start, true, false, false, way));
            }
        }
    }

    @Test
    public void theFourArrowButtonKeepsItsTouch() {
        for (Dir way : FOUR) assertEquals(Answer.TODAY, on(Start.OWN_TOUCH, false, false, way));
    }

    /** Developer, 12-23: a swipe on an app moves the screen, but for the reply a dot offers and the apps' pages. */
    @Test
    public void anAppIconMovesTheScreenButForItsReplyAndItsPages() {
        for (Dir way : FOUR) assertEquals(way.name(), Answer.NAVIGATE, on(Start.APPS_ROW, false, false, way));
        assertEquals("a dot's reply", Answer.KEY_SWIPE, on(Start.APPS_ROW, true, false, Dir.UP));
        assertEquals(Answer.NAVIGATE, on(Start.APPS_ROW, true, false, Dir.DOWN));
        assertEquals("the next page of apps", Answer.TODAY, on(Start.APPS_ROW, false, true, Dir.LEFT));
        assertEquals(Answer.NAVIGATE, on(Start.APPS_ROW, false, true, Dir.UP));
    }

    @Test
    public void theMarksKeepTheSwipeAlongThemAndLetTheOneAcrossMove() {
        assertEquals(Answer.TODAY, DockSwipePolicy.decide(true, Start.MARKS, false, false, true, Dir.LEFT));
        assertEquals(Answer.NAVIGATE, DockSwipePolicy.decide(true, Start.MARKS, false, false, false, Dir.UP));
    }

    @Test
    public void aKeyWithASecondaryActionKeepsSwipeUpAndNavigatesTheRest() {
        assertEquals(Answer.KEY_SWIPE, on(Start.KEY, true, false, Dir.UP));
        assertEquals(Answer.NAVIGATE, on(Start.KEY, true, false, Dir.DOWN));
        assertEquals(Answer.NAVIGATE, on(Start.KEY, true, false, Dir.LEFT));
        assertEquals(Answer.NAVIGATE, on(Start.KEY, true, false, Dir.RIGHT));
    }

    @Test
    public void aKeyWithOnlyAPrimaryActionNavigatesEveryWay() {
        for (Dir way : FOUR) assertEquals(way.name(), Answer.NAVIGATE, on(Start.KEY, false, false, way));
    }

    @Test
    public void searchKeepsItsAzRailSlideAndNavigatesTheRest() {
        assertEquals(Answer.KEY_SWIPE, on(Start.SEARCH, true, false, Dir.UP));
        // The rail cannot rise: Search is a primary-only key, so its swipe-up navigates.
        assertEquals(Answer.NAVIGATE, on(Start.SEARCH, false, false, Dir.UP));
        assertEquals(Answer.NAVIGATE, on(Start.SEARCH, false, false, Dir.DOWN));
        assertEquals(Answer.NAVIGATE, on(Start.SEARCH, false, false, Dir.LEFT));
        assertEquals(Answer.NAVIGATE, on(Start.SEARCH, false, false, Dir.RIGHT));
    }

    @Test
    public void emptyCellsGapsAndTheStatusRowNavigateEveryWay() {
        for (Dir way : FOUR) assertEquals(way.name(), Answer.NAVIGATE, on(Start.OPEN, false, false, way));
    }

    @Test
    public void aPressInTheAppsRowBandBetweenIconsIsTheAppsRow() {
        assertEquals(Start.APPS_ROW, DockSwipePolicy.inAppsRow(Start.OPEN, true));
        assertEquals(Start.OPEN, DockSwipePolicy.inAppsRow(Start.OPEN, false));
        assertEquals(Start.KEY, DockSwipePolicy.inAppsRow(Start.KEY, true));
        assertEquals(Start.OWN_TOUCH, DockSwipePolicy.inAppsRow(Start.OWN_TOUCH, true));
    }

    @Test
    public void aPagedRowKeepsSidewaysForTurningPagesAndNavigatesUpAndDown() {
        for (Start start : new Start[] {Start.KEY, Start.OPEN}) {
            assertEquals(Answer.TODAY, on(start, false, true, Dir.LEFT));
            assertEquals(Answer.TODAY, on(start, false, true, Dir.RIGHT));
            assertEquals(Answer.NAVIGATE, on(start, false, true, Dir.DOWN));
        }
        assertEquals(Answer.NAVIGATE, on(Start.OPEN, false, true, Dir.UP));
        assertEquals(Answer.NAVIGATE, on(Start.KEY, false, true, Dir.UP));
        assertEquals(Answer.KEY_SWIPE, on(Start.KEY, true, true, Dir.UP));
    }

    @Test
    public void noWayIsToday() {
        for (Start start : Start.values()) {
            assertEquals(Answer.TODAY, on(start, false, false, Dir.NONE));
        }
    }

    @Test
    public void aSwipeIsDecidedAtTheKeysOwnSwipeDistance() {
        assertEquals(ExtraKeyPressPolicy.SWIPE_FIRE_DP, DockSwipePolicy.FIRE_DP, 0f);
        float fire = 60f;
        assertEquals(Dir.NONE, DockSwipePolicy.wayOf(0f, -59f, fire));
        assertEquals(Dir.UP, DockSwipePolicy.wayOf(10f, -60f, fire));
        assertEquals(Dir.DOWN, DockSwipePolicy.wayOf(-10f, 61f, fire));
        assertEquals(Dir.LEFT, DockSwipePolicy.wayOf(-60f, 20f, fire));
        assertEquals(Dir.RIGHT, DockSwipePolicy.wayOf(60f, -20f, fire));
        // The longer axis names the way, as a flick's does.
        assertEquals(JoystickSteps.dirOf(-61f, 62f), DockSwipePolicy.wayOf(-61f, 62f, fire));
    }

    @Test
    public void followingTheFingerMovesTheScreenWithIt() {
        // A swipe left brings the window on the right, as Home's pages turn; a swipe up the Workspace below.
        assertEquals(Dir.RIGHT, DockSwipePolicy.step(Dir.LEFT, true));
        assertEquals(Dir.LEFT, DockSwipePolicy.step(Dir.RIGHT, true));
        assertEquals(Dir.DOWN, DockSwipePolicy.step(Dir.UP, true));
        assertEquals(Dir.UP, DockSwipePolicy.step(Dir.DOWN, true));
        assertEquals(Dir.NONE, DockSwipePolicy.step(Dir.NONE, true));
    }

    /** On a side Dock with more than fits, up and down scroll it; what is hidden below comes before a key's second. */
    @Test
    public void aSwipeAlongADockThatScrollsScrollsIt() {
        for (Start start : new Start[] {Start.OPEN, Start.KEY, Start.SEARCH, Start.APPS_ROW, Start.OWN_TOUCH}) {
            for (Dir way : new Dir[] {Dir.UP, Dir.DOWN}) {
                assertTrue(start + " " + way, DockSwipePolicy.scrolls(start, false, false, way));
            }
            assertTrue(start + ": more below", DockSwipePolicy.scrolls(start, true, true, Dir.UP));
            assertFalse(start + ": its own at the end", DockSwipePolicy.scrolls(start, true, false, Dir.UP));
            assertTrue(start + ": back up", DockSwipePolicy.scrolls(start, true, false, Dir.DOWN));
            assertFalse(start + ": sideways", DockSwipePolicy.scrolls(start, false, true, Dir.LEFT));
        }
        assertFalse("along the marks, from window to window", DockSwipePolicy.scrolls(Start.MARKS, false, true, Dir.UP));
    }
}
