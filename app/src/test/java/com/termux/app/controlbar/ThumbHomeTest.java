package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Home's side of the thumb switcher: the AI page beside Home's pages, all on the sideways axis. */
public class ThumbHomeTest {

    @Test
    public void theAiPageStandsInHomesRowOnlyWhileItIsOnAndHomeIsFirst() {
        assertTrue(ThumbHome.offered(true, true));
        assertFalse(ThumbHome.offered(false, true));
        assertFalse(ThumbHome.offered(true, false));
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
