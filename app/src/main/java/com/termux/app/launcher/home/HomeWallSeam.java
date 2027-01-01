package com.termux.app.launcher.home;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.WidgetPaneController;
import com.termux.app.wall.WallHome;
import com.termux.app.wall.WallPages;

import java.util.List;
import java.util.function.Supplier;

/**
 * The wall's way into Home: the widget controller's Home pages, read through suppliers because
 * the controller is built after the wall. Main thread only.
 */
public final class HomeWallSeam implements WallHome {

    @NonNull private final Supplier<WidgetPaneController> mWidgets;
    @NonNull private final Supplier<WallPages> mPages;
    @NonNull private final Supplier<List<Integer>> mShownIds;

    public HomeWallSeam(@NonNull Supplier<WidgetPaneController> widgets,
                        @NonNull Supplier<WallPages> pages,
                        @NonNull Supplier<List<Integer>> shownIds) {
        mWidgets = widgets;
        mPages = pages;
        mShownIds = shownIds;
    }

    @Override
    public int count() {
        WidgetPaneController widgets = mWidgets.get();
        return widgets == null ? 1 : widgets.homePageCount();
    }

    @Override
    public int index() {
        WidgetPaneController widgets = mWidgets.get();
        return widgets == null ? 0 : widgets.homePageIndex();
    }

    @Override
    public void show(int index) {
        WidgetPaneController widgets = mWidgets.get();
        if (widgets != null) widgets.showHomePage(index);
    }

    @Override
    public void turn(int index) {
        WidgetPaneController widgets = mWidgets.get();
        if (widgets != null) widgets.turnToHomePage(index);
    }

    /** The Home page the press lands on, held to the pages there are now. */
    @Override
    public int pressPage() {
        WallPages pages = mPages.get();
        int home = pages == null ? 0 : pages.homeIndex();
        return Math.max(0, Math.min(home, count() - 1));
    }

    @Override
    public float shiftFraction() {
        WidgetPaneController widgets = mWidgets.get();
        return widgets == null ? 0f : widgets.homePageShiftFraction();
    }

    /** The id of the Home page in front, the first one until Home is built; -1 when there is none. */
    public int pageInFront() {
        WidgetPaneController widgets = mWidgets.get();
        if (widgets != null) return widgets.homePageId();
        List<Integer> ids = mShownIds.get();
        return ids.isEmpty() ? -1 : ids.get(0);
    }
}
