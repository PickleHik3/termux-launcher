package com.termux.app.sight;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.wall.PaneWallController;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.UserMotion;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The launcher's places for {@link PlaceSight}: Home's row and the Workspaces, gone to and left again with nothing remembered. */
public final class LauncherSight implements PlaceSight.Launcher {
    @NonNull private final Supplier<View> mRoot;
    @NonNull private final TilingDesktop mDesktop;
    @NonNull private final PaneWallController mWall;
    @NonNull private final FramePipeline mFrames;
    @NonNull private final Function<SightPlace, String> mCovered;

    /** Each takes something out of the layout that stands over the places only for now, and gives its way back; null while it is not there. */
    @NonNull private final List<Supplier<Runnable>> mAsides;
    @NonNull private final BooleanSupplier mLeaves, mComes;
    @NonNull private final Runnable mGlassAnew;

    /** {@code covered}: what keeps a place from being seen now, in words; null for nothing. {@code leaves}: whether something is on its way in or out without the user's finger. {@code comes}: {@link #comes}. */
    public LauncherSight(@NonNull Supplier<View> root, @NonNull TilingDesktop desktop, @NonNull PaneWallController wall,
                         @NonNull FramePipeline frames, @NonNull Function<SightPlace, String> covered, @NonNull List<Supplier<Runnable>> asides,
                         @NonNull BooleanSupplier leaves, @NonNull BooleanSupplier comes, @NonNull Runnable glassAnew) {
        mRoot = root;
        mDesktop = desktop;
        mWall = wall;
        mFrames = frames;
        mCovered = covered;
        mAsides = asides;
        mLeaves = leaves;
        mComes = comes;
        mGlassAnew = glassAnew;
    }

    @Nullable @Override
    public View root() {
        return mRoot.get();
    }

    @Override
    public boolean comes() {
        return mComes.getAsBoolean();
    }

    @Nullable @Override
    public String busy() {
        boolean moves = mDesktop.pagesAreMoving() || mWall.isTurning() || UserMotion.shared().underWay(SystemClock.uptimeMillis())
            || mLeaves.getAsBoolean();
        return moves ? "The user is moving something on the screen. Try again in a moment." : null;
    }

    @Nullable @Override
    public String covered(@NonNull SightPlace place) {
        return mCovered.apply(place);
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
    public PlaceSight.Stand stand() {
        Runnable back = mDesktop.stand(mWall.stand());
        // Programs hear nothing of the sizes their panes have meanwhile.
        Runnable sizes = mDesktop.holdSizes();
        List<Runnable> returns = new ArrayList<>();
        for (Supplier<Runnable> aside : mAsides) {
            Runnable returned = aside.get();
            if (returned != null) returns.add(returned);
        }
        return new PlaceSight.Stand() {
            @Override public void back() {
                mDesktop.unseen(back);
                for (Runnable each : returns) each.run();
            }

            @Override public void landed() {
                sizes.run();
            }
        };
    }

    @Override
    public void settle() {
        mFrames.flush("sight");
    }

    @Override
    public void glassAnew() {
        mGlassAnew.run();
    }

    @NonNull @Override
    public Collection<View> unread(@NonNull Predicate<TerminalSession> mayRead) {
        Set<View> out = new LinkedHashSet<>(mDesktop.contentsBut(mayRead));
        // And those in no pane: a terminal in a widget on Home.
        View root = mRoot.get();
        if (root != null) addTerminals(root, mayRead, out);
        return out;
    }

    static void addTerminals(View view, Predicate<TerminalSession> mayRead, Set<View> out) {
        if (view instanceof TerminalView) {
            TerminalSession session = ((TerminalView) view).getCurrentSession();
            if (session == null || !mayRead.test(session)) out.add(view);
        } else if (com.termux.app.chrome.PanelBackdrop.holdsStill(view)) {
            // A blurred picture of the terminals beneath, taken as the panel opened.
            out.add(view);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) addTerminals(group.getChildAt(i), mayRead, out);
        }
    }
}
