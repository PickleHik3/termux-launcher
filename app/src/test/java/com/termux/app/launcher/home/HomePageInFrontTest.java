package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which page is in front as Home's pages come, go and move. */
public class HomePageInFrontTest {

    private List<Integer> ids = new ArrayList<>(Arrays.asList(1, 2, 3, 4));
    private final List<Integer> told = new ArrayList<>();
    private HomePageInFront front;

    @Before
    public void setUp() {
        front = new HomePageInFront(new HomePageInFront.Pages() {
            @Override public int count() { return ids.size(); }
            @Override public int idAt(int index) { return index >= 0 && index < ids.size() ? ids.get(index) : HomePageInFront.NONE; }
            @Override public int indexOf(int id) { return ids.indexOf(id); }
        }, told::add);
    }

    private void pagesAre(Integer... now) {
        List<Integer> before = ids;
        ids = new ArrayList<>(Arrays.asList(now));
        front.pagesChanged(before);
    }

    @Test
    public void theFirstPageIsInFrontAtFirst() {
        assertEquals(1, front.id());
        assertEquals(0, front.index());
        assertTrue(told.isEmpty());
    }

    @Test
    public void aTurnIsToldOnceAndNoTurnIsNotTold() {
        assertTrue(front.turnTo(2));
        assertFalse(front.turnTo(2));
        assertFalse("no such page", front.turnToPage(9));
        assertTrue("past the end is the last", front.turnTo(9));
        assertTrue("before the start is the first", front.turnTo(-3));
        assertEquals(Arrays.asList(3, 4, 1), told);
    }

    @Test
    public void aMovedPageStaysInFront() {
        front.turnToPage(3);
        told.clear();
        pagesAre(3, 1, 2, 4);
        assertEquals(3, front.id());
        assertEquals(0, front.index());
        pagesAre(9, 3, 4);
        assertEquals(1, front.index());
        assertTrue("it is the same page", told.isEmpty());
    }

    @Test
    public void aPageThatGoesLeavesTheNearestOneOnItsLeft() {
        front.turnToPage(4);
        pagesAre(1, 2, 3);
        assertEquals(3, front.id());
        pagesAre(1);
        assertEquals("the one beside it went with it", 1, front.id());
        pagesAre(5, 6);
        assertEquals("none on its left: the first", 5, front.id());
    }
}
