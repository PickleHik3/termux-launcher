package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.WidgetPaneController;
import com.termux.app.page.PageKind;

import java.util.function.Supplier;

/**
 * Home's pages under a drag that began outside them (the Dock, its top row). Between two pages of the
 * run in front the page's own turn moves; out of the run (the AI page) the wall does, as under a finger
 * on Home itself. Android's Overview, which the wall pulls in past its first page, is never pulled here.
 */
final class HomePagesDrag implements PagesDrag {

    @NonNull private final PaneWallController mController;
    @NonNull private final PaneWallLayout mWall;
    @NonNull private final Supplier<WidgetPaneController> mHome;
    /** The run's own page turns; else the wall slides. */
    private boolean mInRun;

    HomePagesDrag(@NonNull PaneWallController controller, @NonNull PaneWallLayout wall,
                  @NonNull Supplier<WidgetPaneController> home) {
        mController = controller;
        mWall = wall;
        mHome = home;
    }

    /** Home's own page with a neighbour {@code step} away in its run; null when the wall holds that way. */
    @Nullable
    private WidgetPaneController inRun(int step) {
        WidgetPaneController home = mWall.currentPage() == PageKind.HOME ? mHome.get() : null;
        return home != null && home.canDragPage(step) ? home : null;
    }

    private boolean wallTurns(int step) {
        return mWall.areGesturesEnabled() && mWall.neighbourId(step) != PaneWallLayout.NO_PAGE;
    }

    @Override
    public boolean canTurn(int step) {
        return inRun(step) != null || wallTurns(step);
    }

    @Override
    public float commitPx() {
        return Math.max(1, mWall.getWidth()) * PagePolicy.COMMIT_FRACTION;
    }

    @Override
    public boolean begin(int step) {
        mInRun = inRun(step) != null || !wallTurns(step);
        if (!mInRun) {
            mWall.beginPlainDrag();
            return mWall.isDragging();
        }
        WidgetPaneController home = mWall.currentPage() == PageKind.HOME ? mHome.get() : null;
        return home != null && home.beginPageDrag();
    }

    @Override
    public void follow(float travelPx) {
        if (mInRun) {
            WidgetPaneController home = mHome.get();
            if (home != null) home.dragPage(travelPx);
            return;
        }
        // Toward a side with no page the wall stays put: past its first page it would pull Overview.
        mWall.dragTo(wallTurns(travelPx < 0f ? 1 : -1) ? travelPx : 0f);
    }

    @Override
    public void end(int step, float travelPx, float velocityPx) {
        if (!mInRun) {
            mWall.landDrag(step, velocityPx);
            return;
        }
        WidgetPaneController home = mHome.get();
        if (home == null) return;
        // The finger turned back past where it began, toward a page of the wall's: Home's own goes back.
        home.endPageDrag(home.canDragPage(step) ? step : 0, travelPx, velocityPx);
    }

    @Override
    public void showLast() {
        mController.showLastHomePage();
    }
}
