package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredMaker;
import com.termux.app.editmode.EditModeDoor;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.lang.reflect.Constructor;

/** Where the notice of a finished make leads, and which makes it speaks for. */
@RunWith(RobolectricTestRunner.class)
public class LayeredPhotoNoticeTest {

    @Test public void editModeCompletionReopensDepthCard() {
        Context app = ApplicationProvider.getApplicationContext();
        Intent intent = LayeredPhotoNotice.intentFor(app, "edit-made");
        assertEquals("com.termux.app.TermuxActivity", intent.getComponent().getClassName());
        assertEquals(ThingIds.DEPTH, intent.getStringExtra(EditModeDoor.EXTRA_CARD));
        // It carries the make, so edit mode comes back with it finished, not made again.
        assertEquals("edit-made", intent.getStringExtra(DepthEffects.EXTRA_MAKE));
    }

    /**
     * A make asked for from the command line ends without a notice: its caller has the answer, and
     * the Depth card the notice opens would not show it (review, 2026-12-19).
     */
    @Test public void onlyTheMakeTheCardStartedIsAnnounced() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        LayeredPhotoNotice.watch(app, "card-made");

        LayeredPhotoNotice.onState(app, state(LayeredMaker.Phase.RUNNING, "cli-made"));
        LayeredPhotoNotice.onState(app, state(LayeredMaker.Phase.DONE, "cli-made"));
        assertEquals("a command-line make says nothing", 0,
            Shadows.shadowOf(manager).getAllNotifications().size());

        LayeredPhotoNotice.onState(app, state(LayeredMaker.Phase.RUNNING, "card-made"));
        LayeredPhotoNotice.onState(app, state(LayeredMaker.Phase.DONE, "card-made"));
        assertEquals(1, Shadows.shadowOf(manager).getAllNotifications().size());
    }

    private static LayeredMaker.State state(LayeredMaker.Phase phase, String id) throws Exception {
        Constructor<LayeredMaker.State> make = LayeredMaker.State.class.getDeclaredConstructor(
            LayeredMaker.Phase.class, String.class, String.class, String.class, int.class, int.class,
            String.class, String.class, String.class, String.class, boolean.class, float.class, long[].class);
        make.setAccessible(true);
        return make.newInstance(phase, id, "", "", 0, 0, "", "", "", "", false, Float.NaN, null);
    }
}
