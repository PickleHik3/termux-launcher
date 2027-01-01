package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import androidx.core.graphics.ColorUtils;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Another app's process draws the widget, with only what its Android has: each layout has to open on every one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 28, 30, 31, 34}, application = Application.class)
public class OpenTerminalsWidgetLayoutTest {

    @Test
    public void everyLayoutOpensOnEveryAndroid() {
        open();
        assertTouchesShowOn(true);
    }

    @Test
    @Config(qualifiers = "night")
    public void everyLayoutOpensInTheDark() {
        open();
        assertTouchesShowOn(false);
    }

    /** Its own theme, with nothing under it: a light or a dark one, by the phone. A touch is drawn with it. */
    private static void assertTouchesShowOn(boolean light) {
        Resources.Theme theme = ApplicationProvider.getApplicationContext().getResources().newTheme();
        theme.applyStyle(R.style.Theme_TermuxApp_Widget, true);
        TypedArray ink = theme.obtainStyledAttributes(new int[] {android.R.attr.colorForeground});
        assertTrue("the theme has colours", ink.hasValue(0));
        assertEquals("dark ink on light", light, ColorUtils.calculateLuminance(ink.getColor(0, 0)) < 0.5);
        ink.recycle();
    }

    private static void open() {
        Context context = ApplicationProvider.getApplicationContext();
        for (int layout : new int[] {R.layout.widget_open_terminals, R.layout.widget_open_terminals_row,
                R.layout.widget_open_terminals_small, R.layout.widget_open_terminals_preview}) {
            View shown = new RemoteViews(context.getPackageName(), layout).apply(context, new FrameLayout(context));
            assertNotNull(shown.getBackground());
        }
    }
}
