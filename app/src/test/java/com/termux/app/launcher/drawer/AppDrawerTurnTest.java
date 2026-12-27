package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/** The phone turned with the drawer open: it stays open, in the new shape, with what it showed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerTurnTest {

    private FrameLayout root;
    private View dock;
    private AppDrawerController controller;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        root = new FrameLayout(activity);
        FrameLayout drawer = new FrameLayout(activity);
        drawer.setId(R.id.app_drawer_host);
        FrameLayout glass = new FrameLayout(activity);
        glass.setId(R.id.app_drawer_glass);
        drawer.addView(glass, fill());
        root.addView(drawer, fill());
        dock = new View(activity);
        dock.setId(R.id.control_bar);
        root.addView(dock);
        layOut(400, 800);
        SharedPreferences raw = activity.getSharedPreferences("drawer-turn", Context.MODE_PRIVATE);
        raw.edit().clear().commit();
        FakeAppDrawerHost host = new FakeAppDrawerHost(activity,
            new TermuxAppSharedPreferences(activity, raw, null));
        host.viewRoot = root;
        controller = new AppDrawerController(host);
        controller.open();
        assertTrue(controller.isEngaged());
    }

    @Test public void anOpenDrawerStaysOpenAcrossTheNewShapeWithItsSearch() {
        controller.handleSearchCodePoint('c', false);
        for (int[] size : new int[][] {{800, 400}, {400, 800}}) {
            controller.beginTurn();
            assertTrue(controller.isOpen());
            assertFalse("the Dock and the keyboard are laid out anew", controller.isEngaged());
            layOut(size[0], size[1]);
            controller.finishTurn();

            assertTrue(controller.isOpen());
            assertTrue(controller.isEngaged());
            AppDrawerPlaneView plane = ReflectionHelpers.getField(controller, "mPlane");
            assertEquals(size[0], plane.getFrame().width(), 40f);
            // Before any further layout: the next thing to happen is the first draw.
            AppDrawerContentView content = ReflectionHelpers.getField(controller, "mContent");
            assertEquals(size[0], content.getWidth(), 40f);
            View pill = ReflectionHelpers.getField(content, "mPill");
            assertEquals(content.getWidth(), pill.getWidth(), 40f);
            assertEquals("c", controller.getSearchController().query());
        }
    }

    /** The keyboard's inset is told before the new layout, so its top edge waits for that. */
    @Test public void theSystemKeyboardsTopIsWorkedOutInTheNewShape() {
        controller.beginTurn();
        controller.onImeInsetChanged(150);
        layOut(800, 400);
        controller.finishTurn();

        assertEquals(250f, (float) ReflectionHelpers.getField(controller, "mImePinTopPx"), 0f);
    }

    @Test public void aDrawerOnItsWayOutIsGoneAfterTheTurn() {
        controller.close(false);
        controller.beginTurn();
        layOut(800, 400);
        controller.finishTurn();

        assertFalse(controller.isOpen());
        assertFalse(controller.isEngaged());
    }

    @Test public void aDrawerClosedWhileThePhoneTurnsDoesNotComeBack() {
        controller.beginTurn();
        controller.close(true);
        layOut(800, 400);
        controller.finishTurn();

        assertFalse(controller.isOpen());
        assertFalse(controller.isEngaged());
        assertEquals(View.INVISIBLE, root.findViewById(R.id.app_drawer_host).getVisibility());
    }

    private void layOut(int width, int height) {
        dock.setLayoutParams(width < height ? new FrameLayout.LayoutParams(width, 100, 80)
            : new FrameLayout.LayoutParams(100, height, 5));
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
