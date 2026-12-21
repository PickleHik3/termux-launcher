package com.termux.app.launcher.widget;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/**
 * A Home with a widget behind the subject is not empty: with every widget removed and the clock kept,
 * the empty page's text was drawn under the clock (Discord #general, 2026-12-16). The only text
 * left on an empty page is the notice that the device has no widgets.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetEmptyHintClockTest {

    @Test public void aWidgetBehindTheSubjectHidesTheHint() {
        WidgetPaneView pane = emptyPane();
        pane.setEmptyHintCover(cover(true));
        layout(pane);
        assertEquals(View.INVISIBLE, pane.findViewById(R.id.widget_empty_message).getVisibility());
    }

    @Test public void aBareHomeKeepsTheHint() {
        WidgetPaneView pane = emptyPane();
        pane.setEmptyHintCover(cover(false));
        layout(pane);
        assertEquals(View.VISIBLE, pane.findViewById(R.id.widget_empty_message).getVisibility());
    }

    @Test public void theHintComesBackWhenTheClockIsSwitchedOff() {
        WidgetPaneView pane = emptyPane();
        boolean[] clock = {true};
        pane.setEmptyHintCover(new Cover() {
            @Override public boolean behindWidgetUp() { return clock[0]; }
        });
        layout(pane);
        View hint = pane.findViewById(R.id.widget_empty_message);
        assertEquals(View.INVISIBLE, hint.getVisibility());
        clock[0] = false;
        pane.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.VISIBLE, hint.getVisibility());
    }

    private static WidgetPaneView emptyPane() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        WidgetPaneView pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        pane.render(WidgetTestFixtures.repository(),
            LauncherWidgetHostController.Capability.UNSUPPORTED, 0);
        return pane;
    }

    private static WidgetPaneView.HintCover cover(boolean clockUp) {
        return new Cover() {
            @Override public boolean behindWidgetUp() { return clockUp; }
        };
    }

    /** Nothing over Home but, when asked, a widget behind the subject. */
    private abstract static class Cover implements WidgetPaneView.HintCover {
        @Override public boolean drawerUp() { return false; }
        @Override public boolean paletteUp() { return false; }
        @Override public boolean editorUp() { return false; }
        @Override public boolean overviewUp() { return false; }
    }

    private static void layout(View pane) {
        pane.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
        pane.layout(0, 0, 800, 900);
    }
}
