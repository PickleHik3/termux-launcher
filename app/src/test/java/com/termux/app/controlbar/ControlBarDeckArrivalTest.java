package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * An app pinned from the App menu arriving on Home's App deck: it grows into its slot from
 * nothing while the pins already there glide to where it left them, as Android's launcher brings
 * in an icon it added. Before this the pin just stood there, so nothing showed it had happened.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarDeckArrivalTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 120;
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) {}
            @Override public void onTool(@NonNull ControlBarTool tool) {}
            @Override public void onPinnedApp(int index) {}
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {}
            @Override public void onBarHeld() {}
            @Override public boolean onThumbFlick(@NonNull JoystickSteps.Dir dir, float centerRawX, float centerRawY) { return true; }
        });
        activity.setContentView(view);
        view.setPinnedApps(apps(3));
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        layout();
    }

    private void layout() {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private float firstCentre() {
        AppDeckLayout.Geometry deck = view.deckGeometry();
        return deck.slotLeft(deck.slotOf(0)) + deck.targetPx / 2f;
    }

    private static List<ControlBarView.PinnedApp> apps(int count) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < count; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        return apps;
    }

    @Test public void anAppPinnedFromTheMenuGrowsIntoItsSlotAndTheOthersGlideToTheirs() {
        float firstWas = firstCentre();
        view.expectArrival("app3");
        view.setPinnedApps(apps(4));
        float firstIs = firstCentre();
        assertTrue("the spread moves the first pin over", Math.abs(firstWas - firstIs) > 1f);

        view.arrivalAt(0L);
        assertEquals("it starts from nothing", 0f, view.arrivalScale(3), 1e-3f);
        assertEquals("the first pin starts where it stood", firstWas - firstIs, view.arrivalOffset(0), 0.5f);

        view.arrivalAt(DeckArrival.GROW_MS / 2);
        assertTrue("it grows past full size before it settles", view.arrivalScale(3) > 1f);

        view.arrivalAt(DeckArrival.GROW_MS);
        assertEquals(1f, view.arrivalScale(3), 1e-3f);
        assertEquals(0f, view.arrivalOffset(0), 1e-3f);
    }

    @Test public void pinsThatComeAnyOtherWayJustStandInTheirPlaces() {
        view.setPinnedApps(apps(4));
        assertEquals(1f, view.arrivalScale(3), 1e-3f);
        assertEquals(0f, view.arrivalOffset(0), 1e-3f);
    }
}
