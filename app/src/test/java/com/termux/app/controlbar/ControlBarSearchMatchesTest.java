package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.page.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The terminal's app search matches on the deck: they stand in the pins' place, and the pins come back. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarSearchMatchesTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 120;
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
        });
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setOverviewTapEnabled(true);
        // Five apps a page, as the pages below count them.
        view.setAppsPerPage(5);
    }

    private void apps(int pins) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < pins; i++) apps.add(new ControlBarView.PinnedApp(null, "Pin " + i, "pin" + i));
        view.setPinnedApps(apps);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    @Test public void searchMatchesStandInThePinsPlaceAndThePageComesBack() {
        apps(11);
        view.setAppPage(2, false);
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        for (int i = 0; i < 3; i++) found.add(new ControlBarView.PinnedApp(null, "Found " + i, "found" + i));
        view.setSearchResults(found, 0);
        assertTrue(view.searchShown());
        assertEquals("one page of matches", 1, view.appPageCount());
        assertEquals(3, view.pinnedAppCount());
        view.setSearchResults(null, -1);
        assertFalse(view.searchShown());
        assertEquals(3, view.appPageCount());
        assertEquals("back on the page the user was on", 2, view.appPage());
        assertEquals(11, view.pinnedAppCount());
    }

    @Test public void aPinsRefreshDuringASearchWaitsForItsEnd() {
        apps(6);
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        found.add(new ControlBarView.PinnedApp(null, "Found", "found"));
        view.setSearchResults(found, 0);
        apps(4);
        assertEquals(1, view.pinnedAppCount());
        view.setSearchResults(null, -1);
        assertEquals(4, view.pinnedAppCount());
    }

    private ControlBarRows workspace(long focused, ControlBarFront.Pane... panes) {
        return ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            java.util.Arrays.asList(panes), focused));
    }

    private List<ControlBarView.PinnedApp> found(int count) {
        List<ControlBarView.PinnedApp> found = new ArrayList<>();
        for (int i = 0; i < count; i++) found.add(new ControlBarView.PinnedApp(null, "Found " + i, "found" + i));
        return found;
    }

    private void laidOut() {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    /** A Workspace Dock with a deck: the matches take the deck's place, the tools beside it stay. */
    @Test public void aWorkspaceTerminalFrontShowsMatchesInItsDeckAndGetsThePinsBack() {
        ControlBarRows rows = workspace(1, new ControlBarFront.Pane(1, PaneKind.SHELL));
        DockTestRows.setRows(view, rows);
        laidOut();
        assertTrue(view.canShowSearchResults());
        view.setSearchResults(found(3), 0);
        assertTrue(view.searchShown());
        assertEquals(3, view.pinnedAppCount());
        assertEquals("the rows stand as they were", rows, view.rows());
        view.setSearchResults(null, -1);
        assertFalse(view.searchShown());
        assertEquals(rows, view.rows());
        assertEquals(0, view.pinnedAppCount());
    }

}
