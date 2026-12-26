package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.chrome.OnGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * What a Home page says at its top ("Home is locked…") reads whatever is under it: as bare text it
 * was dark grey on a dark wallpaper in the light theme (#550).
 */
@RunWith(RobolectricTestRunner.class)
public class WidgetPaneNoticeTest {

    @Config(sdk = Build.VERSION_CODES.S, application = Application.class, qualifiers = "notnight")
    @Test public void itReadsOnItsOwnSurfaceInTheLightTheme() {
        assertReadsOnItsOwnSurface();
    }

    @Config(sdk = Build.VERSION_CODES.S, application = Application.class, qualifiers = "night")
    @Test public void itReadsOnItsOwnSurfaceInTheDarkTheme() {
        assertReadsOnItsOwnSurface();
    }

    private static void assertReadsOnItsOwnSurface() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        WidgetPaneView pane = new WidgetPaneView(activity);
        activity.setContentView(pane);

        pane.showNotice("Home is locked.");

        TextView notice = pane.findViewById(R.id.widget_pane_notice);
        assertTrue("on a surface of its own", notice.getBackground() instanceof GradientDrawable);
        int surface = ((GradientDrawable) notice.getBackground()).getColor().getDefaultColor();
        assertEquals("nothing shows through it", 255, Color.alpha(surface));
        assertTrue(OnGlass.ratio(notice.getCurrentTextColor(), surface) >= OnGlass.TARGET_BODY_TEXT);
    }
}
