package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * A drag that ends takes away the page it made, and the wall that owns Home's pages turns Home to
 * the page beside it there and then, in the middle of the drop: the drop still settles, and
 * nothing is lost.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetDropSettleTest {
    private static final AppRef CHROME = new AppRef("com.android.chrome",
        "com.google.android.apps.chrome.Main");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");

    static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    @Test public void aDragWhosePageTheWallTakesAwayStillSettles() {
        Fixture fixture = new Fixture();
        fixture.editAndHold(fixture.chromeId);
        // Carried right across the two pages after its own, and past the last, which makes one.
        for (int i = 0; i < 3; i++) fixture.turnRight();
        assertEquals("the drag made a fourth page", 4, fixture.repository.pageCount());

        // The gesture is cancelled over the page it made: the icon goes home, the page goes, and
        // the wall turns Home to the page beside the one it lost as the page goes.
        fixture.release(true);
        idle();

        LauncherWidgetRecord chrome = fixture.repository.get(fixture.chromeId);
        assertNotNull("the icon is still on Home", chrome);
        assertEquals("it went back to its own page", 0, chrome.page);
        assertEquals(cell(0, 0), chrome.cell);
        assertEquals("the page the drag made went", 3, fixture.repository.pageCount());
        assertEquals("Home shows the icon's page", 0, fixture.controller.homePageIndex());
        Object edit = ReflectionHelpers.getField(fixture.controller, "edit");
        assertNotNull("edit mode carries on with the icon selected", edit);
        assertEquals(fixture.chromeId, (int) ReflectionHelpers.getField(edit, "appWidgetId"));
    }

    static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * Home's pages kept the way the wall keeps them: when one goes, the wall lands on the page
     * beside it and turns Home there at once ({@code HomeWallSeam.show}).
     */
    static final class WallOwner implements LauncherWidgetRepository.HomePageOwner {
        final List<Integer> ids = new ArrayList<>(Collections.singletonList(1));
        int next = 2;
        @Nullable WidgetPaneController home;

        @NonNull @Override public List<Integer> homePageIds() { return new ArrayList<>(ids); }

        @NonNull @Override public List<Integer> addHomePages(int count) {
            List<Integer> added = new ArrayList<>();
            for (int i = 0; i < count; i++) added.add(next++);
            ids.addAll(added);
            return added;
        }

        @Override public void removeHomePages(@NonNull Collection<Integer> gone) {
            ids.removeAll(gone);
            if (home != null) home.showHomePage(ids.size() - 1);
        }

        @Override public void reorderHomePages(@NonNull List<Integer> order) {
            ids.clear();
            ids.addAll(order);
        }
    }

    /** Home of three pages, the first shown: Chrome at (0, 0) beside a Clock icon. */
    static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final WallOwner owner = new WallOwner();
        final LauncherWidgetRepository repository =
            new LauncherWidgetRepository(new WidgetTestFixtures.Memory(), owner);
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final int chromeId;

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            LauncherWidgetRecord chrome = repository.addAppAt(CHROME, 0,
                cell(0, 0), label("Chrome"));
            assertNotNull(chrome);
            repository.setPages(3, Collections.emptyList());
            // An empty page would be trimmed away as the drag ends: each page holds something.
            for (int page = 0; page < 3; page++) {
                assertNotNull(repository.addAppAt(CLOCK, page,
                    cell(1, 1), label("Clock")));
            }
            chromeId = chrome.appWidgetId;
            LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity,
                repository, new WidgetTestFixtures.Platform(activity));
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
            });
            owner.home = controller;
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 2200);
            idle();
            assertNotNull(pane.grid().cellForId(chromeId));
        }

        float[] centreOf(int id) {
            View view = pane.grid().cellForId(id);
            assertNotNull(view);
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            return new float[] {at[0] + view.getWidth() / 2f, at[1] + view.getHeight() / 2f};
        }

        /** Edit mode on {@code id} by holding it, the finger still down: the hold is a drag. */
        void editAndHold(int id) {
            float[] at = centreOf(id);
            ReflectionHelpers.callInstanceMethod(controller, "enterEditMode",
                ClassParameter.from(int.class, id),
                ClassParameter.from(float.class, at[0]), ClassParameter.from(float.class, at[1]));
            assertNotNull("edit mode opened", ReflectionHelpers.getField(controller, "edit"));
        }

        /** The finger rests in the trailing edge band until the page turns. */
        void turnRight() {
            Object edit = ReflectionHelpers.getField(controller, "edit");
            Object turn = ReflectionHelpers.getField(edit, "turn");
            ReflectionHelpers.setField(turn, "armed", true);
            ReflectionHelpers.setField(turn, "edgeDirection", 1);
            boolean turned = ReflectionHelpers.callInstanceMethod(controller, "turnDragPage");
            assertEquals("the page turned", true, turned);
        }

        void release(boolean canceled) {
            ReflectionHelpers.callInstanceMethod(controller, "endMoveDrag",
                ClassParameter.from(boolean.class, canceled));
        }

        private static Bundle label(String value) {
            Bundle options = new Bundle();
            options.putString(LauncherWidgetRecord.APP_LABEL, value);
            return options;
        }
    }
}
