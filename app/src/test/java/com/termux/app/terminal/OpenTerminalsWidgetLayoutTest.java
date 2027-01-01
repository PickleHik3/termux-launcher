package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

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

    /** Its theme is a light or a dark one, by the phone: what a touch is drawn with. */
    private static void assertTouchesShowOn(boolean light) {
        TypedValue value = new TypedValue();
        assertTrue(new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_TermuxApp_Widget)
            .getTheme().resolveAttribute(android.R.attr.isLightTheme, value, true));
        assertEquals(light, value.data != 0);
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
