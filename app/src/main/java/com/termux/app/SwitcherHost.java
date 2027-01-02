package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The Switcher's seams: the tiling desktop's stack and focus, for a flick. */
final class SwitcherHost implements com.termux.app.controlbar.Switcher.Host {
    @NonNull private final TermuxActivity mActivity;
    @NonNull private final com.termux.app.tiling.desktop.TilingDesktop mDesktop;

    SwitcherHost(@NonNull TermuxActivity activity, @NonNull com.termux.app.tiling.desktop.TilingDesktop desktop) {
        mActivity = activity;
        mDesktop = desktop;
    }

    @NonNull @Override public com.termux.app.tiling.TilingStack stack() { return mDesktop.snapshot(); }
    @Override public boolean goTo(@NonNull com.termux.app.tiling.Place place) {
        // A Home page: the wall turns Home, so it moves first (from the AI page too);
        // on Home it slides and the desktop follows, from a Workspace it jumps and the desktop goes.
        if (place.isHome() && mActivity.mPaneWallController != null) {
            boolean onHome = !mDesktop.isWorkspaceInFront();
            mActivity.mPaneWallController.goToHomePageAt(place.homePage(), onHome && !mActivity.isReducedMotionEnabled());
            if (onHome) return true;
        }
        return mDesktop.goTo(place);
    }
    @NonNull @Override public com.termux.app.tiling.StackAxis stackAxis() { return mDesktop.stackAxis(); }
    @NonNull @Override public com.termux.app.page.AiPageReach aiPage() { return mActivity.aiPagePlace(); }
    @Override public com.termux.app.touch.ScreenDrag screenDrag(
            @NonNull com.termux.app.touch.ScreenDrag.Watcher watcher) {
        mDesktop.setScreenDragWatcher(watcher);
        return mDesktop.screenDrag();
    }
    @Override public boolean settleHomePage(int page) {
        if (mActivity.mPaneWallController == null) return mDesktop.goTo(com.termux.app.tiling.Place.home(page));
        mActivity.mPaneWallController.goToHomePageAt(page, false);
        return true;
    }
    @Override public boolean stepFocus(@NonNull com.termux.app.controlbar.JoystickSteps.Dir dir) {
        switch (dir) {
            case LEFT: return mDesktop.run(com.termux.app.tiling.TilingInput.Command.LEFT);
            case RIGHT: return mDesktop.run(com.termux.app.tiling.TilingInput.Command.RIGHT);
            case UP: return mDesktop.run(com.termux.app.tiling.TilingInput.Command.UP);
            case DOWN: return mDesktop.run(com.termux.app.tiling.TilingInput.Command.DOWN);
            default: return false;
        }
    }
    @Nullable @Override public String titleOf(long windowId) { return mDesktop.shellTitle(windowId); }
}
