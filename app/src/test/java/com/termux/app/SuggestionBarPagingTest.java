package com.termux.app;

import android.app.Application;
import android.os.Build;
import android.view.HapticFeedbackConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
/**
 * The page arithmetic itself now lives in {@code DockPagingModel} and is covered by
 * {@code DockPagingModelTest}; what is left here is the row's own platform-facing choice.
 */
public class SuggestionBarPagingTest {
    @Test
    public void aPageTurnTicksOnceInTheStrongestFormThePhoneHas() {
        assertEquals(HapticFeedbackConstants.SEGMENT_TICK,
            SuggestionBarView.pinnedPageTransitionHaptic(34));
        assertEquals(HapticFeedbackConstants.CLOCK_TICK,
            SuggestionBarView.pinnedPageTransitionHaptic(Build.VERSION_CODES.P));
    }
}
