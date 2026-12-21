package com.termux.app.notice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What a Dock press says goes over its button; anything else, and anything to tap, stays the pill's. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@LooperMode(LooperMode.Mode.LEGACY)
public class AppNoticeNearPressTest {

    @Test public void onlyThePlainWordsOfThePressGoNearIt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        List<String> near = new ArrayList<>();
        AppNotice.during((icon, label) -> near.add(label.toString()), () -> AppNotice.readout(activity, "Trackpad on"));
        assertEquals(Collections.singletonList("Trackpad on"), near);
        assertNull(host.activeItem());

        AppNotice.during((icon, label) -> near.add(label.toString()),
            () -> AppNotice.shell(activity, "Done", null, 0, true, () -> { }));
        assertEquals("one to tap stays on the pill", "Done", host.activeItem().title.toString());

        AppNotice.readout(activity, "Later");
        assertEquals("the press is over", 1, near.size());
    }
}
