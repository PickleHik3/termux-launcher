package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.WidgetPaneController;
import com.termux.app.page.PageKind;

import java.util.function.Supplier;

/**
 * Home's pages under a drag that began outside them (the Dock, its top row). Between two Home
 * pages the page's own turn moves; to the AI page the wall does, as under a finger on Home itself.
 * Android's Overview, which the wall pulls in past its first page, is never pulled here.
 */
final class HomePagesDrag implements PagesDrag {

    @NonNull private final PaneWallController mController;
    @NonNull private final PaneWallLayout mWall;
    @NonNull private final Supplier<WidgetPaneController> mHome;
    /** Home's own page turns; else the wall slides. */
    private boolean mOnHome;

    HomePagesDrag(@NonNull PaneWallController controller, @NonNull PaneWallLayout wall,
                  @NonNull Supplier<WidgetPaneController> home) {
        mController = controller;
        mWall = wall;
        mHome = home;
    }

    /** Home's own page with a Home page {@code step} away; null when there is none that way. */
    @Nullable
    private WidgetPaneController homeWith(int step) {
        WidgetPaneController home = mWall.currentPage() == PageKind.HOME ? mHome.get() : null;
        return home != null && home.canDragPage(step) ? home : null;
    }

    private boolean wallTurns(int step) {
        return mWall.areGesturesEnabled() && mWall.neighbourId(step) != PaneWallLayout.NO_PAGE;
    }

    @Override
    public boolean canTurn(int step) {
        return homeWith(step) != null || wallTurns(step);
    }

    @Override
    public float commitPx() {
        return Math.max(1, mWall.getWidth()) * PagePolicy.COMMIT_FRACTION;
    }

    @Override
    public boolean begin(int step) {
        mOnHome = homeWith(step) != null || !wallTurns(step);
        if (!mOnHome) {
            mWall.beginPlainDrag();
            return mWall.isDragging();
        }
        WidgetPaneController home = mWall.currentPage() == PageKind.HOME ? mHome.get() : null;
        return home != null && home.beginPageDrag();
    }

    @Override
    public void follow(float travelPx) {
        if (mOnHome) {
            WidgetPaneController home = mHome.get();
            if (home != null) home.dragPage(travelPx);
            return;
        }
        // Toward a side with no page the wall stays put: past its first page it would pull Overview.
        mWall.dragTo(wallTurns(travelPx < 0f ? 1 : -1) ? travelPx : 0f);
    }

    @Override
    public void end(int step, float travelPx, float velocityPx) {
        if (!mOnHome) {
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
