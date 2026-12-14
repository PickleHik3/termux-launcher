package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.app.things.BarPath;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Edit mode's bar stays one row however long the selection's path is. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h640dp")
public class WidgetEditBarTest {

    private static List<BarPath.Segment> path(String... names) {
        List<BarPath.Segment> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            out.add(new BarPath.Segment("id" + i, names[i], i == names.length - 1));
        }
        return out;
    }

    @NonNull
    private static WidgetEditBar bar(Activity activity) {
        return WidgetEditBar.forEditMode(activity, new WidgetEditBar.Actions() {
            @Override public void onAddWidget() { }
            @Override public void onGridSize(@NonNull View chip) { }
            @Override public void onHelp() { }
            @Override public void onUndo() { }
            @Override public void onRevert() { }
            @Override public void onDone() { }
        }, null);
    }

    private static int measuredHeight(WidgetEditBar bar, int widthPx) {
        bar.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        bar.layout(0, 0, bar.getMeasuredWidth(), bar.getMeasuredHeight());
        return bar.getMeasuredHeight();
    }

    @Test public void aLongPathKeepsTheBarAtItsOneRowHeight() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        int width = Math.round(360 * activity.getResources().getDisplayMetrics().density);

        WidgetEditBar bar = bar(activity);
        bar.setPath(path("Home"));
        int oneRow = measuredHeight(bar, width);

        bar.setPath(path("Workspace", "Dock", "Navigation mode"));
        assertEquals("the path does not push Undo, Revert and Done down", oneRow,
            measuredHeight(bar, width));

        bar.setPath(path("A very long workspace name", "Dock", "A very long selected thing's own name"));
        assertEquals(oneRow, measuredHeight(bar, width));

        ViewGroup row = bar.pathView();
        View last = row.getChildAt(row.getChildCount() - 1);
        assertTrue("the thing selected stays readable", last.getWidth() > 0);
        assertEquals("A very long selected thing's own name", ((TextView) last).getText().toString());
        View done = bar.doneButton();
        assertTrue("the buttons keep the row", done.getRight() <= bar.getMeasuredWidth());
        assertEquals("Undo, Revert and Done stand on Back's row", bar.backButton().getTop() + bar.backButton().getHeight() / 2,
            done.getTop() + done.getHeight() / 2);
        assertEquals(bar.undoButton().getTop(), done.getTop());
        assertEquals(bar.revertButton().getTop(), done.getTop());
    }

    /** Edit mode's bar offers no Add (2026-12-12): widgets come from Home's hold menu. */
    @Test public void editModesBarHasNoAdd() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        org.junit.Assert.assertFalse(bar(activity).addShown());
    }

    @Test public void editModeDoneUsesARestingFaceUntilDirty() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        WidgetEditBar bar = bar(activity);
        EditGlyphButton done = (EditGlyphButton) bar.doneButton();
        assertEquals("clean: the soft disc like Back, not a ring", done.faceColor(), done.shownFill());
        bar.setChanges(2);
        assertEquals("changed: the accent", done.accentColor(), done.shownFill());
        bar.setChanges(0);
        assertEquals("reverted: the soft disc again", done.faceColor(), done.shownFill());
    }

    @Test public void theWholePathShowsWheneverItFits() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        int width = Math.round(411 * activity.getResources().getDisplayMetrics().density);
        WidgetEditBar bar = bar(activity);
        bar.setPath(path("Home", "Dock"));
        measuredHeight(bar, width);
        ViewGroup row = bar.pathView();
        assertEquals("the mark for dropped parents takes no room", 0, row.getChildAt(0).getWidth());
        assertTrue("Home stays", row.getChildAt(1).getWidth() > 0);
        bar.setPath(path("Workspace", "Dock"));
        measuredHeight(bar, width);
        assertEquals("Workspace > Dock fits a 411 dp bar whole", 0, row.getChildAt(0).getWidth());
        assertTrue(row.getChildAt(1).getWidth() > 0);
    }

    @Test public void pathNamesTakeTheStagesInk() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        int onPrimary = com.termux.app.surfaces.EditSurfaceLook.stageLook(activity).ink;
        WidgetEditBar bar = bar(activity);
        bar.setPath(path("Home", "Dock", "Row 3"));
        ViewGroup row = bar.pathView();
        TextView parent = (TextView) row.getChildAt(1);
        TextView last = (TextView) row.getChildAt(row.getChildCount() - 1);
        assertEquals("the current name is the on-colour in full", onPrimary, last.getCurrentTextColor());
        assertEquals("a parent is the same on-colour, quieter", WidgetEditBar.parentInk(onPrimary),
            parent.getCurrentTextColor());
        assertEquals(onPrimary & 0x00FFFFFF, parent.getCurrentTextColor() & 0x00FFFFFF);
        assertTrue(android.graphics.Color.alpha(parent.getCurrentTextColor())
            < android.graphics.Color.alpha(last.getCurrentTextColor()));
    }
}
