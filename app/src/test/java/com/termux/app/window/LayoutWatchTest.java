package com.termux.app.window;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

/** A window outlives the views in it: {@code recreate()} hands it to the next activity. */
@RunWith(RobolectricTestRunner.class)
public class LayoutWatchTest {

    private FrameLayout window;
    private View view;
    private int told;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        window = new FrameLayout(activity);
        activity.setContentView(window);
        view = new View(activity);
    }

    private int toldByOneLayout() {
        told = 0;
        window.getViewTreeObserver().dispatchOnGlobalLayout();
        return told;
    }

    @Test
    public void aViewIsToldOfLayoutsOnlyWhileItIsInTheWindow() {
        LayoutWatch.follow(view, () -> told++);
        assertEquals("not in a window yet", 0, toldByOneLayout());
        window.addView(view);
        assertEquals(1, toldByOneLayout());
        window.removeView(view);
        assertEquals("the window still holds it", 0, toldByOneLayout());
        window.addView(view);
        assertEquals("back in the window, told once", 1, toldByOneLayout());
    }

    @Test
    public void aViewAlreadyInTheWindowIsToldAtOnce() {
        window.addView(view);
        LayoutWatch.follow(view, () -> told++);
        assertEquals(1, toldByOneLayout());
        window.removeView(view);
        assertEquals(0, toldByOneLayout());
    }
}
