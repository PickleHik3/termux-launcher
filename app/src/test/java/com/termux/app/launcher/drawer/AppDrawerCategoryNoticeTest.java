package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the row above the categories says when more than one thing waits. */
public class AppDrawerCategoryNoticeTest {

    @Test public void aRunComesFirst_thenItsMoves_thenWhatDidNotFinish_thenWhatIsOnOffer() {
        assertEquals(AppDrawerCategoryNotice.SORTING, AppDrawerCategoryNotice.of(true, true, true, true, true));
        assertEquals(AppDrawerCategoryNotice.REVIEW, AppDrawerCategoryNotice.of(false, false, true, true, true));
        assertEquals(AppDrawerCategoryNotice.UNFINISHED, AppDrawerCategoryNotice.of(false, false, false, true, true));
        assertEquals(AppDrawerCategoryNotice.CATEGORY_OFFER, AppDrawerCategoryNotice.of(false, false, false, false, true));
        assertEquals(AppDrawerCategoryNotice.NONE, AppDrawerCategoryNotice.of(false, false, false, false, false));
    }

    @Test public void aQuestionBehindAnotherSortIsNotOfferedAgainUntilThatEnds() {
        assertEquals(AppDrawerCategoryNotice.NONE, AppDrawerCategoryNotice.of(false, true, false, true, false));
    }
}
