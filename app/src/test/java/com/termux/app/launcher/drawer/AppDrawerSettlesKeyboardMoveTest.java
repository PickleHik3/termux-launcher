package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/**
 * The drawer takes the stack over at its capture: a keyboard move (or a finger's keyboard swipe)
 * still running then is landed first, so the drawer measures the stack at rest and the move's
 * ticker never writes a translation the drawer owns.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AppDrawerSettlesKeyboardMoveTest {

    private FrameLayout root;
    private View dock;
    private FrameLayout drawerHost;
    private FakeAppDrawerHost host;
    private AppDrawerController controller;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        // As in production: the drawer host and the accessory stack are sibling subtrees.
        drawerHost = new FrameLayout(activity);
        root.addView(drawerHost, new FrameLayout.LayoutParams(400, 800));
        FrameLayout stack = new FrameLayout(activity);
        root.addView(stack, new FrameLayout.LayoutParams(400, 800));
        dock = new View(activity);
        dock.setId(R.id.accessory_surface_host);
        stack.addView(dock, new FrameLayout.LayoutParams(400, 120));
        layOut();
        host = new FakeAppDrawerHost(activity, null);
        host.viewRoot = root;
        controller = new AppDrawerController(host);
        ReflectionHelpers.setField(controller, "mHostLayout", drawerHost);
    }

    private void layOut() {
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
    }

    private boolean capture() {
        return ReflectionHelpers.callInstanceMethod(controller, "captureGeometry",
            ReflectionHelpers.ClassParameter.from(AppDrawerGestureArbiter.Pull.class,
                AppDrawerGestureArbiter.Pull.DOWN),
            ReflectionHelpers.ClassParameter.from(AppDrawerPullGeometry.Seed.class,
                AppDrawerPullGeometry.Seed.DOCK));
    }

    /**
     * The landing changes the stack (here it takes the dock's size away); the capture reads what
     * the landing left, so it is refused rather than measured against the moving stack.
     */
    @Test public void theCaptureMeasuresTheStackTheLandingLeft() {
        host.onSettleKeyboard = () -> {
            dock.setLayoutParams(new FrameLayout.LayoutParams(0, 0));
            layOut();
        };

        assertFalse(capture());
        assertEquals(1, host.keyboardSettles);
    }

    /** The landing only requests a layout: the capture lays it out before it reads bounds. */
    @Test public void aLandingThatOnlyRequestsLayoutIsLaidOutBeforeTheCapture() {
        host.onSettleKeyboard = () -> dock.setLayoutParams(new FrameLayout.LayoutParams(0, 0));

        assertFalse(capture());
        assertEquals("read before the next traversal", 0, dock.getWidth());
    }

    @Test public void everyCaptureLandsTheKeyboardFirstEvenOneRefused() {
        ReflectionHelpers.setField(controller, "mHostLayout", null);

        assertFalse(capture());
        assertEquals(1, host.keyboardSettles);
    }
}
