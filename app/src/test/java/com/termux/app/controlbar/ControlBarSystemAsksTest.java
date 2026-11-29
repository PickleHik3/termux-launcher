package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPowerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Battery saver turns off the deck's reflections (beads' included, they draw under the same flag)
 * and the capsules' sheen, and a change of the setting takes effect with no restart: the bar's
 * {@code SystemWatch} hears the broadcast and reads the asks again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarSystemAsksTest {

    private Activity activity;
    private ControlBarView view;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        BuiltinWidgetGlass.SystemAsks.invalidate();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) { }
            @Override public void onBarHeld() { }
            @Override public boolean onListRaise() { return true; }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setListEnabled(true);
        activity.addContentView(view, new ViewGroup.LayoutParams(360, 120));
        view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 360, 120);
    }

    private void batterySaver(boolean on) {
        ShadowPowerManager power = Shadows.shadowOf(
            (PowerManager) activity.getSystemService(Activity.POWER_SERVICE));
        power.setIsPowerSaveMode(on);
        activity.getApplicationContext().sendBroadcast(
            new Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
        Robolectric.flushForegroundThreadScheduler();
    }

    @Test public void batterySaverDropsReflectionsAndSheenAndLeavingItBringsThemBack() {
        assertTrue(view.deckShown());
        assertTrue(view.reflectionsShown());
        assertTrue(view.sheenShown());

        batterySaver(true);
        assertFalse("reflections follow battery saver with no restart", view.reflectionsShown());
        assertFalse("the sheen follows it too", view.sheenShown());

        batterySaver(false);
        assertTrue(view.reflectionsShown());
        assertTrue(view.sheenShown());
    }
}
