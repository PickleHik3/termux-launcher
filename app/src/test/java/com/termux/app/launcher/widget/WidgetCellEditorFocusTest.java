package com.termux.app.launcher.widget;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The editor seam is for a provider's own text fields. The launcher's terminal inside a Terminal
 * widget answers {@code onCheckIsTextEditor()} too, and its focus (the resting focus on Home after
 * the drawer closes or the activity returns) once stood the in-app keyboard down and raised the
 * system IME for a terminal the in-app keyboard feeds.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetCellEditorFocusTest {

    private final List<View> reports = new ArrayList<>();

    private WidgetCellView attach(Activity activity, View content) {
        FrameLayout root = new FrameLayout(activity);
        WidgetCellView cell = new WidgetCellView(activity);
        cell.setEditorFocusListener(reports::add);
        cell.setContent(content);
        root.addView(cell, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 400);
        return cell;
    }

    private Activity activity() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        return activity;
    }

    @Test public void focusLandingOnTheTerminalWidgetsTerminalReportsNoEditor() {
        Activity activity = activity();
        TerminalView terminal = new TerminalView(activity, null);
        terminal.setFocusableInTouchMode(true);
        FrameLayout host = new FrameLayout(activity);
        host.addView(terminal);
        attach(activity, host);
        assertTrue(terminal.onCheckIsTextEditor());
        assertTrue(terminal.requestFocus());
        assertTrue(terminal.hasFocus());
        assertTrue("the terminal is not a provider field", reports.isEmpty());
        terminal.clearFocus();
        assertTrue(reports.isEmpty());
    }

    @Test public void aProviderEditTextStillReportsAndReleases() {
        Activity activity = activity();
        EditText field = new EditText(activity);
        WidgetCellView cell = attach(activity, field);
        assertTrue(field.requestFocus());
        assertEquals(1, reports.size());
        assertSame(field, reports.get(0));
        View elsewhere = new View(activity);
        elsewhere.setFocusableInTouchMode(true);
        ((FrameLayout) cell.getParent()).addView(elsewhere, new FrameLayout.LayoutParams(10, 10));
        elsewhere.requestFocus();
        assertEquals(2, reports.size());
        assertNull(reports.get(1));
    }

    @Test public void theClassifierSeparatesTheTerminalFromProviderFields() {
        Activity activity = activity();
        assertFalse(WidgetTextInputs.isProviderTextInput(null));
        assertFalse(WidgetTextInputs.isProviderTextInput(new TerminalView(activity, null)));
        assertFalse(WidgetTextInputs.isProviderTextInput(new View(activity)));
        assertTrue(WidgetTextInputs.isProviderTextInput(new EditText(activity)));
    }

    @Test public void aCellLeavingTheWindowWithAFocusedProviderFieldReleasesTheKeyboard() {
        Activity activity = activity();
        EditText field = new EditText(activity);
        WidgetCellView cell = attach(activity, field);
        assertTrue(field.requestFocus());
        ((FrameLayout) cell.getParent()).removeView(cell);
        assertEquals(2, reports.size());
        assertNull(reports.get(1));
    }
}
