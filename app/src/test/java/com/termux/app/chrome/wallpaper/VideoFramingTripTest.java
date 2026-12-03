package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.net.Uri;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A video out at the framing step: its answer goes to the picker up, or waits for the one opened
 * again for it, and both survive the activity being rebuilt.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = android.os.Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class VideoFramingTripTest {

    private static final Uri VIDEO = Uri.parse("content://media/picker/0/video/7");

    @Test
    public void routesToThePickerUp_elseOpensItAgain_elseNowhere() {
        assertEquals(VideoFramingTrip.Route.DELIVER, VideoFramingTrip.route(true, true));
        assertEquals(VideoFramingTrip.Route.REOPEN, VideoFramingTrip.route(true, false));
        assertEquals(VideoFramingTrip.Route.NONE, VideoFramingTrip.route(false, true));
        assertEquals(VideoFramingTrip.Route.NONE, VideoFramingTrip.route(false, false));
    }

    @Test
    public void aVideoIsOutFromLaunchUntilItsAnswer() {
        VideoFramingTrip trip = new VideoFramingTrip();
        assertFalse(trip.isOut());
        trip.launched(VIDEO);
        assertTrue(trip.isOut());
        assertEquals(VideoFramingTrip.Route.DELIVER, trip.onResult(Activity.RESULT_OK, true));
        assertFalse(trip.isOut());
        VideoFramingTrip.Answer answer = trip.takeWaiting();
        assertNotNull(answer);
        assertEquals(VIDEO, answer.video);
        assertEquals(Integer.valueOf(Activity.RESULT_OK), answer.resultCode);
        assertNull("taken once", trip.takeWaiting());
    }

    @Test
    public void anAnswerWithNoPickerUpWaitsForTheNextOne() {
        VideoFramingTrip trip = new VideoFramingTrip();
        trip.launched(VIDEO);
        assertEquals(VideoFramingTrip.Route.REOPEN, trip.onResult(Activity.RESULT_CANCELED, false));
        VideoFramingTrip.Answer answer = trip.takeWaiting();
        assertNotNull(answer);
        assertEquals(Integer.valueOf(Activity.RESULT_CANCELED), answer.resultCode);
    }

    @Test
    public void aStaleAnswerGoesNowhere() {
        VideoFramingTrip trip = new VideoFramingTrip();
        assertEquals(VideoFramingTrip.Route.NONE, trip.onResult(Activity.RESULT_OK, true));
        assertNull(trip.takeWaiting());
    }

    @Test
    public void theVideoOutSurvivesARebuild() {
        VideoFramingTrip before = new VideoFramingTrip();
        before.launched(VIDEO);
        Bundle state = new Bundle();
        before.save(state);

        VideoFramingTrip after = new VideoFramingTrip();
        after.restore(state);
        assertTrue(after.isOut());
        assertEquals(VideoFramingTrip.Route.REOPEN, after.onResult(Activity.RESULT_OK, false));
        VideoFramingTrip.Answer answer = after.takeWaiting();
        assertNotNull(answer);
        assertEquals(VIDEO, answer.video);
    }

    @Test
    public void aWaitingAnswerSurvivesARebuild() {
        VideoFramingTrip before = new VideoFramingTrip();
        before.launched(VIDEO);
        before.onResult(null, false);
        Bundle state = new Bundle();
        before.save(state);

        VideoFramingTrip after = new VideoFramingTrip();
        after.restore(state);
        assertFalse(after.isOut());
        VideoFramingTrip.Answer answer = after.takeWaiting();
        assertNotNull(answer);
        assertEquals(VIDEO, answer.video);
        assertNull(answer.resultCode);
        after.restore(null);
    }
}
