package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * What waits for the drawer to get out of the way (the App menu's Pin stores the pin then): it
 * runs exactly once however the drawer ends up, since losing it loses the user's pin silently.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerCloseThenTest {

    private AppDrawerController controller;
    private int runs;
    private final Runnable then = () -> runs++;

    @Before public void setUp() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        SharedPreferences raw = activity.getSharedPreferences("drawer-close-then", Context.MODE_PRIVATE);
        raw.edit().clear().commit();
        FakeAppDrawerHost host = new FakeAppDrawerHost(activity,
            new TermuxAppSharedPreferences(activity, raw, null));
        controller = new AppDrawerController(host);
        AppDrawerContentView content = new AppDrawerContentView(activity);
        content.setRevealListener(() -> { });
        content.setSearchKeyboardRequestListener(host::requestSearchKeyboard);
        ReflectionHelpers.setField(controller, "mContent", content);
        ReflectionHelpers.setField(controller, "mOpenRect", new Frame(0f, 0f, 720f, 1280f));
    }

    @Test public void onAShutDrawerItRunsAtOnce() {
        controller.closeThen(then);
        assertEquals(1, runs);
    }

    @Test public void itWaitsForTheCloseAndRunsOnceWhenTheDrawerIsDropped() {
        settle(true);
        controller.closeThen(then);
        assertEquals("not while the drawer is still on screen", 0, runs);

        controller.closeImmediate();
        assertEquals(1, runs);
        controller.closeImmediate();
        assertEquals(1, runs);
    }

    @Test public void openedAgainBeforeItShutItRunsThenAndNotAgainAtTheNextClose() {
        settle(true);
        controller.closeThen(then);
        settle(true);
        assertEquals(1, runs);

        settle(false);
        controller.closeImmediate();
        assertEquals(1, runs);
    }

    private void settle(boolean open) {
        ReflectionHelpers.callInstanceMethod(controller, "settle",
            ReflectionHelpers.ClassParameter.from(boolean.class, open),
            ReflectionHelpers.ClassParameter.from(float.class, 0f));
    }
}
