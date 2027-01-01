package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.MotionEvent;
import android.view.View;

import com.termux.app.page.PageDock;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The user's own buttons over the page's field, and the slider in its model card. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class AssistantPageFootTest {

    private Activity activity;
    private final List<String> done = new ArrayList<>();

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    private static void drag(View view, float x, float toX, float y, float toY) {
        float[][] way = {{MotionEvent.ACTION_DOWN, x, y}, {MotionEvent.ACTION_MOVE, toX, toY}, {MotionEvent.ACTION_UP, toX, toY}};
        for (int i = 0; i < way.length; i++) {
            MotionEvent e = MotionEvent.obtain(0, i * 20L, (int) way[i][0], way[i][1], way[i][2], 0);
            view.dispatchTouchEvent(e);
            e.recycle();
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
    }

    private AssistantOwnPill pill(PageDock.Own button) {
        AssistantOwnPill pill = new AssistantOwnPill(activity, button);
        activity.setContentView(pill);
        pill.layout(0, 0, 60, 48);
        return pill;
    }

    private PageDock.Own button(boolean up) {
        return new PageDock.Own() {
            @Override public android.graphics.drawable.Drawable icon() { return null; }
            @Override public boolean takesInk() { return true; }
            @Override public CharSequence words() { return "ESC"; }
            @Override public CharSequence name() { return "Escape"; }
            @Override public void tap() { done.add("tap"); }
            @Override public boolean hasUp() { return up; }
            @Override public void up() { done.add("up"); }
        };
    }

    @Test
    public void aSwipeUpOnAButtonWithASecondKeyIsThatKeyAndNoTap() {
        AssistantOwnPill pill = pill(button(true));
        assertTrue("the Dock leaves the swipe to it", pill.canScrollVertically(1));
        drag(pill, 30, 30, 40, -30);
        assertEquals(Arrays.asList("up"), done);
        drag(pill, 30, 31, 40, 39);
        assertEquals(Arrays.asList("up", "tap"), done);
    }

    @Test
    public void onAButtonWithOneKeyTheSwipeIsTheDocks() {
        AssistantOwnPill pill = pill(button(false));
        assertFalse(pill.canScrollVertically(1));
        drag(pill, 30, 30, 40, -30);
        assertTrue(done.isEmpty());
    }

    @Test
    public void theSliderTellsOnlyWhatTheFingerPicked() {
        AssistantStepSlider slider = new AssistantStepSlider(activity, AssistantUi.Palette.read(new View(activity)), "Thinking",
            new String[] {"Off", "Low", "High"});
        activity.setContentView(slider);
        slider.layout(0, 0, 300, 48);
        slider.setOnStep(step -> done.add("step " + step));
        slider.setStep(1);
        assertTrue("what is set is not picked", done.isEmpty());
        if (android.os.Build.VERSION.SDK_INT >= 30) assertEquals("Low", slider.getStateDescription().toString());
        drag(slider, 150, 295, 24, 24);
        assertEquals(2, slider.getProgress());
        assertEquals("step 2", done.get(done.size() - 1));
    }
}
