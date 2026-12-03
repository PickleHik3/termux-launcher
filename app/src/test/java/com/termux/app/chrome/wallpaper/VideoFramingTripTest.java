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
        trip.launched(VIDEO, false);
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
        trip.launched(VIDEO, false);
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
        before.launched(VIDEO, false);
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
        before.launched(VIDEO, false);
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

    @Test
    public void recreatesWhileFramedVideoWaitsForPicker() {
        VideoFramingTrip first = new VideoFramingTrip();
        first.launched(VIDEO, false);
        assertEquals(VideoFramingTrip.Route.REOPEN, first.onResult(Activity.RESULT_OK, false));
        Bundle state = new Bundle();
        first.save(state);

        VideoFramingTrip next = new VideoFramingTrip();
        next.restore(state);
        assertTrue("a waiting answer opens the picker with no further callback",
            VideoFramingTrip.reopenOnRestore(next.hasWaiting(), false, false));
        assertFalse("not while the Appearance editor's reopen builds it",
            VideoFramingTrip.reopenOnRestore(next.hasWaiting(), true, false));
        assertFalse("not with a picker already up",
            VideoFramingTrip.reopenOnRestore(next.hasWaiting(), false, true));
        assertNotNull("the picker built takes the answer", next.takeWaiting());
        assertNull("and imports exactly once", next.takeWaiting());
        assertFalse("nothing waits, so no second open", VideoFramingTrip.reopenOnRestore(
            next.hasWaiting(), false, false));
    }

    @Test
    public void recreatesFramingFromEditModeChange() {
        VideoFramingTrip card = new VideoFramingTrip();
        card.launched(VIDEO, true);
        Bundle outState = new Bundle();
        card.save(outState);
        VideoFramingTrip restored = new VideoFramingTrip();
        restored.restore(outState);
        assertEquals(VideoFramingTrip.Route.REOPEN, restored.onResult(Activity.RESULT_OK, false));
        assertTrue("the picker reopens over the Wallpaper card, so Back returns to it",
            restored.waitingFromEditMode());
        assertEquals(com.termux.app.editmode.EditModeWallpaperPicker.Stand.OVER_EDIT_MODE,
            com.termux.app.editmode.EditModeWallpaperPicker.standFor(true, restored.waitingFromEditMode()));

        Bundle waitingState = new Bundle();
        restored.save(waitingState);
        VideoFramingTrip again = new VideoFramingTrip();
        again.restore(waitingState);
        assertTrue("the door rides a second rebuild", again.waitingFromEditMode());

        VideoFramingTrip alone = new VideoFramingTrip();
        alone.launched(VIDEO, false);
        Bundle aloneState = new Bundle();
        alone.save(aloneState);
        VideoFramingTrip aloneNext = new VideoFramingTrip();
        aloneNext.restore(aloneState);
        aloneNext.onResult(Activity.RESULT_OK, false);
        assertFalse(aloneNext.waitingFromEditMode());
        assertEquals("a standalone door returns to its starting place",
            com.termux.app.editmode.EditModeWallpaperPicker.Stand.ALONE,
            com.termux.app.editmode.EditModeWallpaperPicker.standFor(true, aloneNext.waitingFromEditMode()));
    }
}
