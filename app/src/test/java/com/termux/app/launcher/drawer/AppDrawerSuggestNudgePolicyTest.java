package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class AppDrawerSuggestNudgePolicyTest {

    @Test public void oneCategoryHoldingMoreThanAFifthOfTheAppsIsOfferedOnce() {
        // One crowded category: 27 of 110 apps.
        java.util.List<Integer> pong = Arrays.asList(27, 14, 12, 11, 10, 9, 8, 7, 6, 6);

        assertTrue(AppDrawerSuggestNudgePolicy.shouldOffer(pong, false, false));
        assertFalse(AppDrawerSuggestNudgePolicy.shouldOffer(pong, false, true));
    }

    @Test public void anEvenDrawerOrATinyOneIsLeftAlone() {
        assertFalse(AppDrawerSuggestNudgePolicy.shouldOffer(Arrays.asList(8, 8, 7, 7, 6, 6, 5, 5), false, false));
        assertFalse(AppDrawerSuggestNudgePolicy.shouldOffer(Arrays.asList(9, 3, 2), false, false));
    }

    @Test public void aDefaultThePhoneHasNotTakenIsOfferedWhateverTheShares() {
        assertTrue(AppDrawerSuggestNudgePolicy.shouldOffer(Collections.emptyList(), true, false));
    }
}
