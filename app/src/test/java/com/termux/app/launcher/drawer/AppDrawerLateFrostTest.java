package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.View;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * The first open after a start: the wallpaper at the card's Blur is still being made, and the card
 * takes it when it lands instead of standing over the sharp wallpaper until the next open.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerLateFrostTest {

    @Test public void anOpenCardTakesItsBlurWhenItLands() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        SharedPreferences raw = activity.getSharedPreferences("drawer-late-frost", Context.MODE_PRIVATE);
        raw.edit().clear().commit();
        TermuxAppSharedPreferences preferences = new TermuxAppSharedPreferences(activity, raw, null);
        preferences.setUseSystemWallpaperEnabled(true);
        FakeAppDrawerHost host = new FakeAppDrawerHost(activity, preferences);
        host.viewRoot = activity.findViewById(android.R.id.content);
        AppDrawerController controller = new AppDrawerController(host);
        ReflectionHelpers.setField(controller, "mOpenRect", new Frame(0f, 0f, 720f, 1280f));
        ReflectionHelpers.setField(controller, "mEngaged", true);
        View blur = activity.findViewById(R.id.app_drawer_blur);

        ReflectionHelpers.callInstanceMethod(controller, "applyBackdropMaterial");
        assertEquals(View.GONE, blur.getVisibility());

        host.frostReady = true;
        controller.onGlassChanged();
        assertEquals(View.VISIBLE, blur.getVisibility());
    }
}
