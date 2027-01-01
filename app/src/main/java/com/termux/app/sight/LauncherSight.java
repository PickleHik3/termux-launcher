package com.termux.app.sight;

import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.wall.PaneWallController;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.UserMotion;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The launcher's places for {@link PlaceSight}: Home's row and the Workspaces, gone to and left again with nothing remembered. */
public final class LauncherSight implements PlaceSight.Launcher {
    @NonNull private final Supplier<View> mRoot;
    @NonNull private final TilingDesktop mDesktop;
    @NonNull private final PaneWallController mWall;
    @NonNull private final FramePipeline mFrames;
    @NonNull private final Supplier<String> mCovered;

    /** {@code covered}: what stands over every place now, in words; null for nothing. */
    public LauncherSight(@NonNull Supplier<View> root, @NonNull TilingDesktop desktop, @NonNull PaneWallController wall,
                         @NonNull FramePipeline frames, @NonNull Supplier<String> covered) {
        mRoot = root;
        mDesktop = desktop;
        mWall = wall;
        mFrames = frames;
        mCovered = covered;
    }

    @Nullable @Override
    public View root() {
        return mRoot.get();
    }

    @Nullable @Override
    public String busy() {
        boolean moves = mDesktop.pagesAreMoving() || mWall.isTurning() || UserMotion.shared().underWay(SystemClock.uptimeMillis());
        return moves ? "The user is moving something on the screen. Try again in a moment." : null;
    }

    @Nullable @Override
    public String covered() {
        return mCovered.get();
    }

    @Override
    public boolean go(@NonNull SightPlace place) {
        boolean[] went = new boolean[1];
        mDesktop.unseen(() -> went[0] = goTo(place));
        return went[0];
    }

    private boolean goTo(@NonNull SightPlace place) {
        switch (place.kind) {
            case HOME: {
                int page = place.number == 0 ? mWall.homePageShown() : place.number - 1;
                if (page >= mWall.homePageCount()) return false;
                if (!mDesktop.goTo(com.termux.app.tiling.Place.home(page))) return false;
                mWall.goToHomePageAt(page, false);
                return true;
            }
            case WORKSPACE: return mDesktop.goToShown(place.number);
            case DISPLAY: return mDesktop.displayPlaceNumber() > 0 && mDesktop.goToLevel(mDesktop.displayPlaceNumber());
            default: return true;
        }
    }

    @NonNull @Override
    public Runnable stand() {
        Runnable back = mDesktop.stand(mWall.stand());
        return () -> mDesktop.unseen(back);
    }

    @Override
    public void settle() {
        mFrames.flush("sight");
    }

    @NonNull @Override
    public List<View> unread(@NonNull Predicate<TerminalSession> mayRead) {
        List<View> out = new ArrayList<>();
        for (TilingDesktop.InSight each : mDesktop.inSight()) {
            if (each.pane.kind() == PaneKind.SHELL && each.shell != null && mayRead.test(each.shell)) continue;
            View content = mDesktop.contentOf(each.pane.id());
            if (content != null) out.add(content);
        }
        return out;
    }
}
