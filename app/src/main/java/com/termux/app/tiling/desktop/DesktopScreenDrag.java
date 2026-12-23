package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.ScreenDrag;
import com.termux.app.tiling.ScreenDragPolicy;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.Windows;
import com.termux.app.wall.PagesDrag;

/**
 * The tiling desktop under a {@link ScreenDrag}. Where the drag sets off decides once what moves:
 * the stack of places, the row of windows, or Home's pages; the finger then only writes that one
 * thing's translation, and the desktop's own step runs when it lets go.
 */
final class DesktopScreenDrag implements ScreenDrag {

    /** What the drag asks of the desktop. */
    interface Desk {
        /** Whether nothing else holds the screen: a carried pane, an edge being sized. */
        boolean free();

        /** The place in front: Home 0, Workspace n its number. */
        int level();

        @NonNull StackAxis axis();

        boolean canStepPlace(int step);

        /**
         * The pane one window (folded, one tab) {@code step} away: {@link Windows#NONE} for none,
         * {@link Windows#EDGE} where the row goes on to another place.
         */
        long paneBeside(int step);

        /** Home's pages; null where they do not turn. */
        @Nullable PagesDrag homePages();

        /** The stack is under the finger, heading for {@code step}: what it shows is made ready. */
        void placeDragBegan(int step);

        /** Goes one place {@code step}, the stack carrying on from where it stands at {@code velocityPx} px/s. */
        void landPlace(int step, float velocityPx);

        /** The stack goes back to the place in front, or is there already. */
        void placeDragBack(float velocityPx);

        /** Focus goes to {@link #paneBeside}; false when it did not move. */
        boolean landWindow(int step);
    }

    /** What a drag moves. */
    enum Moves { NOTHING, PLACES, WINDOWS, PAGES }

    @NonNull private final Desk mDesk;
    @NonNull private final TilingDesktopView mView;
    private final float mDensity;
    @Nullable private Watcher mWatcher;
    @NonNull private Moves mMoves = Moves.NOTHING;
    @Nullable private PagesDrag mPages;
    private boolean mSideways;
    private int mLevel;

    DesktopScreenDrag(@NonNull Desk desk, @NonNull TilingDesktopView view, float density) {
        mDesk = desk;
        mView = view;
        mDensity = density;
    }

    void setWatcher(@Nullable Watcher watcher) {
        mWatcher = watcher;
    }

    /** Whether a place stands {@code step} away on the axis the finger goes. */
    private boolean placeAlong(int step, boolean sideways) {
        return mDesk.canStepPlace(step) && onAxis(step, sideways);
    }

    /** Whether the stack moves on the finger's axis {@code step}'s way from here, a place there or not. */
    private boolean onAxis(int step, boolean sideways) {
        int level = mDesk.level();
        return mDesk.axis().sidewaysBetween(level, level + step) == sideways;
    }

    @NonNull
    private Moves movesFor(boolean sideways, int step, @Nullable PagesDrag pages) {
        if (!sideways) return onAxis(1, false) || onAxis(-1, false) ? Moves.PLACES : Moves.NOTHING;
        if (mDesk.level() == 0) {
            if (pages != null && pages.canTurn(step)) return Moves.PAGES;
            if (placeAlong(step, true)) return Moves.PLACES;
            return pages != null ? Moves.PAGES : Moves.NOTHING;
        }
        return mDesk.paneBeside(step) == Windows.EDGE && placeAlong(step, true) ? Moves.PLACES : Moves.WINDOWS;
    }

    @Override
    public boolean begin(boolean sideways, int step) {
        if (mMoves != Moves.NOTHING) {
            // Another bar's finger has the screen: the first one keeps it.
            if (holds()) return false;
            cancel();
        }
        if (step == 0 || !mDesk.free()) return false;
        mSideways = sideways;
        mLevel = mDesk.level();
        PagesDrag pages = mLevel == 0 || sideways ? mDesk.homePages() : null;
        Moves moves = movesFor(sideways, step, pages);
        switch (moves) {
            case PLACES:
                if (sideways && step < 0 && mLevel == 1 && pages != null) pages.showLast();
                mDesk.placeDragBegan(step);
                mView.placeDragBegin(mLevel);
                break;
            case WINDOWS:
                if (!mView.rowDragBegin(mLevel)) return false;
                break;
            case PAGES:
                if (pages == null || !pages.begin(step)) return false;
                mPages = pages;
                break;
            default:
                return false;
        }
        mMoves = moves;
        return true;
    }

    @Override
    public boolean canStep(int step) {
        if (step == 0) return false;
        switch (mMoves) {
            case PLACES: return placeAlong(step, mSideways);
            case WINDOWS: return mDesk.paneBeside(step) != Windows.NONE;
            case PAGES: return mPages != null && mPages.canTurn(step);
            default: return false;
        }
    }

    @Override
    public float commitPx() {
        if (mMoves == Moves.PAGES && mPages != null) return mPages.commitPx();
        return (mMoves == Moves.PLACES ? ScreenDragPolicy.PLACE_COMMIT_DP : ScreenDragPolicy.WINDOW_COMMIT_DP) * mDensity;
    }

    /** Whether what the drag took is still its own: anything else that moved the screen has it now. */
    private boolean holds() {
        if (mDesk.level() != mLevel) return false;
        return mMoves == Moves.PLACES ? mView.placeDragging() : mMoves != Moves.WINDOWS || mView.rowDragging();
    }

    @Override
    public void follow(float travelPx, float commitPx) {
        if (mMoves == Moves.NOTHING || !holds()) return;
        switch (mMoves) {
            case PLACES:
                mView.placeDragTo(travelPx, mSideways, placeAlong(-1, mSideways), placeAlong(1, mSideways));
                break;
            case WINDOWS:
                mView.rowDragTo(travelPx);
                break;
            default:
                if (mPages != null) mPages.follow(travelPx);
                break;
        }
        int step = ScreenDragPolicy.heading(travelPx);
        tell(step, canStep(step) ? ScreenDragPolicy.share(travelPx, commitPx) : 0f);
    }

    private void tell(int step, float share) {
        if (mWatcher != null) mWatcher.onScreenDragged(mSideways, step, share);
    }

    @Override
    public int end(float travelPx, float velocityPx, float commitPx) {
        int step = holds() ? ScreenDragPolicy.release(travelPx, velocityPx, commitPx, mDensity) : 0;
        return finish(canStep(step) ? step : 0, travelPx, velocityPx);
    }

    @Override
    public void cancel() {
        finish(0, 0f, 0f);
    }

    /** Lands {@code step}, or goes back at 0; the step landed. */
    private int finish(int step, float travelPx, float velocityPx) {
        Moves moves = mMoves;
        PagesDrag pages = mPages;
        mMoves = Moves.NOTHING;
        mPages = null;
        if (moves == Moves.NOTHING) return 0;
        switch (moves) {
            case PLACES:
                if (step != 0) mDesk.landPlace(step, velocityPx);
                else mDesk.placeDragBack(velocityPx);
                break;
            case WINDOWS:
                step = mView.rowDragEnd(velocityPx, step == 0 ? null : landWindow(step)) ? step : 0;
                break;
            default:
                if (pages != null) pages.end(step, travelPx, velocityPx);
                break;
        }
        if (mWatcher != null) mWatcher.onScreenDragEnded(mSideways, step);
        return step;
    }

    @NonNull
    private java.util.function.BooleanSupplier landWindow(int step) {
        return () -> mDesk.landWindow(step);
    }
}
