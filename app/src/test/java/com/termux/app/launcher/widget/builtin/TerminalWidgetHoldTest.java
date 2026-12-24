package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.app.Application;
import android.graphics.Typeface;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** Whose a hold on a Terminal widget is: Home's, which edits the widget, unless Home is locked. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalWidgetHoldTest {

    @Test public void theTerminalLeavesTheHoldToHome() {
        assertHoldLeftToHome(false, true);
    }

    @Test public void onALockedHomeTheTerminalKeepsItsHold() {
        assertHoldLeftToHome(true, false);
    }

    private static void assertHoldLeftToHome(boolean locked, boolean expected) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        BuiltinWidgetServices services = new BuiltinWidgetServices(activity,
            new BuiltinWidgetServices.Host() {
                @Override public void requestCalendarPermission() { }
                @Override public boolean openCommandWindow(@NonNull List<String> command,
                                                           String title) { return false; }
                @Override public Typeface monoTypeface() { return null; }
                @Override public boolean isHomeLayoutLocked() { return locked; }
            });
        TerminalWidgetView widget = new TerminalWidgetView(activity, services,
            BuiltinWidgetStyle.resolve(activity, BuiltinWidgetStyle.Numerals.SANS, false, null));
        layOut(widget);
        TerminalView terminal = new TerminalView(activity, null);
        FrameLayout pane = new FrameLayout(activity);
        pane.addView(terminal);
        widget.paneFrame().addView(pane);
        layOut(widget);

        touch(widget, MotionEvent.ACTION_DOWN);
        assertEquals(expected, terminal.isHoldExempt());
        touch(widget, MotionEvent.ACTION_CANCEL);
        assertFalse("only for the finger that is down", terminal.isHoldExempt());
    }

    private static void layOut(View widget) {
        widget.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        widget.layout(0, 0, 600, 400);
    }

    private static void touch(View view, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 300, 200, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }
}
