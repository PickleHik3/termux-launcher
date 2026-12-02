package com.termux.app.launcher.widget;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.termux.R;
import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeMoveAccessibilityTest {

    private static final class Fixture {
        final Activity activity;
        final WidgetPaneView pane;
        final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        final WidgetPaneController controller;

        Fixture() {
            activity = Robolectric.buildActivity(Activity.class).setup().get();
            activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            repository.putRecord(LauncherWidgetRecord.app(-1, new AppRef("p.one", "c"),
                new WidgetCellRect(0, 0, 1, 1), 0, null));
            repository.putRecord(LauncherWidgetRecord.app(-2, new AppRef("p.two", "c"),
                new WidgetCellRect(1, 0, 2, 1), 0, null));
            LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity,
                repository, new WidgetTestFixtures.Platform(activity));
            controller = new WidgetPaneController(pane, widgets,
                new WidgetPaneController.Host() {
                    @Override public boolean reducedMotion() { return true; }
                    @Override public boolean isWidgetSurfaceShowing() { return true; }
                    @Override public void captureWidgetSurfaceOrigin() { }
                    @Override public void restoreWidgetSurfaceOrigin() { }
                });
            // An empty second page, so the first has a page to move to.
            controller.addPage();
            controller.setCurrentPage(0);
            pane.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
            pane.layout(0, 0, 800, 900);
        }

        List<String> labels(int id) {
            View cell = pane.grid().cellForId(id);
            assertNotNull(cell);
            List<String> out = new ArrayList<>();
            for (AccessibilityNodeInfo.AccessibilityAction action
                : cell.createAccessibilityNodeInfo().getActionList()) {
                if (action.getLabel() != null) out.add(action.getLabel().toString());
            }
            return out;
        }

        boolean perform(int id, int label) {
            View cell = pane.grid().cellForId(id);
            String wanted = activity.getString(label);
            for (AccessibilityNodeInfo.AccessibilityAction action
                : cell.createAccessibilityNodeInfo().getActionList()) {
                if (action.getLabel() != null && wanted.contentEquals(action.getLabel())) {
                    return cell.performAccessibilityAction(action.getId(), null);
                }
            }
            fail("no action " + wanted);
            return false;
        }
    }

    @Test public void iconOnFirstPageOffersNextAndRemoveButNotPreviousOrDock() {
        Fixture f = new Fixture();
        List<String> labels = f.labels(-1);
        assertTrue(labels.contains(f.activity.getString(R.string.home_action_next_page)));
        assertTrue(labels.contains(f.activity.getString(R.string.home_action_remove)));
        assertFalse(labels.contains(f.activity.getString(R.string.home_action_previous_page)));
        // This host has no dock.
        assertFalse(labels.contains(f.activity.getString(R.string.home_action_add_to_dock)));
    }

    @Test public void nextPageMovesTheIconToTheNearestFreeCellThere() {
        Fixture f = new Fixture();
        assertTrue(f.perform(-1, R.string.home_action_next_page));
        LauncherWidgetRecord moved = f.repository.get(-1);
        assertEquals(1, moved.page);
        assertEquals(0, moved.cell.left);
        assertEquals(0, moved.cell.top);
        assertEquals(0, f.repository.get(-2).page);
    }

    @Test public void removeTakesTheIconOffHome() {
        Fixture f = new Fixture();
        assertTrue(f.perform(-2, R.string.home_action_remove));
        assertNull(f.repository.get(-2));
        assertNotNull(f.repository.get(-1));
    }
}
