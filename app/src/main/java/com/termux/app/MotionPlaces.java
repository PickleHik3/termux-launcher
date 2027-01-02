package com.termux.app;

import androidx.annotation.NonNull;

/**
 * The stack as the test harness reads and moves it ({@code launcherctl motion-log places} and
 * {@code go}): debugging only, main thread.
 */
final class MotionPlaces implements com.termux.app.chrome.MotionLog.Places {
    @NonNull private final TermuxActivity mActivity;

    MotionPlaces(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull TermuxActivity owner() {
        return mActivity;
    }

    @NonNull @Override
    public org.json.JSONObject describe() throws org.json.JSONException {
        org.json.JSONObject out = new org.json.JSONObject();
        com.termux.app.tiling.desktop.TilingDesktop desktop = mActivity.mTilingDesktop;
        out.put("homePages", mActivity.mWidgetPaneController == null ? 1
            : mActivity.mWidgetPaneController.homePageCount());
        if (desktop == null) return out.put("front", "none");
        out.put("front", desktop.front().toString());
        out.put("display", desktop.displayPlaceNumber());
        out.put("answers", answers(desktop));
        org.json.JSONArray workspaces = new org.json.JSONArray();
        for (int number = 1; number <= desktop.workspaceCount(); number++) {
            org.json.JSONArray panes = new org.json.JSONArray();
            for (com.termux.app.tiling.TilingPane pane : desktop.workspacePanes(number)) {
                panes.put(new org.json.JSONObject().put("id", pane.id())
                    .put("kind", pane.kind().name().toLowerCase(java.util.Locale.ROOT))
                    .put("app", pane.appId() == null ? "" : pane.appId())
                    .put("name", pane.name() == null ? "" : pane.name()));
            }
            workspaces.put(new org.json.JSONObject().put("number", number).put("panes", panes));
        }
        return out.put("workspaces", workspaces);
    }

    /** What each holder of the place in front says now, for a script that holds them against each other (issue 564). */
    @NonNull
    private org.json.JSONObject answers(@NonNull com.termux.app.tiling.desktop.TilingDesktop desktop)
            throws org.json.JSONException {
        org.json.JSONObject out = new org.json.JSONObject();
        out.put("moving", desktop.pagesAreMoving()
            || mActivity.mPaneWallController != null && mActivity.mPaneWallController.wall().isMoving());
        out.put("place", mActivity.placeInFront().name());
        out.put("wall", mActivity.currentWallPage().name());
        out.put("wallCommitted", String.valueOf(mActivity.mPages.committedKind()));
        out.put("wallRests", mActivity.mResting.kind().name());
        out.put("homePageInFront", mActivity.homePageInFront());
        out.put("assistantInFront", mActivity.aiPagePlace().inFront());
        out.put("displayInFront", mActivity.isDisplayWindowInFront());
        out.put("lastWorkspace", desktop.lastWorkspace());
        out.put("homePageOfStack", desktop.front().homePage());
        out.put("homePageOfWall", mActivity.mHomeSeam.pageInFront());
        out.put("homePageOfKeyboard", mActivity.mResting.homePage());
        out.put("shell", mActivity.shellOnScreen() != null);
        return out;
    }

    @Override
    public boolean go(@NonNull String place) {
        com.termux.app.tiling.desktop.TilingDesktop desktop = mActivity.mTilingDesktop;
        if (desktop == null) return false;
        String[] parts = place.trim().toLowerCase(java.util.Locale.ROOT).split(":", 2);
        int number;
        try {
            number = parts.length == 2 ? Integer.parseInt(parts[1]) : -1;
        } catch (NumberFormatException e) {
            return false;
        }
        if (number < 1) return false;
        if ("home".equals(parts[0])) {
            if (!desktop.goTo(com.termux.app.tiling.Place.home(number - 1))) return false;
            // Home already in front keeps the page it shows: turn to the one asked for, at once.
            com.termux.app.wall.PaneWallController wall = mActivity.mPaneWallController;
            if (wall != null) wall.goToHomePageAt(number - 1, false);
            return true;
        }
        if ("workspace".equals(parts[0])) {
            return desktop.goTo(com.termux.app.tiling.Place.workspace(number));
        }
        return false;
    }
}
