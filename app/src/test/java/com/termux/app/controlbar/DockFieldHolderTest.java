package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The page's field in the Dock: it shows while its Dock stands there, and only then. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class DockFieldHolderTest {

    private DockFieldHolder field;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        field = new DockFieldHolder(activity, new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { }
            @Override public void onTool(@NonNull ControlBarTool tool) { }
            @Override public void onPinnedApp(int index) { }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) { }
        }), () -> { });
        field.addView(new View(activity));
    }

    /** A scrollback search has the bar out of sight; the page comes in front, and the search ends after that. */
    @Test
    public void itComesBackWhenTheSearchEndsAfterItsPageCameInFront() {
        field.show(true, View.INVISIBLE, true);
        assertEquals(0f, field.getAlpha(), 0f);
        // ControlBar.stepAside shows the bar for its state first, and then has the field step back.
        field.show(true, View.VISIBLE, false);
        field.stepAside(false, 0L);
        assertEquals(View.VISIBLE, field.getVisibility());
        assertEquals(1f, field.getAlpha(), 0f);
    }

    @Test
    public void itStepsAsideForAPaletteAndComesBack() {
        field.show(true, View.VISIBLE, false);
        assertEquals(1f, field.shown(), 0f);
        field.stepAside(true, 0L);
        assertEquals(0f, field.shown(), 0f);
        field.show(true, View.VISIBLE, true);
        assertEquals(0f, field.shown(), 0f);
        field.stepAside(false, 0L);
        assertEquals(1f, field.shown(), 0f);
    }

    @Test
    public void onAnotherPageItIsGone() {
        field.show(true, View.VISIBLE, false);
        field.show(false, View.VISIBLE, false);
        assertEquals(View.INVISIBLE, field.getVisibility());
        assertEquals(0f, field.getAlpha(), 0f);
    }
}
