package com.termux.app.launcher.widget;

import android.app.Activity;
import android.appwidget.AppWidgetProviderInfo;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.launcher.model.AppRef;

import org.robolectric.Robolectric;
import org.robolectric.Shadows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A Home as the launcher shows it, for what reads and arranges it from outside ({@link HomeDesk}). */
public final class HomeOnDesk {
    public final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    public final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
    final WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
    final WidgetPaneView pane;
    final WidgetPaneController controller;
    /** The Terminal widget that runs something; 0 for none. */
    public int runs;

    /** On page 1 an app, a folder of two, a clock and a widget of another app; page 2 has an app. */
    public HomeOnDesk() {
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        pane = new WidgetPaneView(activity);
        activity.setContentView(pane);
        repository.putRecord(LauncherWidgetRecord.app(-1, app(1), cell(0, 0, 1, 1), 0, named("App 1")));
        repository.putRecord(LauncherWidgetRecord.folder(-2, "Work", Arrays.asList(new LauncherWidgetRecord.FolderApp(app(2), "Two"),
            new LauncherWidgetRecord.FolderApp(app(3), "Three")), cell(1, 0, 1, 1), 0));
        repository.putRecord(LauncherWidgetRecord.builtin(-3, "clock", cell(0, 1, 2, 2), 0, null));
        AppWidgetProviderInfo info = WidgetTestFixtures.info(false);
        info.resizeMode = AppWidgetProviderInfo.RESIZE_BOTH;
        platform.info.put(7, info);
        repository.putRecord(new LauncherWidgetRecord(7, WidgetTestFixtures.PROVIDER, 0L, LauncherWidgetRecord.State.ACTIVE, cell(0, 3, 2, 2), 0, null, null));
        LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity, repository, platform);
        controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
            @Override public boolean reducedMotion() { return true; }
            @Override public boolean isWidgetSurfaceShowing() { return true; }
            @Override public void captureWidgetSurfaceOrigin() { }
            @Override public void restoreWidgetSurfaceOrigin() { }
            @Override public boolean widgetRuns(int appWidgetId) { return appWidgetId == runs; }
        });
        controller.addPage();
        repository.putRecord(LauncherWidgetRecord.app(-4, app(4), cell(0, 0, 1, 1), 1, named("App 4")));
        controller.setCurrentPage(0);
        pane.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
        pane.layout(0, 0, 1080, 2200);
        controller.applyWantedGrid(5, 4);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @NonNull
    public static AppRef app(int number) {
        return new AppRef("com.app" + number, "com.app" + number + ".Main");
    }

    @NonNull
    private static Bundle named(@NonNull String label) {
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, label);
        return options;
    }

    @NonNull
    static WidgetCellRect cell(int column, int row, int columns, int rows) {
        return new WidgetCellRect(column, row, column + columns, row + rows);
    }

    /** The user moves {@code key} to a cell of its page, if that is free. */
    public void byHand(int key, int column, int row) {
        LauncherWidgetRecord item = repository.get(key);
        if (item != null && column + item.cell.columnSpan() <= repository.gridDefinition().columns && row + item.cell.rowSpan() <= repository.gridDefinition().rows) {
            repository.putRecord(item.withCell(cell(column, row, item.cell.columnSpan(), item.cell.rowSpan())));
        }
    }

    public void page(int index) {
        controller.setCurrentPage(Math.min(index, repository.pageCount() - 1));
    }

    /** What is stored for the page in front and not drawn there. */
    @NonNull
    public List<Integer> undrawn() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        List<Integer> undrawn = new ArrayList<>();
        for (LauncherWidgetRecord item : repository.recordsOnPage(pane.currentPage())) if (pane.grid().cellForId(item.appWidgetId) == null) undrawn.add(item.appWidgetId);
        return undrawn;
    }

    /** Ids of other apps' widgets that were given back to Android. */
    @NonNull
    public List<Integer> givenBack() {
        return platform.deleted;
    }

    /** What is taken off Home goes back to Android once the launcher has started anew, but for what may still return. */
    public void startedAnew() {
        new LauncherWidgetHostController(activity, repository, platform).releasePending();
    }

    public void end() {
        controller.destroy();
    }
}
