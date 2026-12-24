package com.termux.app.wall;

import static org.junit.Assert.assertEquals;

import com.termux.app.wall.PageCardMenuPolicy.Action;

import org.junit.Test;

import java.util.Arrays;

/** The menu a held Home page's card opens in Overview. */
public class PageCardMenuPolicyTest {

    @Test
    public void aHomePageOffersSetAsHomeRenameAndRemove() {
        assertEquals(Arrays.asList(Action.SET_HOME, Action.RENAME, Action.REMOVE),
            PageCardMenuPolicy.actions(false, 2));
    }

    @Test
    public void theHomePageDoesNotOfferSetAsHome() {
        assertEquals(Arrays.asList(Action.RENAME, Action.REMOVE),
            PageCardMenuPolicy.actions(true, 2));
    }

    @Test
    public void theLastHomePageCannotBeRemoved() {
        assertEquals(Arrays.asList(Action.SET_HOME, Action.RENAME),
            PageCardMenuPolicy.actions(false, 1));
    }
}
