package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

/**
 * Before the first shell exists the service is empty. An activity rebuilt then (a font size, a
 * language, a rotation) unbinds for a moment; a service that stopped at that moment closed the new
 * activity, and the phone went to another launcher in the middle of the first launch.
 */
@RunWith(RobolectricTestRunner.class)
public class TermuxServiceRebuiltActivityTest {

    private TermuxService mService;

    @Before public void setUp() {
        mService = Robolectric.buildService(TermuxService.class).create().get();
    }

    @Test public void anEmptyServiceOutlivesARebuiltActivity() {
        TermuxService.expectActivityBack();
        mService.onUnbind(new Intent());
        assertFalse(Shadows.shadowOf(mService).isStoppedBySelf());
        // Only that once: the activity closing for good ends it.
        mService.onUnbind(new Intent());
        assertTrue(Shadows.shadowOf(mService).isStoppedBySelf());
    }

    /** Rebuilt right at its start, before the service it asked for was there to be told. */
    @Test public void aServiceThatStartsAfterTheRebuildStaysToo() {
        TermuxService.expectActivityBack();
        TermuxService late = Robolectric.buildService(TermuxService.class).create().get();
        late.onUnbind(new Intent());
        assertFalse(Shadows.shadowOf(late).isStoppedBySelf());
    }
}
