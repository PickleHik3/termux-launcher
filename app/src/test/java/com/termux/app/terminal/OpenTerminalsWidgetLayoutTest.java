package com.termux.app.terminal;

import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.Context;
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
    }

    @Test
    @Config(qualifiers = "night")
    public void everyLayoutOpensInTheDark() {
        open();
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
