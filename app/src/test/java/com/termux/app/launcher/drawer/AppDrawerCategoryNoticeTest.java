package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the row above the categories says when more than one thing waits. */
public class AppDrawerCategoryNoticeTest {

    @Test public void aRunComesFirst_thenItsMoves_thenWhatDidNotFinish_thenWhatIsOnOffer() {
        assertEquals(AppDrawerCategoryNotice.SORTING, AppDrawerCategoryNotice.of(true, true, true, true, 3));
        assertEquals(AppDrawerCategoryNotice.REVIEW, AppDrawerCategoryNotice.of(false, false, true, true, 3));
        assertEquals(AppDrawerCategoryNotice.UNFINISHED, AppDrawerCategoryNotice.of(false, false, false, true, 3));
        assertEquals(AppDrawerCategoryNotice.CATEGORY_OFFER, AppDrawerCategoryNotice.of(false, false, false, false, 3));
        assertEquals(AppDrawerCategoryNotice.NONE, AppDrawerCategoryNotice.of(false, false, false, false, 0));
    }

    @Test public void aQuestionBehindAnotherSortIsNotOfferedAgainUntilThatEnds() {
        assertEquals(AppDrawerCategoryNotice.NONE, AppDrawerCategoryNotice.of(false, true, false, true, 0));
    }
}
