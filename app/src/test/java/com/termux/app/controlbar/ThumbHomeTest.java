package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Home's side of the thumb switcher: the AI page as a place, and Home's pages as the sideways axis. */
public class ThumbHomeTest {

    @Test
    public void theAiPageIsAPlaceOnlyWhileItIsOnAndHomeIsFirst() {
        assertTrue(ThumbHome.offered(true, true));
        assertFalse(ThumbHome.offered(false, true));
        assertFalse(ThumbHome.offered(true, false));
    }

    @Test
    public void theMatrixHasOneMorePlaceWithTheAiPageOn() {
        assertEquals(3, ThumbHome.places(3, false));
        assertEquals(4, ThumbHome.places(3, true));
    }

    @Test
    public void withTheAiPageOnPlaceZeroIsAiAndHomeFollowsIt() {
        assertTrue(ThumbHome.isAi(0, true));
        assertFalse(ThumbHome.isAi(1, true));
        assertEquals("Home reads its own row", 0, ThumbHome.rowOf(1, true));
        assertEquals("Workspace 1 follows", 1, ThumbHome.rowOf(2, true));
        assertEquals("the AI page reads Home's row", 0, ThumbHome.rowOf(0, true));
    }

    @Test
    public void withTheAiPageOffPlacesAreTheRows() {
        assertFalse(ThumbHome.isAi(0, false));
        for (int i = 0; i < 3; i++) assertEquals(i, ThumbHome.rowOf(i, false));
        assertEquals(2, ThumbHome.placeOf(2, false, false));
    }

    @Test
    public void thePlaceOfTheFrontRowFollowsWhichHomePageIsInFront() {
        assertEquals("Home in front", 1, ThumbHome.placeOf(0, true, false));
        assertEquals("the AI page in front", 0, ThumbHome.placeOf(0, true, true));
        assertEquals("a Workspace", 2, ThumbHome.placeOf(1, true, false));
    }

    @Test
    public void placeAndRowRoundTripForEveryRow() {
        for (int row = 1; row < 4; row++) {
            assertEquals(row, ThumbHome.rowOf(ThumbHome.placeOf(row, true, false), true));
        }
        assertEquals(0, ThumbHome.rowOf(ThumbHome.placeOf(0, true, true), true));
    }

    @Test
    public void leftFromHomeOneGoesToTheAiPageWhenItIsOn() {
        assertEquals(ThumbHome.AI, ThumbHome.step(true, 0, 1, -1));
    }

    @Test
    public void rightFromTheAiPageGoesToHomeOne() {
        assertEquals(0, ThumbHome.step(true, ThumbHome.AI, 1, 1));
    }

    @Test
    public void theEndsStayPut() {
        assertEquals("AI is the left end", ThumbHome.AI, ThumbHome.step(true, ThumbHome.AI, 1, -1));
        assertEquals("Home 1 is the right end", 0, ThumbHome.step(true, 0, 1, 1));
        assertEquals("with the AI page off Home 1 is the left end", 0, ThumbHome.step(false, 0, 1, -1));
    }

    @Test
    public void homesOwnPagesStepToo() {
        assertEquals(1, ThumbHome.step(false, 0, 3, 1));
        assertEquals(2, ThumbHome.step(true, 1, 3, 1));
        assertEquals(0, ThumbHome.step(true, 1, 3, -1));
    }

    @Test
    public void aStaleAiPageWithTheSettingOffIsClampedToHomeOne() {
        assertEquals(0, ThumbHome.step(false, ThumbHome.AI, 1, 0));
    }
}
