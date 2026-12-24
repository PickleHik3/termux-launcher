package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.Bundle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The open picker across a relaunch, saved and taken the way the activity does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = android.app.Application.class)
public class PickerHandoverTest {

    private final WallpaperPickerSurface.Carried carried =
        new WallpaperPickerSurface.Carried("LIVE", 0, 40);

    @After public void tearDown() {
        PickerHandover.resetForTest();
    }

    /**
     * A theme change on a phone relaunches the activity that took the handover once more, right
     * after its first resume and before the reopen it posted ran.
     */
    @Test public void aHandoverTakenButNotYetOpenedIsPassedOn() {
        Bundle first = new Bundle();
        new PickerHandover().save(carried, first);
        PickerHandover second = new PickerHandover();
        second.take(first);
        Bundle again = new Bundle();
        second.save(null, again);

        PickerHandover third = new PickerHandover();
        third.take(again);
        assertEquals(carried, third.pending());
        assertTrue(third.claim(carried));
        assertFalse("opened once", third.claim(carried));
        assertNull(third.pending());
    }

    /** Closed after the save at a stop: the activity Android builds from that save opens nothing. */
    @Test public void aPickerClosedSinceTheSaveDoesNotComeBack() {
        PickerHandover handover = new PickerHandover();
        Bundle atStop = new Bundle();
        handover.save(carried, atStop);
        handover.save(null, new Bundle());

        PickerHandover next = new PickerHandover();
        next.take(atStop);
        assertNull(next.pending());
    }
}
